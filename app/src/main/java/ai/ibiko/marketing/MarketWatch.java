package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;

import ai.ibiko.brain.MiniJson;

/**
 * The background check of the marketplaces: for each deal still being sourced, Ibiko opens the search page on Jiji,
 * Jumia and Konga (as the owner would, images off), reads the listings, and adds the cheapest few that match the
 * product. The owner hears about it only when something cheaper turns up, or the first listings for a deal.
 */
public final class MarketWatch {
    private MarketWatch() {
    }

    /** The sites checked in the background (Slot has no search page to read). */
    public static final String[] SITES = {"Jiji", "Jumia", "Konga"};
    /** Checked too when the owner's Facebook account is signed in on Ibiko, within that account's read limits. */
    public static final String FACEBOOK = "Facebook Marketplace";
    /** How often one deal is looked up again. */
    public static final long EVERY = 6L * 60 * 60 * 1000;
    /** Deals looked up in one run, so a run stays short and light on data. */
    public static final int DEALS_PER_RUN = 5;
    /** New listings added from one site in one look. */
    public static final int PER_SITE = 3;
    /** A deal stops taking new listings from the check at this many. */
    public static final int MOST_OFFERS = 24;

    /**
     * Reads the search results on the page: every link whose card shows a naira price. While a "Just a moment" check
     * is still running it returns {"wait":true}, and the reader asks again.
     */
    public static final String LISTINGS = "(function(){var t=document.title||'';"
            + "if(/just a moment|attention required|checking your browser|verify you are human/i.test(t))return JSON.stringify({wait:true});"
            + "var seen={},out=[],as=document.querySelectorAll('a[href]');"
            + "for(var i=0;i<as.length&&out.length<40;i++){var a=as[i],h=a.href;if(!h||seen[h]||h.indexOf('http')!=0)continue;"
            + "var c=a,k=0;while(c&&k<4&&!/\\u20a6|NGN/.test(c.innerText||'')){c=c.parentElement;k++}"
            + "if(!c)continue;var x=(c.innerText||'').trim();if(x.length<6||x.length>700||!/\\u20a6|NGN/.test(x))continue;"
            + "seen[h]=1;out.push({url:h,text:x.slice(0,500)})}"
            + "return JSON.stringify({url:location.href,title:t,items:out})})()";

    /** True when the page was still behind its "Just a moment" check. */
    public static boolean waiting(String readerJson) {
        Map<String, Object> page = page(readerJson);
        return Boolean.TRUE.equals(page.get("wait"));
    }

    /** True when the page listed anything at all (an empty search is still an answer). */
    public static boolean read(String readerJson) {
        return page(readerJson).containsKey("items");
    }

    /** The listings on a search page {@link #LISTINGS} read, each with its price, title and condition. */
    public static List<Deal.Offer> listings(String readerJson, String site) {
        List<Deal.Offer> out = new ArrayList<Deal.Offer>();
        for (Object o : MiniJson.list(page(readerJson).get("items"))) {
            Map<String, Object> m = MiniJson.obj(o);
            String url = MiniJson.str(m.get("url"), "");
            String text = MiniJson.str(m.get("text"), "");
            Matcher pm = PriceSites.NAIRA.matcher(text);
            if (url.isEmpty() || !pm.find()) {
                continue;
            }
            if (FACEBOOK.equals(site)) {
                if (!url.contains("/marketplace/item/")) {
                    continue; // Marketplace's own links (categories, filters), not listings
                }
                url = url.replaceAll("[?#].*$", ""); // the same listing, whatever page it was found from
            }
            Deal.Offer f = new Deal.Offer();
            f.url = url;
            f.site = site;
            f.price = PriceSites.amount(pm.group(1));
            f.title = title(text);
            f.condition = PriceSites.condition(text);
            if (f.price > 0 && !f.title.isEmpty()) {
                out.add(f);
            }
        }
        return out;
    }

