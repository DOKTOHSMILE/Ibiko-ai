package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import ai.ibiko.net.WebSearch;
import ai.ibiko.social.campaign.Product;

/**
 * Finds customers four ways: demand finding (people online asking for the product in the city), competitor radar
 * (who else sells it and at what price), customer insight (what the owner's own customers have in common) and
 * opportunity alerts (who to message today). It only reads: the owner decides whom to contact. Pure Java.
 */
public final class Prospector {
    private Prospector() {
    }

    /** One thing found, with where it came from (a web page, or the owner's own customers). */
    public static final class Find {
        public final String title, detail, url;

        Find(String title, String detail, String url) {
            this.title = title;
            this.detail = detail;
            this.url = url == null ? "" : url;
        }
    }

    static final String[] ASKING = {"where can i buy", "where to buy", "who sells", "who dey sell", "looking for", "i need",
            "anybody selling", "anyone selling", "recommend", "wtb", "want to buy", "where una dey sell", "pls who", "please who"};

    static List<String> demandQueries(String product, String city) {
        String in = city == null || city.trim().isEmpty() ? "" : " " + city.trim();
        List<String> q = new ArrayList<String>();
        q.add("\"where can I buy\" " + product + in);
        q.add("who sells " + product + in + " nairaland");
        q.add("looking for " + product + in);
        return q;
    }

    private static List<WebSearch.Hit> find(ResearchAgent.Search search, String q) {
        try {
            List<WebSearch.Hit> h = search.find(q, 8);
            return h == null ? Collections.<WebSearch.Hit>emptyList() : h;
        } catch (RuntimeException e) {
            return Collections.emptyList();
        }
    }

    /** Pages where people ask for the product: only those whose words show someone wants to buy. */
    public static List<Find> demand(String product, String city, ResearchAgent.Search search) {
        List<Find> out = new ArrayList<Find>();
        if (product == null || product.trim().isEmpty() || search == null) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<String>();
        for (String q : demandQueries(product.trim(), city)) {
            for (WebSearch.Hit h : find(search, q)) {
                String words = (" " + h.title + " " + h.snippet + " ").toLowerCase(Locale.ROOT);
                if (!seen.add(h.url == null ? h.title : h.url) || !asks(words)) {
                    continue;
                }
                out.add(new Find(h.title.trim(), h.snippet.trim(), h.url));
            }
        }
        return out;
    }

    static boolean asks(String words) {
        for (String a : ASKING) {
            if (words.contains(a)) {
                return true;
            }
        }
        return false;
    }

    /** Other sellers of the product, by site, with the prices they show and how they compare with the owner's. */
    public static List<Find> competitors(String product, String city, long ownPrice, ResearchAgent.Search search) {
        List<Find> out = new ArrayList<Find>();
        if (product == null || product.trim().isEmpty() || search == null) {
            return out;
        }
        String in = city == null || city.trim().isEmpty() ? "" : " " + city.trim();
        Map<String, List<Long>> bySite = new LinkedHashMap<String, List<Long>>();
        Map<String, String> link = new LinkedHashMap<String, String>();
        for (String q : new String[] {"buy " + product.trim() + in + " price", product.trim() + in + " instagram vendor"}) {
            for (WebSearch.Hit h : find(search, q)) {
                String site = ResearchAgent.host(h.url == null ? "" : h.url);
                if (site.isEmpty()) {
                    continue;
                }
                List<Long> p = bySite.get(site);
                if (p == null) {
                    p = new ArrayList<Long>();
                    bySite.put(site, p);
                    link.put(site, h.url);
                }
                for (long v : ResearchAgent.prices(h.title + " " + h.snippet)) {
                    if (!p.contains(v)) {
                        p.add(v);
                    }
                }
            }
        }
        for (Map.Entry<String, List<Long>> e : bySite.entrySet()) {
            List<Long> p = e.getValue();
            if (p.isEmpty()) {
                out.add(new Find(e.getKey(), "Sells it; no price shown.", link.get(e.getKey())));
                continue;
            }
            Collections.sort(p);
            long low = p.get(0), high = p.get(p.size() - 1);
            String range = low == high ? naira(low) : naira(low) + " to " + naira(high);
            String vs = "";
            if (ownPrice > 0) {
                vs = low > ownPrice ? " · dearer than your " + naira(ownPrice)
                        : high < ownPrice ? " · cheaper than your " + naira(ownPrice) : " · about your price";
            }
            out.add(new Find(e.getKey(), "Shows " + range + vs + ".", link.get(e.getKey())));
        }
        return out;
    }

