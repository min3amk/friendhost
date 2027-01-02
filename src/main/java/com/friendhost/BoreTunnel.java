package com.friendhost;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tiny client for the open "bore" tunnel protocol (https://github.com/ekzhang/bore).
 * It gives the world a public host:port on a free public relay, for players whose
 * router cannot forward ports (for example behind carrier-grade NAT).
 * Frames are JSON objects ended by a zero byte.
 */
public final class BoreTunnel implements Closeable {
    private static final int CONTROL_PORT = 7835;
    private static final int MAX_FRAME = 256;

    private final String server;
    private final int localPort;
    private final Socket control;
    private volatile boolean closed;
    private int remotePort;

    private BoreTunnel(String server, int localPort, Socket control) {
        this.server = server;
        this.localPort = localPort;
        this.control = control;
    }

    public static BoreTunnel open(String server, int localPort) throws IOException {
        Socket control = connect(server);
        try {
            control.setSoTimeout(5000);
            // 0 = "give me any public port".
            writeFrame(control.getOutputStream(), "{\"Hello\":0}");
            String reply = readFrame(control.getInputStream());
            Matcher m = Pattern.compile("\"Hello\"\\s*:\\s*(\\d+)").matcher(reply == null ? "" : reply);
            if (!m.find()) {
                throw new IOException("Tunnel server said: " + reply);
            }
            BoreTunnel tunnel = new BoreTunnel(server, localPort, control);
            tunnel.remotePort = Integer.parseInt(m.group(1));
            // The server sends a heartbeat about every half second.
            control.setSoTimeout(15000);
            Thread t = new Thread(tunnel::listen, "friendhost-tunnel");
            t.setDaemon(true);
            t.start();
            return tunnel;
        } catch (IOException | RuntimeException e) {
            control.close();
            throw e;
        }
    }

    public int getRemotePort() {
        return remotePort;
    }

    public boolean isOpen() {
        return !closed;
    }

    private void listen() {
        try {
            InputStream in = control.getInputStream();
            String frame;
            while (!closed && (frame = readFrame(in)) != null) {
                Matcher m = Pattern.compile("\"Connection\"\\s*:\\s*\"([0-9a-fA-F-]+)\"").matcher(frame);
                if (m.find()) {
                    String id = m.group(1);
                    Thread t = new Thread(() -> handle(id), "friendhost-tunnel-conn");
                    t.setDaemon(true);
                    t.start();
                }
            }
        } catch (IOException ignored) {
            // Connection lost or closed.
        } finally {
            closed = true;
        }
    }

    private void handle(String id) {
        Socket remote = null;
        Socket local = null;
        try {
            remote = connect(server);
            writeFrame(remote.getOutputStream(), "{\"Accept\":\"" + id + "\"}");
            local = new Socket("127.0.0.1", localPort);
            local.setTcpNoDelay(true);
            final Socket r = remote;
            final Socket l = local;
            Thread up = new Thread(() -> pipe(l, r), "friendhost-pipe-up");
            up.setDaemon(true);
            up.start();
            pipe(r, l);
        } catch (IOException e) {
            closeQuietly(remote);
            closeQuietly(local);
        }
    }

    private static void pipe(Socket from, Socket to) {
        byte[] buf = new byte[8192];
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (IOException ignored) {
            // One side closed.
        } finally {
            closeQuietly(from);
            closeQuietly(to);
        }
    }

    private static Socket connect(String server) throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(server, CONTROL_PORT), 5000);
        s.setTcpNoDelay(true);
        return s;
    }

    private static void writeFrame(OutputStream out, String json) throws IOException {
        out.write(json.getBytes(StandardCharsets.UTF_8));
        out.write(0);
        out.flush();
    }

    /** Reads up to the next zero byte, one byte at a time so no tunnel data is swallowed. */
    private static String readFrame(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == 0) return buf.toString(StandardCharsets.UTF_8);
            if (buf.size() >= MAX_FRAME) throw new IOException("Tunnel message too long.");
            buf.write(b);
        }
        return null;
    }

    private static void closeQuietly(Socket s) {
        if (s == null) return;
        try {
            s.close();
        } catch (IOException ignored) {
            // Nothing to do.
        }
    }

    @Override
    public void close() {
        closed = true;
        closeQuietly(control);
    }
}
