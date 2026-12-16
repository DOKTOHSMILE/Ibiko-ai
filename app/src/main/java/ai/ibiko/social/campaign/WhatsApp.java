package ai.ibiko.social.campaign;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * WhatsApp, the free way: a click-to-chat link (wa.me) put in posts and replies, so a customer opens a chat with the
 * business in one tap, and posts handed to WhatsApp itself to share to Status or a group. No WhatsApp Business
 * Platform, no per-message cost, no server. Pure Java.
 */
public final class WhatsApp {
    /** WhatsApp, then WhatsApp Business: the apps a post can be handed to. */
    public static final String[] APPS = {"com.whatsapp", "com.whatsapp.w4b"};

    /** The WhatsApp apps on this phone, WhatsApp first then WhatsApp Business. */
    public static java.util.List<String> installed(android.content.pm.PackageManager pm) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (String p : APPS) {
            try {
                pm.getPackageInfo(p, 0);
                out.add(p);
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                // not this one
            }
        }
        return out;
    }

    /** What the app is called. */
    public static String name(String pkg) {
        return "com.whatsapp.w4b".equals(pkg) ? "WhatsApp Business" : "WhatsApp";
    }

    private WhatsApp() {
    }

    /**
     * The chat link for what the person gave: a wa.me or api.whatsapp.com link stays as it is; a phone number in
     * international form ("+234 803 123 4567") becomes https://wa.me/2348031234567, with {@code message} typed in for the
     * customer when given. Null for a local number without a country code ("0803…": the country can't be guessed) or
     * anything else.
     */
    public static String link(String given, String message) {
        String g = given == null ? "" : given.trim();
        if (g.isEmpty()) {
            return null;
        }
        if (isLink(g)) {
            return g.startsWith("http") ? g : "https://" + g;
        }
        if (!g.matches("[+0-9 ()\\-.]{7,24}")) {
            return null;
        }
        boolean plus = g.startsWith("+") || g.startsWith("00");
        String digits = g.replaceAll("\\D", "");
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
        }
        if (!plus && digits.matches("0[789][01]\\d{8}")) {
            digits = "234" + digits.substring(1); // a Nigerian mobile number written the local way: 0803… is +234 803…
        }
        if (!plus && digits.startsWith("0") || digits.length() < 8 || digits.length() > 15) {
            return null; // a local number, or not a phone number
        }
        String m = message == null ? "" : message.trim();
        return "https://wa.me/" + digits + (m.isEmpty() ? "" : "?text=" + URLEncoder.encode(m, StandardCharsets.UTF_8).replace("+", "%20"));
    }

    private static final java.util.regex.Pattern WA_NUMBER = java.util.regex.Pattern.compile(
            "(?i)(wa\\.me/|api\\.whatsapp\\.com/send/?\\?phone=)(\\+|%2B|00)?(\\d[\\d\\-]{6,20}\\d)");

    /**
     * A wa.me link in a post that WhatsApp can't open, made one it can: the number goes in as digits with its country
     * code and no "+" ("wa.me/+234 803…" and "wa.me/0803…" both become "wa.me/234803…").
     */
    public static String fixLinks(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        java.util.regex.Matcher m = WA_NUMBER.matcher(text);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String digits = m.group(3).replaceAll("\\D", "");
            if (m.group(2) == null && digits.matches("0[789][01]\\d{8}")) {
                digits = "234" + digits.substring(1); // a Nigerian number written the local way
            }
            m.appendReplacement(b, java.util.regex.Matcher.quoteReplacement(m.group(1) + digits));
        }
        m.appendTail(b);
        return b.toString();
    }

    /** A WhatsApp chat link (wa.me/…, api.whatsapp.com/send…, chat.whatsapp.com/… for a group). */
    public static boolean isLink(String s) {
        String t = s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        return t.startsWith("wa.me/") || t.startsWith("api.whatsapp.com/") || t.startsWith("chat.whatsapp.com/");
    }

    /** What a customer is offered to say when they open the chat. */
    public static String greeting(Campaign.Brief b) {
        String about = b.offer.isEmpty() ? b.business : b.offer;
        about = about.replaceAll("\\s+", " ").trim();
        if (about.length() > 60) {
            int cut = about.lastIndexOf(' ', 60);
            about = about.substring(0, cut > 20 ? cut : 60);
        }
        return about.isEmpty() ? "Hello, I saw your post." : "Hello, I saw your post about " + about + ".";
    }

    /**
     * The post with the chat link at its end, when it isn't in it already and there is room ({@code most} characters);
     * a post with no room for it is left as it is.
     */
    public static String withLink(String post, String chat, int most) {
        String p = post == null ? "" : post.trim();
        if (chat == null || chat.isEmpty() || p.contains(chat) || containsLink(p)) {
            return p;
        }
        String n = number(chat);
        String add = "\n\nChat with us on WhatsApp" + (n.isEmpty() ? "" : " " + n) + ": " + chat;
        if (p.length() + add.length() <= most) {
            return p + add;
        }
        if (most == 280) {
            return p + "\n\n" + lead(chat) + chat; // X: counted as 23 there, and the words make room when it goes out
        }
        String shortAdd = "\n\n" + lead(chat) + chat;
        return p.length() + shortAdd.length() <= most ? p + shortAdd : p;
    }

    /**
     * The number in a WhatsApp chat link as people read and dial it, with its plus: "+234 811 424 2536" for
     * https://wa.me/2348114242536?text=…; "" when it isn't a number link. The link itself keeps no plus: wa.me wants
     * digits only, so the number is written beside it.
     */
    public static String number(String chat) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)(?:wa\\.me/|phone=)\\+?(\\d{8,15})").matcher(chat == null ? "" : chat);
        return m.find() ? AdPoster.phone("+" + m.group(1)) : "";
    }

    /** "WhatsApp +234 811 424 2536: " for a number link, else "WhatsApp: ". */
    public static String lead(String chat) {
        String n = number(chat);
        return n.isEmpty() ? "WhatsApp: " : "WhatsApp " + n + ": ";
    }

    /** True when the post already has a WhatsApp chat link in it. */
    public static boolean hasLink(String p) {
        return containsLink(p == null ? "" : p);
    }

    private static boolean containsLink(String p) {
        for (String w : p.split("\\s+")) {
            if (isLink(w.replaceAll("[).,!]+$", ""))) {
                return true;
            }
        }
        return false;
    }
}
