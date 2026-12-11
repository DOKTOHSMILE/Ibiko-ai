package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The hashtags people use for a business's niche now: before a campaign is planned, the niche is searched with one of
 * its accounts and the tags on the posts found are counted; the most used (by more than one post) go into the brief, so
 * the posts use tags people actually follow, never ones the model made up. Pure Java: the search is passed in.
 */
public final class Hashtags {
    private Hashtags() {
    }

    /** Searches a niche with an account: the page's text, or null. */
    public interface Search {
        String search(String query);
    }

    static final int MOST = 10;
    private static final Pattern TAG = Pattern.compile("(?<![\\w#])#([\\p{L}][\\p{L}\\p{N}_]{2,40})");
    /** Tags on every network's pages that say nothing about a niche. */
    static final java.util.Set<String> NOISE = new java.util.HashSet<String>(java.util.Arrays.asList("ad", "ads", "sponsored",
            "fyp", "foryou", "foryoupage", "viral", "trending", "explore", "follow", "like", "likeforlike", "followme"));

    /** The tags in a page, most used first; only tags seen at least twice, at most {@link #MOST}. */
    static List<String> counted(String page) {
        Map<String, int[]> n = new LinkedHashMap<String, int[]>();
        Map<String, String> shown = new LinkedHashMap<String, String>();
        if (page != null) {
            Matcher m = TAG.matcher(page);
            while (m.find()) {
                String k = m.group(1).toLowerCase(Locale.ROOT);
                if (NOISE.contains(k)) {
                    continue;
                }
                n.computeIfAbsent(k, x -> new int[1])[0]++;
                shown.putIfAbsent(k, m.group(1));
            }
        }
        List<String> keys = new ArrayList<String>();
        for (Map.Entry<String, int[]> e : n.entrySet()) {
            if (e.getValue()[0] >= 2) {
                keys.add(e.getKey());
            }
        }
        keys.sort((a, b) -> n.get(b)[0] - n.get(a)[0]);
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < keys.size() && out.size() < MOST; i++) {
            out.add("#" + shown.get(keys.get(i)));
        }
        return out;
    }

    /** What to search for the niche: the offer, else the business, in a few words. */
    static String query(Campaign.Brief b) {
        String q = (b.offer.isEmpty() ? b.business : b.offer).replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim();
        String[] w = q.split(" ");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < w.length && i < 5; i++) {
            s.append(i == 0 ? "" : " ").append(w[i]);
        }
        return s.toString();
    }

    /**
     * The niche's hashtags as one line for the brief ("#LagosCakes #CakesInLagos …"). Tags the owner already wrote on
     * the brief come first and are kept even when the search finds nothing; tags the search finds are added after,
     * with no duplicates, at most {@link #MOST}.
     */
    public static String find(Campaign.Brief b, Search search) {
        String owned = b == null ? "" : b.hashtags;
        String discovered = "";
        String q = b == null ? "" : query(b);
        if (!q.isEmpty() && search != null) {
            try {
                discovered = String.join(" ", counted(search.search(q)));
            } catch (RuntimeException e) {
                discovered = "";
            }
        }
        return joinTags(owned, discovered);
    }

    /** Owner tags first, then discovered ones. A tag is kept once, noise tags are dropped, and the line stops at {@link #MOST}. */
    static String joinTags(String first, String second) {
        java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<String, String>();
        collect(out, first);
        collect(out, second);
        StringBuilder s = new StringBuilder();
        int n = 0;
        for (String shown : out.values()) {
            if (n >= MOST) {
                break;
            }
            if (s.length() > 0) {
                s.append(' ');
            }
            s.append(shown);
            n++;
        }
        return s.toString();
    }

    /** Only the words written with a # ("launch it with #LagosEats and #Jollof"), as a tag line; "" when none. */
    static String written(String said) {
        java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<String, String>();
        if (said != null) {
            Matcher tagged = TAG.matcher(said);
            while (tagged.find()) {
                keep(out, tagged.group(1));
            }
        }
        return joinTags(String.join(" ", out.values()), "");
    }

    private static void collect(java.util.Map<String, String> out, String line) {
        if (line == null || line.isEmpty()) {
            return;
        }
        Matcher tagged = TAG.matcher(line);
        while (tagged.find()) {
            keep(out, tagged.group(1));
        }
        String bare = TAG.matcher(line).replaceAll(" ");
        for (String w : bare.split("[,;\\s]+")) {
            String t = w.replaceAll("^#+", "").trim();
            if (t.matches("[\\p{L}][\\p{L}\\p{N}_]{2,40}")) {
                keep(out, t);
            }
        }
    }

    private static void keep(java.util.Map<String, String> out, String raw) {
        String k = raw.toLowerCase(Locale.ROOT);
        if (!NOISE.contains(k)) {
            out.putIfAbsent(k, "#" + raw);
        }
    }
}