    /** The card's name: its longest line that is not a price. */
    static String title(String text) {
        String best = "";
        for (String line : text.split("\\n")) {
            String l = line.trim();
            if (l.length() > best.length() && !PriceSites.NAIRA.matcher(l).find() && l.matches(".*[A-Za-z].*")) {
                best = l;
            }
        }
        return PriceSites.clean(best);
    }

    /**
     * Whether a listing is the product: every number in the product's name is in the title ("iPhone 12" is not an
     * iPhone 11), and at most one other word is missing once the name has four or more.
     */
    public static boolean fits(String product, String title) {
        Set<String> want = Deal.words(product);
        if (want.isEmpty()) {
            return false;
        }
        Set<String> have = Deal.words(title);
        int missing = 0;
        for (String w : want) {
            if (!have.contains(w)) {
                if (w.matches(".*[0-9].*")) {
                    return false;
                }
                missing++;
            }
        }
        return missing <= (want.size() >= 4 ? 1 : 0);
    }

    /** The deals to look up now: still being sourced, not looked up within {@link #EVERY}, the longest waiting first. */
    public static List<Deal> due(List<Deal> all, long now) {
        List<Deal> out = new ArrayList<Deal>();
        for (Deal d : all) {
            if (d.stage == Deal.Stage.SOURCING && !d.product.trim().isEmpty() && now - d.watched >= EVERY) {
                out.add(d);
            }
        }
        out.sort((a, b) -> Long.compare(a.watched, b.watched));
        return out.size() > DEALS_PER_RUN ? new ArrayList<Deal>(out.subList(0, DEALS_PER_RUN)) : out;
    }

    /**
     * Adds the cheapest few matching listings from one site that the deal doesn't have and the owner didn't remove.
     * Returns the ones added.
     */
    public static List<Deal.Offer> merge(Deal d, String site, List<Deal.Offer> found, long now) {
        Set<String> have = new HashSet<String>(d.dismissed);
        for (Deal.Offer o : d.offers) {
            have.add(o.url);
        }
        List<Deal.Offer> fit = new ArrayList<Deal.Offer>();
        for (Deal.Offer o : found) {
            if (o.price > 0 && !have.contains(o.url) && fits(d.product, o.title)) {
                have.add(o.url);
                fit.add(o);
            }
        }
        fit.sort((a, b) -> Long.compare(a.price, b.price));
        List<Deal.Offer> added = new ArrayList<Deal.Offer>();
        for (Deal.Offer o : fit) {
            if (added.size() >= PER_SITE || d.offers.size() >= MOST_OFFERS) {
                break;
            }
            o.site = site;
            o.found = true;
            o.at = now;
            d.offers.add(o);
            added.add(o);
        }
        return added;
    }

    /** The price of the deal's cheapest believable listing (0 when none). */
    public static long best(Deal d) {
        int i = d.cheapest();
        return i < 0 ? 0 : d.offers.get(i).price;
    }

    /**
     * What to tell the owner after a look, given the cheapest price before it: a cheaper listing, or the first ones
     * found. Null when there is nothing worth a notification.
     */
    public static String news(Deal d, long before, int added) {
        if (added <= 0) {
            return null;
        }
        int i = d.cheapest();
        if (i < 0) {
            return null;
        }
        Deal.Offer o = d.offers.get(i);
        if (before <= 0) {
            return "Found " + added + (added == 1 ? " listing" : " listings") + " for " + d.product + ". The cheapest: "
                    + Deal.naira(o.price) + " on " + o.site + ".";
        }
        if (o.found && o.price < before) {
            return "Cheaper on " + o.site + ": " + o.title + " for " + Deal.naira(o.price) + " (was " + Deal.naira(before) + ").";
        }
        return null;
    }

    private static Map<String, Object> page(String readerJson) {
        try {
            Object o = MiniJson.parse(readerJson == null ? "" : readerJson);
            if (o instanceof String) { // the browser hands the JSON back as a quoted string
                o = MiniJson.parse((String) o);
            }
            return MiniJson.obj(o);
        } catch (RuntimeException e) {
            return new java.util.HashMap<String, Object>();
        }
    }
}
