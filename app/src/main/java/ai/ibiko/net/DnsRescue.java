package ai.ibiko.net;

import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * When the phone's own DNS can't find an API's host ("Unable to resolve host brewkeg.dev": a carrier or Wi-Fi resolver
 * that fails for some names, while the gateway is up), the address is asked of DNS-over-HTTPS at Cloudflare (1.1.1.1)
 * or Google (8.8.8.8), reached by IP so they need no lookup themselves. The connection is then made to that address
 * with the real host name kept for TLS (SNI) and certificate checking, so nothing is trusted that wasn't before.
 * Answers are kept for ten minutes.
 */
public final class DnsRescue {
    private DnsRescue() {
    }

    private static final Map<String, Object[]> CACHE = new ConcurrentHashMap<String, Object[]>();
    static final long KEEP_MS = 600_000;
    private static final Pattern A = Pattern.compile("\"type\"\\s*:\\s*1\\s*,[^}]*?\"data\"\\s*:\\s*\"(\\d{1,3}(?:\\.\\d{1,3}){3})\"");
    private static final Pattern A_OTHER_ORDER = Pattern.compile("\"data\"\\s*:\\s*\"(\\d{1,3}(?:\\.\\d{1,3}){3})\"");

    /** The resolvers asked, in turn: their JSON API, by IP address. */
    static final String[] RESOLVERS = {"https://1.1.1.1/dns-query?type=A&name=", "https://8.8.8.8/resolve?type=A&name=",
        // by name too, when a network blocks resolvers' addresses but its DNS finds these well-known names
        "https://cloudflare-dns.com/dns-query?type=A&name=", "https://dns.google/resolve?type=A&name="};

    /** Where to find {@code host} when the phone's DNS can't; null when the resolvers can't either. */
    public static InetAddress lookup(String host) {
        Object[] kept = CACHE.get(host);
        if (kept != null && System.currentTimeMillis() - (Long) kept[1] < KEEP_MS) {
            return (InetAddress) kept[0];
        }
        for (String r : RESOLVERS) {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(r + java.net.URLEncoder.encode(host, "UTF-8"))
                        .openConnection();
                c.setConnectTimeout(5_000);
                c.setReadTimeout(5_000);
                c.setRequestProperty("Accept", "application/dns-json");
                try (java.io.InputStream in = c.getInputStream()) {
                    String json = new String(readAll(in), java.nio.charset.StandardCharsets.UTF_8);
                    List<String> ips = addresses(json);
                    if (!ips.isEmpty()) {
                        InetAddress a = InetAddress.getByAddress(host, toBytes(ips.get(0)));
                        CACHE.put(host, new Object[]{a, System.currentTimeMillis()});
                        return a;
                    }
                } finally {
                    c.disconnect();
                }
            } catch (IOException | RuntimeException ignored) {
                // the next resolver
            }
        }
        return null;
    }

    /** The IPv4 addresses (type A) in a DNS JSON answer. */
    static List<String> addresses(String json) {
        List<String> out = new ArrayList<String>();
        int answer = json.indexOf("\"Answer\"");
        if (answer < 0) {
            return out;
        }
        String part = json.substring(answer);
        Matcher m = A.matcher(part);
        while (m.find()) {
            out.add(m.group(1));
        }
        if (out.isEmpty()) {
            Matcher any = A_OTHER_ORDER.matcher(part);
            while (any.find()) {
                out.add(any.group(1));
            }
        }
        return out;
    }

    private static byte[] toBytes(String ip) {
        String[] p = ip.split("\\.");
        byte[] b = new byte[4];
        for (int i = 0; i < 4; i++) {
            b[i] = (byte) Integer.parseInt(p[i]);
        }
        return b;
    }

    private static byte[] readAll(java.io.InputStream in) throws IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0 && o.size() < 65536) {
            o.write(buf, 0, n);
        }
        return o.toByteArray();
    }

    /**
     * Sockets to {@code address} that speak TLS as {@code host}: the server sees its own name (SNI) and the certificate
     * is checked against it, exactly as when the phone's DNS works.
     */
    public static final class Sockets extends javax.net.ssl.SSLSocketFactory {
        private final javax.net.ssl.SSLSocketFactory base;
        private final String host;
        private final InetAddress address;

        public Sockets(javax.net.ssl.SSLSocketFactory base, String host, InetAddress address) {
            this.base = base;
            this.host = host;
            this.address = address;
        }

        private java.net.Socket wrap(java.net.Socket plain, int port) throws IOException {
            javax.net.ssl.SSLSocket s = (javax.net.ssl.SSLSocket) base.createSocket(plain, host, port, true);
            javax.net.ssl.SSLParameters p = s.getSSLParameters();
            p.setServerNames(java.util.Collections.<javax.net.ssl.SNIServerName>singletonList(new javax.net.ssl.SNIHostName(host)));
            s.setSSLParameters(p);
            return s;
        }

        @Override
        public java.net.Socket createSocket(java.net.Socket s, String h, int port, boolean autoClose) throws IOException {
            return wrap(s, port);
        }

        @Override
        public java.net.Socket createSocket(String h, int port) throws IOException {
            java.net.Socket plain = new java.net.Socket();
            plain.connect(new java.net.InetSocketAddress(address, port), 6_000);
            return wrap(plain, port);
        }

        @Override
        public java.net.Socket createSocket(String h, int port, InetAddress local, int localPort) throws IOException {
            return createSocket(h, port);
        }

        @Override
        public java.net.Socket createSocket(InetAddress a, int port) throws IOException {
            return createSocket(host, port);
        }

        @Override
        public java.net.Socket createSocket(InetAddress a, int port, InetAddress local, int localPort) throws IOException {
            return createSocket(host, port);
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return base.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return base.getSupportedCipherSuites();
        }
    }
}
