package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.Sales;

/**
 * Turns the owner's goal and budget into a strategy: which products to push and why, which channels, how the budget
 * is split, how often to post, how buyers are converted, and what is measured. It is shown as a plan card to approve
 * or change; nothing is posted or spent from it directly.
 */
public final class StrategyPlanner {
    private StrategyPlanner() {
    }

    /** A goal read from the owner's words: "30 new customers", "sell ₦500,000". */
    public static final class Goal {
        public long target;
        /** customers, chats, leads, or naira. */
        public String kind = "customers";
        public String said = "";

        public String line() {
            if (target <= 0) {
                return said.isEmpty() ? "More customers" : said;
            }
            return "naira".equals(kind) ? "Sell " + Sales.naira(target) : target + " " + kind;
        }
    }

    private static final Pattern NUMBER = Pattern.compile("(\u20a6|ngn)?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*(million|thousand|k|m)?\\b",
            Pattern.CASE_INSENSITIVE);

    /** Reads a goal: the first number, and naira when it has ₦, "naira", "sell" with a large amount, or k/m. */
    public static Goal goal(String said) {
        Goal g = new Goal();
        g.said = said == null ? "" : said.trim();
        String s = g.said.toLowerCase(Locale.ROOT);
        Matcher m = NUMBER.matcher(s);
        while (m.find()) {
            String digits = m.group(2).replace(",", "");
            double n;
            try {
                n = Double.parseDouble(digits);
            } catch (NumberFormatException e) {
                continue;
            }
            String unit = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT);
            if (unit.startsWith("k") || unit.equals("thousand")) {
                n *= 1_000;
            } else if (unit.startsWith("m")) {
                n *= 1_000_000;
            }
            g.target = Math.round(n);
            boolean money = m.group(1) != null || !unit.isEmpty() || s.contains("naira")
                    || ((s.contains("sell") || s.contains("revenue") || s.contains("make")) && n >= 1000);
            g.kind = money ? "naira" : s.contains("chat") || s.contains("message") ? "chats" : s.contains("lead") ? "leads" : "customers";
            break;
        }
        return g;
    }

    /** A product with the reason it is pushed. */
    public static final class Pick {
        public Product product;
        public String why = "";
        int sold;
    }

    /** The strategy, ready for a plan card. */
    public static final class Strategy {
        public Goal goal;
        public List<Pick> push = new ArrayList<Pick>();
        public List<String> channels = new ArrayList<String>();
        public Map<String, Long> budget = new LinkedHashMap<String, Long>();
        public int postsPerWeek;
        public List<String> convert = new ArrayList<String>();
        public List<String> measures = new ArrayList<String>();
        public List<String> assumed = new ArrayList<String>();

        /** The plan card's text: short lines, one idea each. */
        public String card() {
            StringBuilder b = new StringBuilder();
            b.append("Goal: ").append(goal.line());
            if (!push.isEmpty()) {
                b.append("\n\nPush:");
                for (Pick p : push) {
                    b.append("\n- ").append(p.product.name).append(": ").append(p.why);
                }
            }
            b.append("\n\nWhere: ").append(join(channels)).append(", ").append(postsPerWeek).append(" posts a week");
            b.append("\n\nBudget:");
            if (budget.isEmpty()) {
                b.append(" no ad spend; posts and WhatsApp only");
            }
            for (Map.Entry<String, Long> e : budget.entrySet()) {
                b.append("\n- ").append(e.getKey()).append(": ").append(Sales.naira(e.getValue()));
            }
            b.append("\n\nTo turn chats into sales:");
            for (String c : convert) {
                b.append("\n- ").append(c);
            }
            b.append("\n\nWe measure: ").append(join(measures));
            if (!assumed.isEmpty()) {
                b.append("\n\nAssumed, please check:");
                for (String a : assumed) {
                    b.append("\n- ").append(a);
                }
            }
            return b.toString();
        }
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            b.append(i == 0 ? "" : i == l.size() - 1 ? " and " : ", ").append(l.get(i));
        }
        return b.toString();
    }

    /**
     * The strategy for this goal and monthly budget (naira; 0 for none), from the products, the sales so far, the
     * networks connected (e.g. "Facebook Page") and the region brief.
     */
    public static Strategy plan(String goalSaid, long budget, List<Product> products, List<Sales.Sale> sales,
            List<String> networks, List<MarketingMemory.Fact> region) {
        Strategy s = new Strategy();
        s.goal = goal(goalSaid);

        // products: in stock first, then the ones that sold, then the best margin
        List<Pick> picks = new ArrayList<Pick>();
        for (Product p : products == null ? Collections.<Product>emptyList() : products) {
            if (p == null || p.name == null || p.name.trim().isEmpty() || p.soldOut()) {
                continue;
            }
            Pick k = new Pick();
            k.product = p;
            for (Sales.Sale sale : sales == null ? Collections.<Sales.Sale>emptyList() : sales) {
                if (p.name.equalsIgnoreCase(sale.product) || p.id.equals(sale.product)) {
                    k.sold++;
                }
            }
            picks.add(k);
        }
        Collections.sort(picks, (a, b) -> a.sold != b.sold ? b.sold - a.sold : Long.compare(b.product.margin(), a.product.margin()));
        for (int i = 0; i < picks.size() && i < 3; i++) {
            Pick k = picks.get(i);
            k.why = k.sold > 0 ? "sold " + k.sold + (k.sold == 1 ? " time" : " times") + " already; show it again"
                    : k.product.margin() > 0 ? "best margin (" + Sales.naira(k.product.margin()) + " a sale)"
                    : i == 0 ? "your lead product; we learn from its first sales" : "a second option to test";
            s.push.add(k);
        }

        // channels: what is connected, and WhatsApp always (that is where buyers ask)
        if (networks != null) {
            for (String n : networks) {
                if (n != null && !n.trim().isEmpty() && !s.channels.contains(n.trim())) {
                    s.channels.add(n.trim());
                }
            }
        }
        if (s.channels.isEmpty()) {
            s.channels.add("Facebook Page");
        }
        if (!s.channels.contains("WhatsApp")) {
            s.channels.add("WhatsApp");
        }
        s.postsPerWeek = Math.min(14, 5 + 2 * (s.channels.size() - 1));

        // budget: most on the product most likely to sell, some to test, some to reach people who already asked
        if (budget > 0) {
            String lead = s.push.isEmpty() ? "your best post" : s.push.get(0).product.name;
            long boost = Math.round(budget * 0.6), test = Math.round(budget * 0.25);
            s.budget.put("Boost " + lead, boost);
            s.budget.put("Test a second post or product", test);
            s.budget.put("Reach people who already engaged", budget - boost - test);
        }

        s.convert.add("Every post ends with a WhatsApp link and the price");
        s.convert.add("Reply within an hour; Ibiko drafts the replies for you");
        s.convert.add("Tap Sold when someone buys, so next week learns from it");
        s.measures.add("sales you mark as Sold");
        s.measures.add("WhatsApp chats started");
        if (budget > 0) {
            s.measures.add("naira spent per sale");
        }
        if (region != null) {
            for (MarketingMemory.Fact f : region) {
                if (!f.verified && s.assumed.size() < 3) {
                    s.assumed.add(f.text);
                }
            }
        }
        return s;
    }
}