    /** What the owner's customers have in common: areas, wanted products, what holds them back, and how many buy. */
    public static List<Find> insight(List<Customer> all) {
        List<Find> out = new ArrayList<Find>();
        if (all == null || all.isEmpty()) {
            return out;
        }
        int paid = 0;
        long money = 0;
        Map<String, Integer> areas = new LinkedHashMap<String, Integer>(), wants = new LinkedHashMap<String, Integer>();
        int price = 0, later = 0, delivery = 0;
        for (Customer c : all) {
            if (c.stage.ordinal() >= Customer.Stage.PAID.ordinal()) {
                paid++;
                money += c.paid;
            }
            count(areas, c.area);
            count(wants, c.product);
            String w = c.theirWords();
            price += has(w, Readiness.OBJECT_PRICE) ? 1 : 0;
            later += has(w, Readiness.LATER) ? 1 : 0;
            delivery += has(w, Readiness.DELIVERY) ? 1 : 0;
        }
        out.add(new Find("Who buys", paid + " of " + all.size() + " customers have paid (" + (100 * paid / all.size()) + "%)"
                + (paid > 0 ? ", " + naira(money / paid) + " each on average." : "."), ""));
        String a = top(areas);
        if (!a.isEmpty()) {
            out.add(new Find("Where they are", a, ""));
        }
        String p = top(wants);
        if (!p.isEmpty()) {
            out.add(new Find("What they ask for", p, ""));
        }
        List<String> held = new ArrayList<String>();
        if (price > 0) {
            held.add(price + " said the price is high");
        }
        if (later > 0) {
            held.add(later + " said later");
        }
        if (delivery > 0) {
            held.add(delivery + " asked about delivery");
        }
        if (!held.isEmpty()) {
            out.add(new Find("What holds them back", String.join("; ", held) + ".", ""));
        }
        return out;
    }

    /** Who to message today: ready buyers not answered, stalled ones, past buyers due again, and nearly sold-out stock. */
    public static List<Find> alerts(List<Customer> all, List<Product> products, long now) {
        List<Find> out = new ArrayList<Find>();
        List<Customer> list = all == null ? Collections.<Customer>emptyList() : all;
        for (Customer c : list) {
            String who = c.name.trim().isEmpty() ? c.phone.trim() : c.name.trim();
            boolean unpaid = c.stage.ordinal() < Customer.Stage.PAID.ordinal();
            boolean theyLast = !c.chat.isEmpty() && c.chat.get(c.chat.size() - 1).startsWith("them: ");
            if (unpaid && theyLast && Readiness.score(c) >= Readiness.READY) {
                out.add(new Find("Ready to buy: " + who, "They're waiting for your reply. Send the account details or"
                        + " confirm delivery now.", ""));
            } else if (!unpaid && c.paidAt > 0 && now - c.paidAt >= 30L * 86_400_000L && now - c.lastAt >= 14L * 86_400_000L) {
                out.add(new Find("Buy again: " + who, "Bought " + ((now - c.paidAt) / 86_400_000L) + " days ago. A thank-you"
                        + " and what's new may bring them back.", ""));
            }
        }
        int stalled = Readiness.stalled(list, now, null).size();
        if (stalled > 0) {
            out.add(new Find(stalled + (stalled == 1 ? " customer has" : " customers have") + " gone quiet",
                    "Their follow-ups are waiting in the Inbox.", ""));
        }
        for (Product p : products == null ? Collections.<Product>emptyList() : products) {
            String s = p.stock == null ? "" : p.stock.replaceAll("\\D", "");
            if (!s.isEmpty() && s.length() < 9) {
                long n = Long.parseLong(s);
                if (n > 0 && n <= 3) {
                    out.add(new Find("Only " + n + " " + p.name.trim() + " left", "Tell the customers who asked for it: few left"
                            + " sells faster.", ""));
                }
            }
        }
        return out;
    }

    private static boolean has(String w, String[] signs) {
        for (String s : signs) {
            if (w.contains(s)) {
                return true;
            }
        }
        return false;
    }

    private static void count(Map<String, Integer> m, String key) {
        String k = key == null ? "" : key.trim();
        if (!k.isEmpty()) {
            String low = k.toLowerCase(Locale.ROOT);
            for (String have : m.keySet()) {
                if (have.toLowerCase(Locale.ROOT).equals(low)) {
                    k = have;
                    break;
                }
            }
            Integer n = m.get(k);
            m.put(k, n == null ? 1 : n + 1);
        }
    }

    private static String top(Map<String, Integer> m) {
        List<Map.Entry<String, Integer>> e = new ArrayList<Map.Entry<String, Integer>>(m.entrySet());
        e.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < e.size() && i < 3; i++) {
            s.append(i == 0 ? "" : ", ").append(e.get(i).getKey()).append(" (").append(e.get(i).getValue()).append(')');
        }
        return s.toString();
    }

    static String naira(long v) {
        return "₦" + String.format(Locale.US, "%,d", v);
    }

    /** The funnel's lines for Results: each stage with how many reached it. */
    public static String funnel(List<Customer> all) {
        int[] n = Readiness.funnel(all);
        StringBuilder s = new StringBuilder();
        Customer.Stage[] st = Customer.Stage.values();
        for (int i = 0; i < st.length; i++) {
            s.append(i == 0 ? "" : "\n").append(st[i].shown).append(": ").append(n[i]);
        }
        return s.toString();
    }
}
