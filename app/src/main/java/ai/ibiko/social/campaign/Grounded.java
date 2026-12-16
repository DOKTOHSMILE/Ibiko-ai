package ai.ibiko.social.campaign;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps ad words tied to what is actually sold. A headline, a line under it or a post may only make a selling claim the
 * business gave in its brief: no invented "no middleman", "prices are rising", "a friend nearly paid…", and no filler
 * about the advert itself ("real photos", "real plots") when photos aren't what is sold.
 */
public final class Grounded {

    /** The rule every copy prompt carries. */
    public static final String RULE = "Sell the product itself: every headline, line and post names what is sold and"
            + " gives a real reason to buy it taken from the brief (what it is, where it is, its size, its price, what"
            + " comes with it, how to buy or see it). Never invent a selling point, story, comparison or claim the brief"
            + " doesn't state: no \"no middleman\", \"no agent fee\", \"owner direct\", \"prices are rising\", \"selling"
            + " fast\", \"verified\", \"a friend nearly paid…\" unless the brief says it. No filler about the advert itself"
            + " (\"real photos\", \"real plots\", \"see the pictures\"). Never write a website, web address or social handle"
            + " the brief doesn't give: only its own link and WhatsApp chat link.";

    /** {claim, the brief words that back it}; a claim with no backing word may never be made. */
    private static final String[][] CLAIMS = {
            {"middle ?m[ae]n|agents?\\b|agent'?s|markup|mark-up|brokers?\\b|commission", "middle ?m[ae]n|agent|broker|commission|markup"},
            {"owner[- ]direct|direct (from|with) (the )?owner|deal (directly |direct )?with (the )?owner|from the owner", "owner|direct"},
            {"rising|appreciat|goes? up in value|value (will )?(grow|double|rise)|prices? (are |is )?(going|climbing|rising)|grows? in value", "rising|appreciat|grow|invest|value"},
            {"selling fast|going fast|limited (plots|units|stock|slots)|few (plots |units )?left|only \\d+ left|last chance|before (it'?s|they'?re) gone", "limited|left|selling fast|few"},
            {"verified|certified|genuine|authentic|no (fake|scam)|scam[- ]free|secure (title|documents?)|c of o|clean title|survey(ed)?|gazette", "verif|certif|genuine|authentic|c of o|title|survey|gazette|document"},
            {"guarantee", "guarantee"},
            {"cheapest|best price|lowest price|unbeatable", "cheapest|best price|lowest|unbeatable"},
            {"\\b(a|my|our) (friend|cousin|neighbou?r|brother|sister|client|customer)\\b|someone (i|we) know|customers? (say|said|told)", "\\Z\\A"},
            {"\\breal (photos?|pictures?|images?|plots?|land|properties|property|products?|listings?)\\b", "\\Z\\A"},
            {"\\b(photos?|pictures?|images?)\\b", "photo|picture|image|photograph"},
    };

    private Grounded() {
    }

    /** The first claim in {@code text} the brief doesn't back, as written; "" when every claim is backed. */
    public static String unbacked(String text, String brief) {
        if (text == null || text.trim().isEmpty()) {
            return "";
        }
        String site = madeUpSite(text, brief);
        if (!site.isEmpty()) {
            return site;
        }
        String t = text.toLowerCase(Locale.ROOT);
        // the links' own words ("…/land-and-plots-for-sale…", "?text=Hello I saw your post") are not claims
        t = t.replaceAll("https?://\\S+|wa\\.me/\\S+|www\\.\\S+", " ");
        String b = brief == null ? "" : brief.toLowerCase(Locale.ROOT);
        for (String[] c : CLAIMS) {
            Matcher m = Pattern.compile(c[0]).matcher(t);
            if (m.find() && !Pattern.compile(c[1]).matcher(b).find()) {
                return m.group().trim();
            }
        }
        return "";
    }

    /** A web address: a link, or a bare name with a web ending ("valineto3.com", "www.shop.ng"). */
    private static final Pattern SITE = Pattern.compile("(?i)(?:https?://)?(?:www\\.)?((?:[a-z0-9][a-z0-9-]*\\.)+"
            + "(?:com|ng|net|org|co|io|shop|store|biz|info|online|site|africa|uk|us))\\b(?:/\\S*)?");

    /** Hosts that are never made up: WhatsApp's own chat links. */
    private static final String[] ALWAYS = {"wa.me", "api.whatsapp.com", "chat.whatsapp.com", "whatsapp.com"};

    /** The first web address in {@code text} the brief doesn't give (its host not in the brief), or "". */
    public static String madeUpSite(String text, String brief) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String b = brief == null ? "" : brief.toLowerCase(Locale.ROOT);
        Matcher m = SITE.matcher(text);
        while (m.find()) {
            String host = m.group(1).toLowerCase(Locale.ROOT);
            boolean known = b.contains(host);
            for (String a : ALWAYS) {
                known |= host.equals(a) || host.endsWith("." + a);
            }
            if (!known && host.matches(".*[a-z].*\\.[a-z]{2,}")) {
                return m.group().trim();
            }
        }
        return "";
    }

    /** A plain headline from what is sold: the product's name, else the offer's first words. */
    public static String headline(Campaign.Brief brief, Product shown) {
        String s = shown != null && !shown.name.trim().isEmpty() ? shown.name.trim() : brief == null ? "" : brief.offer.trim();
        s = s.replaceAll("\\s+", " ");
        String[] w = s.split(" ");
        if (w.length > 6) {
            s = String.join(" ", java.util.Arrays.copyOf(w, 6));
        }
        return s.replaceAll("[,.;:]+$", "");
    }

    /** The line under it: the product's price when it has one, else "". */
    public static String line(Product shown) {
        return shown == null || shown.price.trim().isEmpty() ? "" : shown.price.trim();
    }
}
