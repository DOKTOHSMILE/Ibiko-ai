package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One thing the business sells, saved once in the catalog: its name, price, a few words about it and a photo on the
 * phone. Campaigns put the real photo in their pictures and the real price in their posts and replies, so neither is
 * ever made up. Pure Java.
 */
public final class Product {
    public String id = "", name = "", price = "", about = "", photo = "";
    /** What it costs the business (for margins), how many are left ("" when not tracked), its sizes or colours, and
     * customers' common questions with their answers, one "question? answer" a line. */
    public String cost = "", stock = "", variants = "", faqs = "";
    /** More photos of it (each a photo id kept beside the main one, "<id>-2"…): posts take turns with them. */
    public final java.util.List<String> more = new java.util.ArrayList<String>();

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id);
        m.put("name", name);
        m.put("price", price);
        m.put("about", about);
        m.put("photo", photo);
        m.put("cost", cost);
        m.put("stock", stock);
        m.put("variants", variants);
        m.put("faqs", faqs);
        m.put("more", new java.util.ArrayList<Object>(more));
        return m;
    }

    static Product of(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        Product p = new Product();
        p.id = MiniJson.str(m.get("id"), "");
        p.name = MiniJson.str(m.get("name"), "");
        p.price = MiniJson.str(m.get("price"), "");
        p.about = MiniJson.str(m.get("about"), "");
        p.photo = MiniJson.str(m.get("photo"), "");
        p.cost = MiniJson.str(m.get("cost"), "");
        p.stock = MiniJson.str(m.get("stock"), "");
        p.variants = MiniJson.str(m.get("variants"), "");
        p.faqs = MiniJson.str(m.get("faqs"), "");
        for (Object o2 : MiniJson.list(m.get("more"))) {
            String id2 = MiniJson.str(o2, "");
            if (!id2.isEmpty()) {
                p.more.add(id2);
            }
        }
        return p;
    }

    /** A copy (a campaign keeps the products as they were when it was planned). */
    public Product copy() {
        return of(json());
    }

    /** The product as one line for the brain: "Stun torch, ₦18,000: rechargeable, 2 modes". */
    public String line() {
        StringBuilder s = new StringBuilder(name.trim());
        if (!price.trim().isEmpty()) {
            s.append(", ").append(price.trim());
        }
        String a = about.replaceAll("\\s+", " ").trim();
        if (!a.isEmpty()) {
            s.append(": ").append(a.length() > 200 ? a.substring(0, 200) + "…" : a);
        }
        String v = variants.replaceAll("\\s+", " ").trim();
        if (!v.isEmpty()) {
            s.append(" (comes in: ").append(v.length() > 120 ? v.substring(0, 120) + "\u2026" : v).append(')');
        }
        if (soldOut()) {
            s.append(" [sold out: don't promote]");
        } else if (!stock.trim().isEmpty()) {
            s.append(" [").append(stock.trim()).append(" left]");
        }
        return s.toString();
    }

    /** Whether the owner said none are left (a stock of 0): such a product is never pushed in posts. */
    public boolean soldOut() {
        return stock.trim().matches("0+");
    }

    /** The profit on one sale in naira, from price and cost ("₦18,000" and "₦11,500" give 6500); -1 when unknown. */
    public long margin() {
        long p = naira(price), c = naira(cost);
        return p < 0 || c < 0 ? -1 : p - c;
    }

    static long naira(String s) {
        String d = s == null ? "" : s.replaceAll("[^0-9]", "");
        if (d.isEmpty() || d.length() > 12) {
            return -1;
        }
        return Long.parseLong(d);
    }

    /** The owner's answers to customers' questions, for reply drafts: "" when none. */
    public String answers() {
        return faqs.trim().isEmpty() ? "" : name.trim() + " FAQs:\n" + faqs.trim();
    }

    /** The photo a post shows: the main one, or with more photos one of them, the same for a post each time. */
    public String photoFor(String itemId) {
        if (more.isEmpty()) {
            return id;
        }
        int n = Math.floorMod(itemId == null ? 0 : itemId.hashCode(), more.size() + 1);
        return n == 0 ? id : more.get(n - 1);
    }
}
