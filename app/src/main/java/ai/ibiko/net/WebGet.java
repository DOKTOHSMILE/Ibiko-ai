package ai.ibiko.net;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * A plain HTTPS GET for public reference sites (Wikipedia's API and image server): short timeouts, a size cap, an
 * honest User-Agent. Blocking; call off the main thread. Null on any failure.
 */
public final class WebGet {
    private WebGet() {
    }

    public static final String AGENT = "Ibiko/0.23 (https://github.com/DOKTOHSMILE/Dvine-ai-frontend)";

    /**
     * Whether every address {@code host} names is on the public internet. A page Ibiko read, or the model, could ask
     * for a page on the phone's own network (a router's admin page, a local server), so loopback, private, link-local,
     * carrier-grade and unique-local addresses are refused. An address that can't be looked up is refused too.
     */
    static boolean publicHost(String host) {
        if (host == null || host.isEmpty() || host.equalsIgnoreCase("localhost") || host.toLowerCase(java.util.Locale.US).endsWith(".local")) {
            return false;
        }
        java.net.InetAddress[] all;
        try {
            all = java.net.InetAddress.getAllByName(host);
        } catch (java.net.UnknownHostException | SecurityException e) {
            return false; // not looked up now: not let through to be looked up again (it could answer differently)
        }
        for (java.net.InetAddress a : all) {
            if (!publicAddress(a)) {
                return false;
            }
        }
        return true;
    }

    static boolean publicAddress(java.net.InetAddress a) {
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
                || a.isMulticastAddress()) {
            return false;
        }
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int x = b[0] & 0xff, y = b[1] & 0xff;
            return !(x == 100 && y >= 64 && y < 128) && x != 0; // carrier-grade NAT 100.64/10, and 0/8
        }
        return (b[0] & 0xfe) != 0xfc; // IPv6 unique-local fc00::/7
    }

    public static byte[] get(String url, int timeoutMs, int maxBytes) {
        if (url == null || !url.startsWith("https://")) {
            return null;
        }
        HttpURLConnection c = null;
        try {
            String at = url;
            for (int hop = 0; ; hop++) {
                if (!publicHost(new URL(at).getHost())) {
                    return null; // a page or the model can't send Ibiko to the phone's own network
                }
                c = (HttpURLConnection) new URL(at).openConnection();
                c.setInstanceFollowRedirects(false); // each hop is checked here: auto-follow skipped the check
                c.setConnectTimeout(timeoutMs);
                c.setReadTimeout(timeoutMs);
                c.setRequestProperty("User-Agent", AGENT);
                int status = c.getResponseCode();
                String next = status >= 300 && status < 400 ? c.getHeaderField("Location") : null;
                if (next != null && hop < 5) {
                    URL to = new URL(new URL(at), next);
                    c.disconnect();
                    if (!"https".equalsIgnoreCase(to.getProtocol())) {
                        return null;
                    }
                    at = to.toString();
                    continue;
                }
                if (status != 200) {
                    return null;
                }
                break;
            }
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) {
                    out.write(b, 0, n);
                    if (out.size() > maxBytes) {
                        return null;
                    }
                }
                return out.toByteArray();
            }
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    /** What a page fetch got: the text (possibly cut at the limit), or why there is none. */
    public static final class Page {
        public final int status;
        public final String body, why;

        Page(int status, String body, String why) {
            this.status = status;
            this.body = body;
            this.why = why;
        }
    }

    /** A browser-like User-Agent: many sites refuse a bare client. */
    public static final String BROWSER = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 Ibiko";

    /**
     * Any https page for reading: a big page is cut at {@code maxBytes} rather than dropped, redirects are followed,
     * and a failure says why ("404", "the site didn't answer"). Blocking; call off the main thread.
     */
    /**
     * Whether a redirect stays on the site the cookies belong to: the same host, a host under that exact host, or the
     * bare name after one leading www./m./mobile. is taken off both sides. A sibling such as {@code evil.facebook.com}
     * is not the bare site of {@code www.facebook.com}. Never a parent ({@code mail.example.com} cookies don't go to
     * {@code example.com}).
     */
    static boolean sameSite(String host, String to) {
        if (host == null || to == null) {
            return false;
        }
        String h = host.toLowerCase(java.util.Locale.ROOT), t = to.toLowerCase(java.util.Locale.ROOT);
        if (t.equals(h) || t.endsWith("." + h)) {
            return true;
        }
        String bare = bareHost(h);
        String tBare = bareHost(t);
        if (bare.equals(h) && tBare.equals(t)) {
            return false;
        }
        return t.equals(bare) || tBare.equals(bare);
    }

    /** {@code www.facebook.com}, {@code m.facebook.com} and {@code mobile.facebook.com} are {@code facebook.com}. */
    private static String bareHost(String host) {
        return host.replaceFirst("^(www|m|mobile)\\.(?=[^.]+\\.[^.]+)", "");
    }

    public static Page page(String url, int timeoutMs, int maxBytes) {
        return page(url, timeoutMs, maxBytes, null);
    }

    /** The same fetch, sending the account's cookies so a signed-in plain page can be read. */
    public static Page page(String url, int timeoutMs, int maxBytes, String cookie) {
        if (url == null || !url.startsWith("https://")) {
            return new Page(0, null, "only https addresses can be fetched");
        }
        HttpURLConnection c = null;
        try {
            // with the account's cookies, redirects are followed by hand: HttpURLConnection sends a header set here to
            // wherever it is redirected, so a link shortener's redirect handed the person's session to another site
            boolean withCookie = cookie != null && !cookie.isEmpty();
            String host = new URL(url).getHost();
            String at = url;
            int status = 0;
            for (int hop = 0; ; hop++) {
                if (!publicHost(new URL(at).getHost())) {
                    return new Page(0, null, "that address is on this phone's own network, which Ibiko doesn't fetch");
                }
                c = (HttpURLConnection) new URL(at).openConnection();
                c.setInstanceFollowRedirects(false); // every hop is checked here: auto-follow skipped the check above
                c.setConnectTimeout(timeoutMs);
                c.setReadTimeout(timeoutMs);
                c.setRequestProperty("User-Agent", BROWSER);
                c.setRequestProperty("Accept", "text/html,text/plain,application/json;q=0.9,*/*;q=0.8");
                c.setRequestProperty("Accept-Language", "en");
                if (withCookie && sameSite(host, new URL(at).getHost())) {
                    c.setRequestProperty("Cookie", cookie.replace("\r", "").replace("\n", ""));
                }
                status = c.getResponseCode();
                String next = status >= 300 && status < 400 ? c.getHeaderField("Location") : null;
                if (next == null || hop >= 5) {
                    break;
                }
                java.net.URL to = new URL(new URL(at), next);
                c.disconnect();
                if (!"https".equalsIgnoreCase(to.getProtocol())) {
                    return new Page(status, null, "it redirected to an address that isn't https");
                }
                at = to.toString();
            }
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) {
                try (InputStream i = in) {
                    byte[] b = new byte[16384];
                    int n;
                    while (out.size() < maxBytes && (n = i.read(b)) > 0) {
                        out.write(b, 0, Math.min(n, maxBytes - out.size()));
                    }
                }
            }
            String body = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            if (status < 200 || status >= 300) {
                return new Page(status, null, "the site said " + status);
            }
            return new Page(status, body, null);
        } catch (java.net.UnknownHostException e) {
            return new Page(0, null, "no such site (" + e.getMessage() + ")");
        } catch (java.net.SocketTimeoutException e) {
            return new Page(0, null, "the site didn't answer in time");
        } catch (java.io.IOException | RuntimeException e) {
            return new Page(0, null, "it couldn't be reached (" + e.getClass().getSimpleName() + ")");
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }
}
