package ai.ibiko.chat.ui;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * The Privacy Policy and Terms of Use kept in the app (assets/legal), with who provides Ibiko, how to reach them, the
 * law that applies and the date filled in, and the open-source licences Ibiko ships with.
 */
public final class Legal {
    private Legal() {
    }

    /** Who provides Ibiko, as the policies name them. */
    public static final String OWNER = "Capital Oracle Projects";
    /** How users reach them about privacy or the terms. */
    public static final String CONTACT = "08114242536 (from outside Nigeria, +234 811 424 2536)";
    /** The law the terms are under. */
    public static final String COUNTRY = "the Federal Republic of Nigeria";
    /** When this version of the policies took effect. */
    public static final String DATE = "12 December 2026";

    public static final String PRIVACY = "privacy", TERMS = "terms";

    /** A policy page with its details filled in. */
    public static String fill(String html) {
        return html.replace("{{OWNER}}", OWNER).replace("{{CONTACT}}", CONTACT).replace("{{COUNTRY}}", COUNTRY)
                .replace("{{DATE}}", DATE);
    }

    static String page(android.content.Context c, String name) {
        try (InputStream in = c.getAssets().open("legal/" + name + ".html")) {
            return fill(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return "<p>The page couldn't be opened.</p>";
        }
    }

    /** The licences of the parts Ibiko is built with, as one page. */
    static String licences(android.content.Context c) {
        StringBuilder b = new StringBuilder("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\""
                + " content=\"width=device-width, initial-scale=1\"><style>:root{--bg:#fff;--fg:#1b1b1b}"
                + "@media (prefers-color-scheme:dark){:root{--bg:#121212;--fg:#ececec}}body{background:var(--bg);color:var(--fg);"
                + "font:14px/1.5 sans-serif;padding:16px}pre{white-space:pre-wrap;font-size:12px}</style></head><body>"
                + "<h1>Open-source licences</h1>");
        try {
            String[] names = c.getAssets().list("licenses");
            for (String n : names == null ? new String[0] : names) {
                try (InputStream in = c.getAssets().open("licenses/" + n)) {
                    b.append("<h2>").append(esc(n.replace("_LICENSE.txt", "").replace('_', ' '))).append("</h2><pre>")
                            .append(esc(new String(in.readAllBytes(), StandardCharsets.UTF_8))).append("</pre>");
                }
            }
        } catch (IOException e) {
            b.append("<p>The licences couldn't be read.</p>");
        }
        return b.append("</body></html>").toString();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static void open(android.app.Activity a, String html) {
        a.startActivity(new android.content.Intent(a, HtmlViewActivity.class).putExtra(HtmlViewActivity.EXTRA_HTML, html));
    }
}
