package ai.ibiko.social.campaign;

import android.content.Context;

/**
 * A product's count follows its sales: one sale recorded for a product the owner counts takes one off. At 0 the
 * product is sold out and Ibiko stops promoting it (as when the owner types 0). Products not counted are left as they are.
 */
public final class Stock {
    private Stock() {
    }

    /** "Only a few left" from this many down. */
    public static final int FEW = 2;

    /** The count after one sale: "12" → "11", "1" → "0", "0" stays "0"; "" (not counted) or words stay as typed. */
    static String less(String stock) {
        String t = stock == null ? "" : stock.trim();
        if (!t.matches("\\d{1,9}")) {
            return stock == null ? "" : stock;
        }
        return String.valueOf(Math.max(0, Integer.parseInt(t) - 1));
    }

    /** What to tell the owner about the count after a sale ("" when nothing worth saying). */
    static String note(String name, String before, String after) {
        if (before == null || after == null || before.trim().equals(after) || !after.matches("\\d+")) {
            return "";
        }
        int n = Integer.parseInt(after);
        if (n == 0) {
            return name + " is now sold out, so Ibiko stops promoting it. Change the count in Products when you restock.";
        }
        if (n <= FEW) {
            return "Only " + n + " left of " + name + ".";
        }
        return n + " left of " + name + ".";
    }

    /** Takes one off the product's count after a sale; what to tell the owner ("" when the product isn't counted). */
    public static String sold(Context c, String productId) {
        if (productId == null || productId.isEmpty()) {
            return "";
        }
        try {
            Catalog cat = CampaignRunner.catalog(c);
            Product p = cat.get(productId);
            if (p == null) {
                return "";
            }
            String before = p.stock;
            p.stock = less(before);
            if (p.stock.equals(before)) {
                return "";
            }
            cat.put(p);
            return note(p.name, before, p.stock);
        } catch (java.io.IOException | RuntimeException e) {
            return "";
        }
    }

    /** How many are left when the owner counts it and it is down to {@link #FEW} or fewer; -1 otherwise. */
    static int low(Product p) {
        String t = p.stock == null ? "" : p.stock.trim();
        if (!t.matches("\\d{1,9}")) {
            return -1;
        }
        int n = Integer.parseInt(t);
        return n <= FEW ? n : -1;
    }

    /** The products to restock: sold out or with {@link #FEW} or fewer left, sold out first. */
    public static java.util.List<Product> toRestock(java.util.List<Product> all) {
        java.util.List<Product> out = new java.util.ArrayList<Product>();
        for (Product p : all) {
            if (!p.name.trim().isEmpty() && low(p) >= 0) {
                out.add(p);
            }
        }
        out.sort((a, b) -> Integer.compare(low(a), low(b)));
        return out;
    }

    /** The restock list as text for the supplier ("" when nothing needs restocking). */
    public static String restockList(String business, java.util.List<Product> all) {
        java.util.List<Product> need = toRestock(all);
        if (need.isEmpty()) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        b.append(business == null || business.trim().isEmpty() ? "Restock list" : "Restock list \u2013 " + business.trim()).append("\n\n");
        int i = 0;
        for (Product p : need) {
            int n = low(p);
            b.append(++i).append(". ").append(p.name.trim());
            String v = p.variants == null ? "" : p.variants.trim().replaceAll("\\s+", " ");
            if (!v.isEmpty()) {
                b.append(" (").append(v).append(")");
            }
            b.append(" \u2013 ").append(n == 0 ? "sold out" : n + " left").append("\n");
        }
        return b.append("\nPlease send your best price and when you can deliver.").toString();
    }
}
