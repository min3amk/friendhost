package com.friendhost;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;

/**
 * Opens the world to friends and works out the address to share, with no extra app:
 * 1) ask the router to open the port (UPnP),
 * 2) if that is impossible (no UPnP, or the provider shares one IP between customers),
 *    use a free public tunnel,
 * 3) last resort: show the public IP and tell the player to forward the port by hand.
 */
public final class HostManager {
    private static final String TUNNEL_HOST = "bore.pub";

    private static IntegratedServer hostedServer;
    private static String code;
    private static int port;
    private static volatile String status = "";

    // Network helpers in use for the current session. Guarded by HostManager.class.
    private static Upnp upnp;
    private static int mappedPort;
    private static BoreTunnel tunnel;
    private static int generation;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(HostManager::releaseNetwork, "friendhost-cleanup"));
    }

    private HostManager() {}

    public static String getStatus() {
        return status;
    }

    public static boolean isActive() {
        IntegratedServer s = Minecraft.getInstance().getSingleplayerServer();
        return code != null && s != null && s == hostedServer && s.isPublished();
    }

    public static String getCode() {
        return isActive() ? code : null;
    }

    /** Called whenever a screen opens: frees the port and tunnel once the world has closed. */
    public static void checkStopped() {
        if (hostedServer == null) return;
        IntegratedServer s = Minecraft.getInstance().getSingleplayerServer();
        if (s != hostedServer || !s.isPublished()) {
            releaseNetwork();
            hostedServer = null;
            code = null;
            status = "";
        }
    }

    public static void start(int requestedPort, String addressOverride) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) {
            status = "Open a single-player world first.";
            return;
        }
        String override = addressOverride == null ? "" : addressOverride.trim();

        if (server != hostedServer || !server.isPublished()) {
            releaseNetwork();
            code = null;
            // Offline mode lets friends with or without a paid account join.
            server.setUsesAuthentication(false);
            if (!server.publishServer(server.getDefaultGameType(), false, requestedPort)) {
                server.setUsesAuthentication(true);
                status = "Could not open port " + requestedPort + ". Try another port.";
                return;
            }
            hostedServer = server;
        }
        port = server.getPort();

        int gen;
        synchronized (HostManager.class) {
            releaseNetworkLocked();
            gen = generation;
        }

        if (!override.isEmpty()) {
            applyAddress(override, "Hosting with your own address. Share the code.");
            return;
        }

        code = null;
        status = "Opening your world to friends...";
        final int localPort = port;
        Thread worker = new Thread(() -> autoShare(gen, localPort), "friendhost-share");
        worker.setDaemon(true);
        worker.start();
    }

    // ---- background work ----

    private static void autoShare(int gen, int localPort) {
        String address = null;
        String how = "";

        // 1) Router port forwarding.
        try {
            setStatus(gen, "Asking your router to open the port...");
            Upnp u = Upnp.discover();
            u.addMapping(localPort);
            String ip = u.externalIp();
            if (Upnp.isPublic(ip)) {
                if (keepUpnp(gen, u, localPort)) {
                    address = ip + ":" + localPort;
                    how = "Hosting! Your router opened the port automatically. Share the code.";
                }
            } else {
                u.removeMapping(localPort);
            }
        } catch (Exception ignored) {
            // Fall through to the tunnel.
        }

        // 2) Public tunnel.
        if (address == null) {
            try {
                setStatus(gen, "Your router cannot share directly. Opening a tunnel...");
                BoreTunnel t = BoreTunnel.open(TUNNEL_HOST, localPort);
                if (keepTunnel(gen, t)) {
                    address = TUNNEL_HOST + ":" + t.getRemotePort();
                    how = "Hosting through a free tunnel. Share the code. Keep the world open.";
                }
            } catch (Exception ignored) {
                // Fall through to manual.
            }
        }

        // 3) Manual port forwarding.
        if (address == null) {
            String ip = lookupPublicIp();
            if (ip != null) {
                address = ip + ":" + localPort;
                how = "Could not open it automatically. Forward port " + localPort
                        + " on your router, or use friends on the same network.";
            }
        }

        final String finalAddress = address;
        final String finalHow = how;
        Minecraft.getInstance().execute(() -> {
            synchronized (HostManager.class) {
                if (gen != generation) return;
            }
            if (finalAddress == null) {
                status = "No connection found. Check your internet, or type a tunnel address and press Start again.";
                return;
            }
            applyAddress(finalAddress, finalHow);
        });
    }

    private static void setStatus(int gen, String message) {
        synchronized (HostManager.class) {
            if (gen == generation) status = message;
        }
    }

    private static boolean keepUpnp(int gen, Upnp u, int mapped) {
        synchronized (HostManager.class) {
            if (gen != generation) {
                u.removeMapping(mapped);
                return false;
            }
            upnp = u;
            mappedPort = mapped;
            return true;
        }
    }

    private static boolean keepTunnel(int gen, BoreTunnel t) {
        synchronized (HostManager.class) {
            if (gen != generation) {
                t.close();
                return false;
            }
            tunnel = t;
            return true;
        }
    }

    private static String lookupPublicIp() {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.ipify.org"))
                    .timeout(Duration.ofSeconds(5)).GET().build();
            HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() == 200 ? resp.body().trim() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void releaseNetwork() {
        synchronized (HostManager.class) {
            releaseNetworkLocked();
        }
    }

    private static void releaseNetworkLocked() {
        generation++;
        if (upnp != null) {
            upnp.removeMapping(mappedPort);
            upnp = null;
        }
        if (tunnel != null) {
            tunnel.close();
            tunnel = null;
        }
    }

    private static void applyAddress(String host, String message) {
        String full = host.contains(":") ? host : host + ":" + port;
        code = InviteCode.encode(full);
        status = message;
    }
}
