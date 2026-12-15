package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ai.ibiko.net.WebSearch;

/**
 * Market research for one product: what similar products sell for online, what buyers complain about, and the words
 * they search with. Everything found on the web is kept as assumed (with its source), never as verified: the owner
 * confirms it before a plan relies on it, and no post states it as fact.
 */
public final class ResearchAgent {
    private ResearchAgent() {
    }

    public static final String TOPIC = "market";

    /** A web search: up to {@code most} results for the words. */
    public interface Search {
        List<WebSearch.Hit> find(String q, int most);
    }

    /** What the research found, as facts for the business memory. */
    public static final class Findings {
        public final List<MarketingMemory.Fact> facts = new ArrayList<MarketingMemory.Fact>();
        public final List<String> searched = new ArrayList<String>();

        public String text() {
            StringBuilder b = new StringBuilder();
            for (MarketingMemory.Fact f : facts) {
                b.append(b.length() == 0 ? "" : "\n").append("- ").append(f.text);
            }
            return b.length() == 0 ? "Nothing useful found on the web this time." : b.toString();
        }
    }

    /** The searches run for a product in a city. */
    static List<String> queries(String product, String city) {
        String where = city == null || city.trim().isEmpty() ? "Nigeria" : city.trim();
        List<String> q = new ArrayList<String>();
        q.add(product + " price " + where);
        q.add(product + " reviews complaints Nigeria");
        q.add("buy " + product + " online Nigeria");
        return q;
    }

    private static final Pattern NAIRA = Pattern.compile("(?:₦|ngn\\s?|n(?=[0-9]))\\s?([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{2,9})(k(?![a-z]))?",
            Pattern.CASE_INSENSITIVE);

    /** Naira amounts in a text ("₦18,500", "NGN 9000", "N25k"), between ₦100 and ₦100 million. */
    static List<Long> prices(String text) {
        List<Long> out = new ArrayList<Long>();
        Matcher m = NAIRA.matcher(text == null ? "" : text);
        while (m.find()) {
            try {
                long v = Long.parseLong(m.group(1).replace(",", ""));
                if (m.group(2) != null) {
                    v *= 1000;
                }
                if (v >= 100 && v <= 100_000_000L) {
                    out.add(v);
                }
            } catch (NumberFormatException ignored) {
                // not a price
            }
        }
        return out;
    }

    /** The complaints buyers raise, by the words that name them. */
    static final String[][] COMPLAINTS = {
            {"late delivery", "late", "delay", "never arrived", "did not arrive", "didn't arrive"},
            {"fake or not as pictured", "fake", "not original", "not as pictured", "not what i ordered", "different from"},
            {"poor quality", "poor quality", "low quality", "tore", "broke", "faded"},
            {"wrong size", "wrong size", "too small", "too big", "size chart"},
            {"no reply from the seller", "no response", "didn't reply", "did not reply", "ignored"},
            {"scams and paying first", "scam", "fraud", "pay first", "pay before"},
    };

    /** Runs the research; a search that fails or finds nothing is skipped. */
    public static Findings run(String product, String city, Search search, long now) {
        Findings out = new Findings();
        if (product == null || product.trim().isEmpty() || search == null) {
            return out;
        }
        product = product.trim();
        List<Long> seen = new ArrayList<Long>();
        Set<String> sources = new LinkedHashSet<String>();
        Set<String> complaints = new LinkedHashSet<String>();
        String complaintSource = "";
        Set<String> read = new LinkedHashSet<String>();
        for (String q : queries(product, city)) {
            out.searched.add(q);
            List<WebSearch.Hit> hits;
            try {
                hits = search.find(q, 8);
            } catch (RuntimeException e) {
                continue;
            }
            for (WebSearch.Hit h : hits == null ? Collections.<WebSearch.Hit>emptyList() : hits) {
                if (h == null || !read.add(h.url == null ? h.title : h.url)) {
                    continue; // the same page from another search counts once
                }
                String words = (h.title + " " + h.snippet);
                List<Long> p = prices(words);
                if (!p.isEmpty()) {
                    seen.addAll(p);
                    sources.add(host(h.url));
                }
                String lower = words.toLowerCase(Locale.ROOT);
                for (String[] c : COMPLAINTS) {
                    for (int i = 1; i < c.length; i++) {
                        if (lower.contains(c[i])) {
                            if (complaints.add(c[0]) && complaintSource.isEmpty()) {
                                complaintSource = host(h.url);
                            }
                            break;
                        }
                    }
                }
            }
        }
        if (seen.size() >= 2) {
            Collections.sort(seen);
            long low = seen.get(seen.size() / 4), high = seen.get(seen.size() * 3 / 4);
            out.facts.add(fact("Online, " + product + " is listed for about " + naira(low)
                    + (high > low ? " to " + naira(high) : "") + " (" + seen.size() + " prices seen).", join(sources), now));
        }
        if (!complaints.isEmpty()) {
            out.facts.add(fact("Buyers of " + product + " complain about: " + String.join(", ", complaints)
                    + ". Say in posts how you avoid these.", complaintSource, now));
        }
        return out;
    }

    private static MarketingMemory.Fact fact(String text, String source, long now) {
        MarketingMemory.Fact f = new MarketingMemory.Fact();
        f.topic = TOPIC;
        f.text = text;
        f.source = source.isEmpty() ? "web search" : source;
        f.verified = false;
        f.at = now;
        return f;
    }

    private static String join(Set<String> s) {
        List<String> l = new ArrayList<String>(s);
        return String.join(", ", l.subList(0, Math.min(3, l.size())));
    }

    static String host(String url) {
        String u = url == null ? "" : url.replaceFirst("^[a-zA-Z]+://", "");
        int slash = u.indexOf('/');
        u = slash < 0 ? u : u.substring(0, slash);
        return u.startsWith("www.") ? u.substring(4) : u;
    }

    private static String naira(long v) {
        return "₦" + String.format(Locale.ROOT, "%,d", v);
    }
}
