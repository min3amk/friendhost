package com.friendhost;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Minimal UPnP client (JDK only). Asks the home router to forward a TCP port,
 * so friends can connect without the player touching router settings.
 */
public final class Upnp {
    private static final String SEARCH_TARGET = "urn:schemas-upnp-org:device:InternetGatewayDevice:1";

    private final String controlUrl;
    private final String serviceType;
    private final String localIp;

    private Upnp(String controlUrl, String serviceType, String localIp) {
        this.controlUrl = controlUrl;
        this.serviceType = serviceType;
        this.localIp = localIp;
    }

    /** Finds the router. Throws if there is none or it has UPnP switched off. */
    public static Upnp discover() throws IOException {
        byte[] request = ("M-SEARCH * HTTP/1.1\r\n"
                + "HOST: 239.255.255.250:1900\r\n"
                + "MAN: \"ssdp:discover\"\r\n"
                + "MX: 2\r\n"
                + "ST: " + SEARCH_TARGET + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(1500);
            InetAddress group = InetAddress.getByName("239.255.255.250");
            socket.send(new DatagramPacket(request, request.length, group, 1900));

            long end = System.currentTimeMillis() + 3500;
            IOException last = null;
            while (System.currentTimeMillis() < end) {
                DatagramPacket packet = new DatagramPacket(new byte[2048], 2048);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                String reply = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.US_ASCII);
                Matcher m = Pattern.compile("(?im)^location:\\s*(\\S+)").matcher(reply);
                if (!m.find()) continue;
                try {
                    return describe(m.group(1));
                } catch (IOException e) {
                    last = e;
                }
            }
            throw last != null ? last : new IOException("No UPnP router answered.");
        }
    }

    private static Upnp describe(String location) throws IOException {
        URL locationUrl = new URL(location);
        byte[] xml = httpGet(locationUrl);
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));

            URL base = locationUrl;
            NodeList baseTags = doc.getElementsByTagName("URLBase");
            if (baseTags.getLength() > 0 && !baseTags.item(0).getTextContent().isBlank()) {
                base = new URL(baseTags.item(0).getTextContent().trim());
            }

            NodeList services = doc.getElementsByTagName("service");
            for (int i = 0; i < services.getLength(); i++) {
                Element service = (Element) services.item(i);
                String type = text(service, "serviceType");
                String control = text(service, "controlURL");
                if (type == null || control == null) continue;
                if (type.contains("WANIPConnection") || type.contains("WANPPPConnection")) {
                    String controlUrl = new URL(base, control).toString();
                    return new Upnp(controlUrl, type, localAddressToward(locationUrl.getHost()));
                }
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Could not read the router description.", e);
        }
        throw new IOException("Router has no port-forwarding service.");
    }

    private static String text(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        return list.getLength() == 0 ? null : list.item(0).getTextContent().trim();
    }

    private static String localAddressToward(String host) throws IOException {
        try (DatagramSocket s = new DatagramSocket()) {
            s.connect(InetAddress.getByName(host), 1900);
            return s.getLocalAddress().getHostAddress();
        }
    }

    private static byte[] httpGet(URL url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout(3000);
        c.setReadTimeout(3000);
        try (InputStream in = c.getInputStream()) {
            return in.readAllBytes();
        } finally {
            c.disconnect();
        }
    }

    private String soap(String action, String args) throws IOException {
        String body = "<?xml version=\"1.0\"?>"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
                + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"
                + "<u:" + action + " xmlns:u=\"" + serviceType + "\">" + args + "</u:" + action + ">"
                + "</s:Body></s:Envelope>";

        HttpURLConnection c = (HttpURLConnection) new URL(controlUrl).openConnection(Proxy.NO_PROXY);
        c.setRequestMethod("POST");
        c.setConnectTimeout(4000);
        c.setReadTimeout(4000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
        c.setRequestProperty("SOAPAction", "\"" + serviceType + "#" + action + "\"");
        try (OutputStream out = c.getOutputStream()) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        if (in != null) {
            try (in) {
                in.transferTo(buf);
            }
        }
        c.disconnect();
        if (code != 200) {
            throw new IOException("Router refused " + action + " (HTTP " + code + ").");
        }
        return buf.toString(StandardCharsets.UTF_8);
    }

    /** Forwards the same external and internal TCP port to this computer. */
    public void addMapping(int port) throws IOException {
        try {
            addMapping(port, 0);
        } catch (IOException e) {
            // Some routers refuse a permanent mapping; retry with a lease.
            addMapping(port, 3600);
        }
    }

    private void addMapping(int port, int leaseSeconds) throws IOException {
        soap("AddPortMapping",
                "<NewRemoteHost></NewRemoteHost>"
                        + "<NewExternalPort>" + port + "</NewExternalPort>"
                        + "<NewProtocol>TCP</NewProtocol>"
                        + "<NewInternalPort>" + port + "</NewInternalPort>"
                        + "<NewInternalClient>" + localIp + "</NewInternalClient>"
                        + "<NewEnabled>1</NewEnabled>"
                        + "<NewPortMappingDescription>Friend Host</NewPortMappingDescription>"
                        + "<NewLeaseDuration>" + leaseSeconds + "</NewLeaseDuration>");
    }

    public void removeMapping(int port) {
        try {
            soap("DeletePortMapping",
                    "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + port
                            + "</NewExternalPort><NewProtocol>TCP</NewProtocol>");
        } catch (IOException ignored) {
            // Best effort.
        }
    }

    public String externalIp() throws IOException {
        String reply = soap("GetExternalIPAddress", "");
        Matcher m = Pattern.compile("<NewExternalIPAddress>\\s*([^<\\s]*)\\s*</NewExternalIPAddress>").matcher(reply);
        return m.find() ? m.group(1) : "";
    }

    /** False for empty, private and carrier-grade NAT addresses, which friends cannot reach. */
    public static boolean isPublic(String ip) {
        if (ip == null) return false;
        String[] p = ip.split("\\.");
        if (p.length != 4) return false;
        int a, b;
        try {
            a = Integer.parseInt(p[0]);
            b = Integer.parseInt(p[1]);
        } catch (NumberFormatException e) {
            return false;
        }
        if (a == 0 || a == 10 || a == 127) return false;
        if (a == 169 && b == 254) return false;
        if (a == 172 && b >= 16 && b <= 31) return false;
        if (a == 192 && b == 168) return false;
        if (a == 100 && b >= 64 && b <= 127) return false;
        return a < 224;
    }
}
