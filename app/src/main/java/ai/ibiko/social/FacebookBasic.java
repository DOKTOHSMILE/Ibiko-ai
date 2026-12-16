package ai.ibiko.social;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Facebook's HTML-only site, the one small phones' browsers get at www.facebook.com: plain pages and a plain post form,
 * no scripts, so it loads fast on a slow line. Facebook decides who gets it from the browser and the phone's network,
 * so it is found on the phone itself: www.facebook.com is asked as each simple browser in turn, with the owner's own
 * sign-in, and the first that is given the HTML-only site is kept and used for Facebook from then on. When none is,
 * Facebook is used as before. Asked again once a week (a day after finding none).
 */
public final class FacebookBasic {
    public static final String HOME = "https://www.facebook.com/";
    /** Simple phone browsers, the small Tecno and itel phones' own first. */
    static final String[] BROWSERS = {
        "TECNO-T301/1.0 Release/12.1.2014 Browser/MAUI-1.0 Profile/MIDP-2.0 Configuration/CLDC-1.1",
        "Opera/9.80 (MAUI Runtime; Opera Mini/4.4.39001/191.315; U; en) Presto/2.12.423 Version/12.16",
        "Opera/9.80 (J2ME/MIDP; Opera Mini/9.80 (S60; SymbOS; Opera Mobi/23.348; U; en) Presto/2.5.25 Version/10.54",
        "Nokia105/2.0 Profile/MIDP-2.1 Configuration/CLDC-1.1 Browser/MAUI",
        "itel-it5606/1.0 Release/2017 Browser/MAUI Profile/MIDP-2.0 Configuration/CLDC-1.1",
        "Mozilla/5.0 (Mobile; Nokia_8110_4G; rv:48.0) Gecko/48.0 Firefox/48.0 KAIOS/2.5",
        "UCWEB/2.0 (MIDP-2.0; U; Adr 9.0.0) UCBrowser U2/1.0.0 Gecko/63.0 Mobile",
    };
    static final long WEEK = 7L * 24 * 3600_000L, DAY = 24 * 3600_000L;
    private static final String PREFS = "ibiko_facebook_basic", AGENT = "agent", WHEN = "when";
    private static final int MOST_BYTES = 768 * 1024;

    private FacebookBasic() {
    }

    /** The browser identity that gets Facebook's HTML-only site on this phone; "" when none has (yet). */
    public static String agent(Context c) {
        return prefs(c).getString(AGENT, "");
    }

    /** True when the page is Facebook's HTML-only site: its plain post form or feed, not the app that needs scripts. */
    static boolean basic(String html) {
        if (html == null || html.isEmpty()) {
            return false;
        }
        String h = html.toLowerCase(java.util.Locale.ROOT);
        return h.contains("name=\"xc_message\"") || h.contains("/composer/mbasic/") || h.contains("id=\"m_news_feed_stream\"")
                || h.contains("name=\"view_post\"");
    }

    /**
     * Finds the browser identity that gets the HTML-only site, when it is time to look again; the one kept, or "".
     * Off the main thread: it reads pages.
     */
    public static synchronized String find(Context c) {
        SharedPreferences sp = prefs(c);
        long now = System.currentTimeMillis(), last = sp.getLong(WHEN, 0);
        String kept = sp.getString(AGENT, "");
        if (now - last < (kept.isEmpty() ? DAY : WEEK) && last <= now) {
            return kept;
        }
        String cookies;
        try {
            cookies = CookieManager.getInstance().getCookie(HOME);
        } catch (RuntimeException e) {
            cookies = null;
        }
        if (cookies == null || !cookies.contains("c_user=")) {
            return kept; // not signed in to Facebook here: the HTML-only site is only worth it for the owner's own feed
        }
        String found = "";
        for (String ua : BROWSERS) {
            if (basic(fetch(HOME, ua, cookies))) {
                found = ua;
                break;
            }
        }
        sp.edit().putString(AGENT, found).putLong(WHEN, now).apply();
        return found;
    }

    /** The page at {@code url} as that browser sees it, following Facebook's own redirects; "" when it can't be read. */
    static String fetch(String url, String ua, String cookies) {
        String at = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection h = null;
            try {
                h = (HttpURLConnection) new URL(at).openConnection();
                h.setInstanceFollowRedirects(false);
                h.setConnectTimeout(15_000);
                h.setReadTimeout(20_000);
                h.setRequestProperty("User-Agent", ua);
                h.setRequestProperty("Cookie", cookies);
                h.setRequestProperty("Accept", "text/html,application/xhtml+xml");
                int code = h.getResponseCode();
                if (code >= 300 && code < 400) {
                    String next = h.getHeaderField("Location");
                    if (next == null) {
                        return "";
                    }
                    URL to = new URL(new URL(at), next);
                    if (!"https".equals(to.getProtocol()) || !(to.getHost().equals("facebook.com") || to.getHost().endsWith(".facebook.com"))) {
                        return ""; // only Facebook's own pages
                    }
                    at = to.toString();
                    continue;
                }
                if (code != 200) {
                    return "";
                }
                try (InputStream in = h.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] b = new byte[16 * 1024];
                    for (int n; (n = in.read(b)) > 0 && out.size() < MOST_BYTES; ) {
                        out.write(b, 0, n);
                    }
                    return new String(out.toByteArray(), StandardCharsets.UTF_8);
                }
            } catch (IOException | RuntimeException e) {
                return "";
            } finally {
                if (h != null) {
                    h.disconnect();
                }
            }
        }
        return "";
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
