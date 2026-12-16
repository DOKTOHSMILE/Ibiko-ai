package ai.ibiko.marketing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import ai.ibiko.brain.MiniJson;

/**
 * What the marketplaces sell one of the owner's products for: the lowest, typical (middle) and highest price of the
 * matching listings on Jiji, Jumia, Konga and Facebook Marketplace, with odd prices left out. Kept per product on the phone only.
 */
public final class MarketPrice {
    /** How often a product's market price is looked up again in the background. */
    public static final long EVERY = 3L * 24 * 60 * 60 * 1000;
    /** Products looked up in one background run. */
    public static final int PER_RUN = 3;

    public long low, typical, high, at;
    public int count;
    public String sites = "";

    /**
     * The market price from the listings found, or null with fewer than 2 that match. Listings far from the middle
     * price (under 60% or over 250% of it: often another model, a part or bait) are left out.
     */
    public static MarketPrice of(String product, List<Deal.Offer> found, long now) {
        List<Deal.Offer> fit = new ArrayList<Deal.Offer>();
        for (Deal.Offer o : found) {
            if (o.price > 0 && MarketWatch.fits(product, o.title)) {
                fit.add(o);
            }
        }
        if (fit.size() < 2) {
            return null;
        }
        long mid = median(fit);
        List<Deal.Offer> kept = new ArrayList<Deal.Offer>();
        for (Deal.Offer o : fit) {
            if (o.price >= mid * 0.6 && o.price <= mid * 2.5) {
                kept.add(o);
            }
        }
        if (kept.size() < 2) {
            return null;
        }
        MarketPrice m = new MarketPrice();
        m.typical = median(kept);
        m.low = Long.MAX_VALUE;
        TreeSet<String> sites = new TreeSet<String>();
        for (Deal.Offer o : kept) {
            m.low = Math.min(m.low, o.price);
            m.high = Math.max(m.high, o.price);
            sites.add(o.site);
        }
        m.count = kept.size();
        m.sites = String.join(", ", sites);
        m.at = now;
        return m;
    }

    private static long median(List<Deal.Offer> os) {
        List<Long> ps = new ArrayList<Long>();
        for (Deal.Offer o : os) {
            ps.add(o.price);
        }
        java.util.Collections.sort(ps);
        int n = ps.size();
        return n % 2 == 1 ? ps.get(n / 2) : (ps.get(n / 2 - 1) + ps.get(n / 2)) / 2;
    }

    /** "₦310,000 to ₦395,000, mostly ₦350,000 (8 listings on Jiji, Konga)". */
    public String line() {
        return Deal.naira(low) + " to " + Deal.naira(high) + ", mostly " + Deal.naira(typical) + " (" + count
                + (count == 1 ? " listing" : " listings") + " on " + sites + ")";
    }

    /** How the owner's price compares, in plain words ("" when they have no price). */
    public String compare(String ownPrice) {
        long own = PriceSites.amount(ownPrice);
        if (own <= 0 || typical <= 0) {
            return "";
        }
        long pct = Math.round((own - typical) * 100.0 / typical);
        if (Math.abs(pct) <= 10) {
            return "Your price is about the market price.";
        }
        return "Your price is " + Math.abs(pct) + "% " + (pct > 0 ? "above" : "below") + " the usual market price.";
    }

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("low", low);
        m.put("typical", typical);
        m.put("high", high);
        m.put("count", count);
        m.put("sites", sites);
        m.put("at", at);
        return m;
    }

    static MarketPrice from(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        MarketPrice p = new MarketPrice();
        p.low = (long) MiniJson.num(m.get("low"), 0);
        p.typical = (long) MiniJson.num(m.get("typical"), 0);
        p.high = (long) MiniJson.num(m.get("high"), 0);
        p.count = (int) MiniJson.num(m.get("count"), 0);
        p.sites = MiniJson.str(m.get("sites"), "");
        p.at = (long) MiniJson.num(m.get("at"), 0);
        return p;
    }

    /** The market prices by product id, in one JSON file. A look that found too little is kept as checked, no price. */
    public static final class Store {
        private final File file;

        public Store(File file) {
            this.file = file;
        }

        public static Store of(android.content.Context c) {
            return new Store(Workspace.file(c, "agent/market-prices.json"));
        }

        private Map<String, Object> all() {
            if (!file.isFile()) {
                return new LinkedHashMap<String, Object>();
            }
            try {
                return new LinkedHashMap<String, Object>(MiniJson.obj(MiniJson.parse(
                        new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8))));
            } catch (IOException | RuntimeException e) {
                return new LinkedHashMap<String, Object>();
            }
        }

        /** The last price found for a product (null when none was found or it was never looked up). */
        public synchronized MarketPrice get(String productId) {
            Object o = all().get(productId);
            MarketPrice p = o == null ? null : from(o);
            return p == null || p.typical <= 0 ? null : p;
        }

        /** When the product was last looked up (0 never). */
        public synchronized long checked(String productId) {
            Object o = all().get(productId);
            return o == null ? 0 : (long) MiniJson.num(MiniJson.obj(o).get("checkedAt"), 0);
        }

        /** Saves a look: its price, or only that it was checked when too little matched (the old price stays). */
        public synchronized void put(String productId, MarketPrice price, long now) throws IOException {
            Map<String, Object> all = all();
            Map<String, Object> m = price != null ? price.json()
                    : new LinkedHashMap<String, Object>(MiniJson.obj(all.get(productId)));
            m.put("checkedAt", now);
            all.put(productId, m);
            File dir = file.getParentFile();
            if (dir != null) {
                dir.mkdirs();
            }
            File tmp = new File(file.getPath() + ".tmp");
            Files.write(tmp.toPath(), MiniJson.write(all).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
