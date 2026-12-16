package ai.ibiko.social.campaign;

import java.util.List;

/**
 * The business's products as one plain-text price list to paste into WhatsApp (a chat, Status or a group): the
 * business name, each product with its price, sizes or colours, sold-out ones marked, and how to order. Light on data:
 * words only, no pictures.
 */
public final class PriceList {
    private PriceList() {
    }

    /** The list, or "" when there are no products with a name. */
    public static String of(String business, List<Product> products, String whatsapp) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Product p : products) {
            String name = p.name.trim();
            if (name.isEmpty()) {
                continue;
            }
            n++;
            b.append(n).append(". ").append(name);
            String price = price(p.price);
            if (!price.isEmpty()) {
                b.append(" – ").append(price);
            }
            if (p.soldOut()) {
                b.append(" (sold out)");
            }
            b.append('\n');
            String v = p.variants.trim().replaceAll("\\s+", " ");
            if (!v.isEmpty()) {
                b.append("   ").append(v).append('\n');
            }
        }
        if (n == 0) {
            return "";
        }
        String head = business == null || business.trim().isEmpty() ? "Price list" : business.trim() + " – price list";
        String order = WhatsApp.link(whatsapp, null);
        return "*" + head + "*\n\n" + b + "\n" + (order != null ? "To order, chat with us: " + order : "To order, reply to this message.");
    }

    /** "18000" or "₦18,000" → "₦18,000"; words ("Call for price") are kept as typed; "" when empty. */
    static String price(String typed) {
        String t = typed == null ? "" : typed.trim();
        if (t.isEmpty()) {
            return "";
        }
        long naira = Product.naira(t);
        return naira > 0 && t.replaceAll("[₦N,\\s0-9]", "").isEmpty()
                ? "₦" + String.format(java.util.Locale.ROOT, "%,d", naira) : t;
    }
}
