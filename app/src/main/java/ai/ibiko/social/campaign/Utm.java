package ai.ibiko.social.campaign;

import java.util.Locale;

/**
 * Tags the campaign's own link in a post with where the visit came from (utm_source the network, utm_medium social,
 * utm_campaign the campaign), so the owner's site statistics show which network and campaign brought each visitor.
 * Only the owner's link is tagged, never another site's, and a link already tagged is left as it is. Pure Java.
 */
public final class Utm {
    private Utm() {
    }

    /** The campaign's name as a tag: lower case, words joined by dashes. */
    static String slug(String name) {
        String s = (name == null ? "" : name).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return s.isEmpty() ? "campaign" : s.length() > 40 ? s.substring(0, 40).replaceAll("-$", "") : s;
    }

    /** {@code link} with the tags added. */
    static String tagged(String link, String network, String campaign) {
        if (link.contains("utm_")) {
            return link;
        }
        int hash = link.indexOf('#');
        String base = hash < 0 ? link : link.substring(0, hash), frag = hash < 0 ? "" : link.substring(hash);
        return base + (base.contains("?") ? "&" : "?") + "utm_source=" + network + "&utm_medium=social&utm_campaign="
                + slug(campaign) + frag;
    }

    /**
     * The post's words with every appearance of the owner's {@code link} tagged; unchanged when there's no link, it
     * isn't in the words, or it is a chat link (wa.me, t.me), where tags break nothing but help nothing.
     */
    public static String tag(String text, String link, String network, String campaign) {
        if (text == null || link == null) {
            return text;
        }
        String l = link.trim().replaceAll("[.,;:!?)]+$", "");
        if (l.isEmpty() || !text.contains(l) || l.matches("(?i)^(https?://)?(wa\\.me|api\\.whatsapp\\.com|chat\\.whatsapp\\.com|t\\.me)/.*")) {
            return text;
        }
        String done = tagged(l, network == null || network.isEmpty() ? "social" : network, campaign);
        StringBuilder out = new StringBuilder();
        int from = 0;
        while (true) {
            int at = text.indexOf(l, from);
            if (at < 0) {
                break;
            }
            int end = at + l.length();
            // the link itself, not the start of a longer one (example.com inside example.com/shop)
            boolean whole = end >= text.length() || !String.valueOf(text.charAt(end)).matches("[A-Za-z0-9/?&=#%_~+-]");
            out.append(text, from, at).append(whole ? done : l);
            from = end;
        }
        return out.append(text.substring(from)).toString();
    }
}
