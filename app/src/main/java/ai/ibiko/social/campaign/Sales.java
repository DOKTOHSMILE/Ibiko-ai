package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Sales the owner tapped Sold for: the amount, the product and the post that brought it (when they know it). Nigerian
 * sales close in a WhatsApp chat and a transfer, out of any app's sight, so one tap is how Ibiko learns what sells.
 * After {@link #ENOUGH} sales, {@link #repeat} says what to do again, and the next plan leans on it. Kept on the phone
 * in one file. Pure Java.
 */
public final class Sales {
    /** Sales before "what to repeat" is said: fewer is guessing. */
    public static final int ENOUGH = 10;

    public static final class Sale {
        public long at;
        public long amount;
        /** The product's id in the catalog, its campaign's id and the post's id ("" when not known). */
        public String product = "", campaign = "", item = "";

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("at", (double) at);
            m.put("amount", (double) amount);
            m.put("product", product);
            m.put("campaign", campaign);
            m.put("item", item);
            return m;
        }

        static Sale of(Object o) {
            Map<String, Object> m = MiniJson.obj(o);
            Sale s = new Sale();
            s.at = (long) MiniJson.num(m.get("at"), 0);
            s.amount = (long) MiniJson.num(m.get("amount"), 0);
            s.product = MiniJson.str(m.get("product"), "");
            s.campaign = MiniJson.str(m.get("campaign"), "");
            s.item = MiniJson.str(m.get("item"), "");
            return s;
        }
    }

    private final File file;

    public Sales(File file) {
        this.file = file;
    }

    public synchronized List<Sale> all() {
        List<Sale> out = new ArrayList<Sale>();
        try {
            if (file.isFile()) {
                for (Object o : MiniJson.list(ai.ibiko.brain.JsonCache.parse(file))) {
                    out.add(Sale.of(o));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // an unreadable file counts as none
        }
        return out;
    }

    public synchronized void add(Sale s) throws IOException {
        List<Sale> all = all();
        all.add(s);
        List<Object> list = new ArrayList<Object>();
        for (Sale x : all) {
            list.add(x.json());
        }
        File dir = file.getParentFile();
        if (dir != null) {
            dir.mkdirs();
        }
        File tmp = new File(file.getPath() + ".tmp");
        Files.write(tmp.toPath(), MiniJson.write(list).getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(file)) {
            Files.write(file.toPath(), MiniJson.write(list).getBytes(StandardCharsets.UTF_8));
            tmp.delete();
        }
    }

    /** Sales since {@code since}: how many. */
    public static int count(List<Sale> sales, long since) {
        int n = 0;
        for (Sale s : sales) {
            n += s.at >= since ? 1 : 0;
        }
        return n;
    }

    /** Sales since {@code since}: the money, in naira. */
    public static long total(List<Sale> sales, long since) {
        long t = 0;
        for (Sale s : sales) {
            t += s.at >= since ? s.amount : 0;
        }
        return t;
    }

    /**
     * What the sales since {@code since} left after what the products cost: {profit, sales counted, sales}. A sale
     * counts when its product has both a price and a cost; a sale of more than one (its amount a few times the price)
     * takes the cost that many times.
     */
    public static long[] profit(List<Sale> sales, List<Product> products, long since) {
        long profit = 0, counted = 0, n = 0;
        for (Sale s : sales) {
            if (s.at < since) {
                continue;
            }
            n++;
            Product p = null;
            for (Product q : products) {
                if (!s.product.isEmpty() && s.product.equals(q.id)) {
                    p = q;
                    break;
                }
            }
            long price = p == null ? -1 : Product.naira(p.price), cost = p == null ? -1 : Product.naira(p.cost);
            if (price <= 0 || cost < 0) {
                continue;
            }
            long units = Math.max(1, Math.round((double) s.amount / price));
            profit += s.amount - units * cost;
            counted++;
        }
        return new long[] {profit, counted, n};
    }

    /** The profit as a few words for Home: "profit ₦19,500", "profit ₦6,500 on 1 of 3"; "" when none could be counted. */
    public static String profitLine(long[] p) {
        if (p[1] == 0) {
            return "";
        }
        String s = (p[0] < 0 ? "loss " + naira(-p[0]) : "profit " + naira(p[0]));
        return p[1] < p[2] ? s + " on " + p[1] + " of " + p[2] : s;
    }

    public static String naira(long amount) {
        return "₦" + String.format(Locale.ROOT, "%,d", amount);
    }

    /**
     * What to repeat, from the sales tapped: the products that sold most, the posts' themes and networks that brought
     * sales, and the best weekday. "" until there are {@link #ENOUGH} sales.
     */
    public static String repeat(List<Sale> sales, List<Campaign> campaigns, List<Product> products, TimeZone zone) {
        if (sales.size() < ENOUGH) {
            return "";
        }
        Map<String, Integer> byProduct = new LinkedHashMap<String, Integer>(), byTheme = new LinkedHashMap<String, Integer>(),
                byNetwork = new LinkedHashMap<String, Integer>(), byDay = new LinkedHashMap<String, Integer>();
        long money = 0;
        Calendar cal = Calendar.getInstance(zone, Locale.ROOT);
        String[] days = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
        for (Sale s : sales) {
            money += s.amount;
            String name = productName(products, s.product);
            if (!name.isEmpty()) {
                bump(byProduct, name);
            }
            Campaign.Item it = item(campaigns, s.campaign, s.item);
            if (it != null) {
                if (!it.theme.isEmpty()) {
                    bump(byTheme, it.theme);
                }
                if (!it.network.isEmpty()) {
                    bump(byNetwork, CampaignRunner.shown(it.network));
                }
            }
            cal.setTimeInMillis(s.at);
            bump(byDay, days[cal.get(Calendar.DAY_OF_WEEK) - 1]);
        }
        StringBuilder w = new StringBuilder("From ").append(sales.size()).append(" sales the owner recorded (")
                .append(naira(money)).append("):");
        if (!byProduct.isEmpty()) {
            w.append(" best sellers ").append(top(byProduct, 3)).append(';');
        }
        if (!byTheme.isEmpty()) {
            w.append(" post themes that brought sales ").append(top(byTheme, 3)).append(';');
        }
        if (!byNetwork.isEmpty()) {
            w.append(" networks that sold ").append(top(byNetwork, 2)).append(';');
        }
        w.append(" most sales on ").append(top(byDay, 1)).append(". Repeat what sold; promote the best sellers more.");
        return w.toString();
    }

    private static void bump(Map<String, Integer> m, String k) {
        m.put(k, m.getOrDefault(k, 0) + 1);
    }

    private static String top(Map<String, Integer> m, int n) {
        List<Map.Entry<String, Integer>> e = new ArrayList<Map.Entry<String, Integer>>(m.entrySet());
        e.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < e.size() && i < n; i++) {
            s.append(i == 0 ? "" : ", ").append(e.get(i).getKey()).append(" (").append(e.get(i).getValue()).append(')');
        }
        return s.toString();
    }

    static String productName(List<Product> products, String id) {
        for (Product p : products) {
            if (p.id.equals(id)) {
                return p.name;
            }
        }
        return "";
    }

    static Campaign.Item item(List<Campaign> campaigns, String campaign, String item) {
        if (item.isEmpty()) {
            return null;
        }
        for (Campaign c : campaigns) {
            if (campaign.isEmpty() || c.id.equals(campaign)) {
                for (Campaign.Item it : c.items) {
                    if (it.id.equals(item)) {
                        return it;
                    }
                }
            }
        }
        return null;
    }

    /** Joins the earlier campaigns' lessons with what to repeat from sales (either may be empty). */
    public static String withLessons(String lessons, String repeat) {
        String l = lessons == null ? "" : lessons.trim(), r = repeat == null ? "" : repeat.trim();
        return l.isEmpty() ? r : r.isEmpty() ? l : l + "\n" + r;
    }
}
