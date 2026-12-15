package ai.ibiko.marketing;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ai.ibiko.brain.MiniJson;

/**
 * The Nigerian marketplaces a product is looked up on, and reading one listing the owner has open: its title, price,
 * seller and condition. The owner browses the site as anyone would; Ibiko only reads the page they chose to add.
 */
public final class PriceSites {
    private PriceSites() {
    }

    /** The sites, in the order shown: name and search address (the product is added at the end). */
    public static final String[][] SITES = {
            {"Jiji", "https://jiji.ng/search?query="},
            {"Jumia", "https://www.jumia.com.ng/catalog/?q="},
            {"Konga", "https://www.konga.com/search?search="},
            {"Facebook Marketplace", "https://www.facebook.com/marketplace/search/?query="},
            {"Slot", "https://slot.ng/catalogsearch/result/?q="},
    };

    /** The search page for a product on a site, or null for an unknown site. */
    public static String search(String site, String product) {
        for (String[] s : SITES) {
            if (s[0].equals(site)) {
                return s[1] + URLEncoder.encode(product == null ? "" : product.trim(), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    /** The site a web address belongs to ("" when it is none of them). */
    public static String siteOf(String url) {
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        if (u.contains("jiji.ng")) {
            return "Jiji";
        }
        if (u.contains("jumia.com")) {
            return "Jumia";
        }
        if (u.contains("konga.com")) {
            return "Konga";
        }
        if (u.contains("facebook.com")) {
            return "Facebook Marketplace";
        }
        if (u.contains("slot.ng")) {
            return "Slot";
        }
        return "";
    }

    /** What the page reader collects in the browser (see {@link #READER}). */
    public static final String READER = "(function(){var ld=[];document.querySelectorAll('script[type=\"application/ld+json\"]')"
            + ".forEach(function(s){ld.push(s.textContent)});var meta={};document.querySelectorAll('meta[property],meta[name],meta[itemprop]')"
            + ".forEach(function(m){var k=m.getAttribute('property')||m.getAttribute('name')||m.getAttribute('itemprop');"
            + "if(k&&k.match(/price|title|currency|condition/i))meta[k]=m.getAttribute('content')});"
            + "return JSON.stringify({url:location.href,title:document.title,ld:ld,meta:meta,"
            + "text:(document.body?document.body.innerText:'').slice(0,4000)})})()";

    private static final Pattern NAIRA = Pattern.compile("(?:₦|NGN|N)\\s?([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{3,9})(?:\\.[0-9]{2})?");

    /**
     * The listing in what {@link #READER} returned: price from the page's product data first, then its price tags,
     * then the first naira amount in its words. Null when no price is found.
     */
    public static Deal.Offer read(String readerJson) {
        Map<String, Object> page;
        try {
            Object o = MiniJson.parse(readerJson);
            if (o instanceof String) { // the browser hands the JSON back as a quoted string
                o = MiniJson.parse((String) o);
            }
            page = MiniJson.obj(o);
        } catch (RuntimeException e) {
            return null;
        }
        Deal.Offer f = new Deal.Offer();
        f.url = MiniJson.str(page.get("url"), "");
        f.site = siteOf(f.url);
        f.title = clean(MiniJson.str(page.get("title"), ""));
        String text = MiniJson.str(page.get("text"), "");
        for (Object ld : MiniJson.list(page.get("ld"))) {
            try {
                fromData(MiniJson.parse(MiniJson.str(ld, "")), f);
            } catch (RuntimeException ignored) {
                // a page's broken data is skipped
            }
            if (f.price > 0) {
                break;
            }
        }
        Map<String, Object> meta = MiniJson.obj(page.get("meta"));
        if (f.price <= 0) {
            for (String k : new String[] {"product:price:amount", "og:price:amount", "price"}) {
                long p = amount(MiniJson.str(meta.get(k), ""));
                if (p > 0) {
                    f.price = p;
                    break;
                }
            }
        }
        if (f.price <= 0) {
            Matcher m = NAIRA.matcher(text);
            if (m.find()) {
                f.price = amount(m.group(1));
            }
        }
        if (f.price <= 0) {
            return null;
        }
        if (f.condition.isEmpty()) {
            f.condition = condition(text);
        }
        String ogTitle = MiniJson.str(meta.get("og:title"), "");
        if (!ogTitle.isEmpty()) {
            f.title = clean(ogTitle);
        }
        return f;
    }

    /** schema.org Product data: name, offers (price or lowPrice), seller and condition. */
    @SuppressWarnings("unchecked")
    static void fromData(Object data, Deal.Offer f) {
        if (data instanceof List) {
            for (Object x : (List<Object>) data) {
                fromData(x, f);
                if (f.price > 0) {
                    return;
                }
            }
            return;
        }
        Map<String, Object> m = MiniJson.obj(data);
        if (m.containsKey("@graph")) {
            fromData(m.get("@graph"), f);
            return;
        }
        String type = String.valueOf(m.get("@type"));
        if (!type.contains("Product") && !type.contains("Offer")) {
            return;
        }
        String name = MiniJson.str(m.get("name"), "");
        if (!name.isEmpty()) {
            f.title = clean(name);
        }
        Object offers = m.containsKey("offers") ? m.get("offers") : type.contains("Offer") ? m : null;
        if (offers instanceof List && !((List<Object>) offers).isEmpty()) {
            offers = ((List<Object>) offers).get(0);
        }
        Map<String, Object> of = MiniJson.obj(offers);
        long p = amount(MiniJson.str(of.get("price"), ""));
        if (p <= 0) {
            p = amount(MiniJson.str(of.get("lowPrice"), ""));
        }
        if (p <= 0 && of.get("price") instanceof Number) {
            p = Math.round(((Number) of.get("price")).doubleValue());
        }
        f.price = p;
        Object seller = of.get("seller");
        String s = seller instanceof Map ? MiniJson.str(MiniJson.obj(seller).get("name"), "") : MiniJson.str(seller, "");
        if (!s.isEmpty()) {
            f.seller = s;
        }
        String c = MiniJson.str(of.containsKey("itemCondition") ? of.get("itemCondition") : m.get("itemCondition"), "");
        if (!c.isEmpty()) {
            f.condition = c.replaceAll(".*/", "").replace("Condition", "");
        }
    }

    /** "₦ 1,250,000.00" → 1250000; 0 when there is no amount. */
    static long amount(String s) {
        if (s == null) {
            return 0;
        }
        String t = s.replaceAll("[^0-9.]", "");
        if (t.isEmpty()) {
            return 0;
        }
        try {
            return Math.round(Double.parseDouble(t.indexOf('.') != t.lastIndexOf('.') ? t.replace(".", "") : t));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The condition the listing states in its words ("" when it says none). */
    static String condition(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (t.contains("foreign used")) {
            return "Foreign Used";
        }
        if (t.contains("nigerian used") || t.contains("locally used")) {
            return "Nigerian Used";
        }
        if (t.contains("refurbished")) {
            return "Refurbished";
        }
        if (t.contains("brand new")) {
            return "Brand New";
        }
        return "";
    }

    /** A page title without the site's own name: "iPhone 12 in Ikeja | Jiji.ng" → "iPhone 12 in Ikeja". */
    static String clean(String title) {
        String t = title == null ? "" : title.trim();
        t = t.replaceAll("\\s*[|\\-–]\\s*(Jiji|Jumia|Konga|Facebook|Slot)[^|\\-–]*$", "");
        return t.length() > 120 ? t.substring(0, 120) : t;
    }
}
