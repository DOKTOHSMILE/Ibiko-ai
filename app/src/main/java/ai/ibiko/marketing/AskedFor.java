package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The customers who asked for something like one of the owner's products: from what they wanted (product, interest)
 * and what they wrote. For telling them it's available, one WhatsApp message each, sent by the owner.
 */
public final class AskedFor {
    private AskedFor() {
    }

    /**
     * Customers whose wants share the product's words (2 of them, or all when the name has one), the closest and then
     * the most recent first. Left out: anyone marked not a fit and anyone without a phone.
     */
    public static List<Customer> who(List<Customer> all, String product, int most) {
        final Set<String> want = Deal.words(product);
        final Map<String, Integer> score = new HashMap<String, Integer>();
        List<Customer> out = new ArrayList<Customer>();
        if (want.isEmpty()) {
            return out;
        }
        for (Customer c : all) {
            if (c.notFit || c.phone.trim().isEmpty()) {
                continue;
            }
            StringBuilder said = new StringBuilder(c.product).append(' ').append(c.interest);
            for (String line : c.chat) {
                if (line.startsWith("them: ")) {
                    said.append(' ').append(line, 6, line.length());
                }
            }
            Set<String> has = Deal.words(said.toString());
            has.retainAll(want);
            if (has.size() >= Math.min(2, want.size())) {
                score.put(c.id, has.size());
                out.add(c);
            }
        }
        out.sort((a, b) -> !score.get(a.id).equals(score.get(b.id)) ? score.get(b.id) - score.get(a.id)
                : Long.compare(b.lastAt, a.lastAt));
        return out.size() > most ? new ArrayList<Customer>(out.subList(0, most)) : out;
    }

    /** "Hi Ada, good news: the Stun torch you asked about is available now for ₦18,000. Would you like one?" */
    public static String message(Customer c, String product, String price) {
        String first = c.name == null ? "" : c.name.trim().split("\\s+")[0];
        String p = price == null ? "" : price.trim();
        long naira = PriceSites.amount(p);
        String shown = p.isEmpty() ? "" : naira > 0 && p.replaceAll("[₦N,\\s0-9]", "").isEmpty() ? Deal.naira(naira) : p;
        return (first.isEmpty() ? "Hi" : "Hi " + first) + ", good news: the " + product.trim() + " you asked about is available now"
                + (shown.isEmpty() ? "" : " for " + shown) + ". Would you like one?";
    }

    /** Whether the owner already sent this customer a message naming the product. */
    public static boolean told(Customer c, String product) {
        String name = product == null ? "" : product.trim().toLowerCase(Locale.ROOT);
        if (name.isEmpty()) {
            return false;
        }
        for (String line : c.chat) {
            if (line.startsWith("us: ") && line.toLowerCase(Locale.ROOT).contains(name)) {
                return true;
            }
        }
        return false;
    }
}
