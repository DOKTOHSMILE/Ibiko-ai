package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.ibiko.brain.MiniJson;

/**
 * A deal the owner brokers: a customer wants a product, the owner finds it with a supplier (Jiji, Jumia, Konga …),
 * adds a margin and sells it on. The supplier's listing and price stay here, on the owner's phone: nothing the
 * customer is sent names the supplier, links to the listing or shows its price.
 */
public final class Deal {
    /** Where the deal is, in order. */
    public enum Stage {
        SOURCING("Finding it"), QUOTED("Offer sent"), AGREED("Customer agreed"), PAID_IN("Customer paid you"),
        SUPPLIER_PAID("You paid the supplier"), DELIVERED("Delivered"), CANCELLED("Called off");

        public final String shown;

        Stage(String shown) {
            this.shown = shown;
        }
    }

    /** One listing found for the product: private to the owner. */
    public static final class Offer {
        public String site = "", title = "", url = "", seller = "", condition = "", place = "";
        /** The seller's WhatsApp or phone, when the owner has it (marketplaces show it on the listing). */
        public String phone = "";
        public long price;
        /** The price on the listing, kept when the seller agrees a lower one (0 when never changed). */
        public long listed;
        /** When the seller was last asked (0 never). */
        public long asked;
        public long at;
        /** True when Ibiko found it in its background check, not the owner. */
        public boolean found;

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("site", site);
            m.put("title", title);
            m.put("url", url);
            m.put("seller", seller);
            m.put("condition", condition);
            m.put("place", place);
            m.put("phone", phone);
            m.put("price", price);
            m.put("listed", listed);
            m.put("asked", asked);
            m.put("at", at);
            m.put("found", found);
            return m;
        }

        static Offer of(Object o) {
            Map<String, Object> m = MiniJson.obj(o);
            Offer f = new Offer();
            f.site = MiniJson.str(m.get("site"), "");
            f.title = MiniJson.str(m.get("title"), "");
            f.url = MiniJson.str(m.get("url"), "");
            f.seller = MiniJson.str(m.get("seller"), "");
            f.condition = MiniJson.str(m.get("condition"), "");
            f.place = MiniJson.str(m.get("place"), "");
            f.phone = MiniJson.str(m.get("phone"), "");
            f.price = (long) MiniJson.num(m.get("price"), 0);
            f.listed = (long) MiniJson.num(m.get("listed"), 0);
            f.asked = (long) MiniJson.num(m.get("asked"), 0);
            f.at = (long) MiniJson.num(m.get("at"), 0);
            f.found = Boolean.TRUE.equals(m.get("found"));
            return f;
        }
    }

    public String id = "", product = "", customerId = "", note = "";
    public final List<Offer> offers = new ArrayList<Offer>();
    /** The offer the owner buys from (index in {@link #offers}), or -1 for the cheapest. */
    public int chosen = -1;
    /** The owner's margin: a share of the cost, plus a fixed amount in naira. */
    public double marginPercent = 10;
    public long marginFixed;
    /** The price the customer was offered, once sent (0 before). */
    public long quoted;
    public Stage stage = Stage.SOURCING;
    public long at, lastAt;
    /** Money as it moved: what the customer paid the owner, what the owner paid the supplier (0 until recorded). */
    public long paidIn, paidOut;
    /** The other customers this deal's offer was sent to (ids). */
    public final List<String> pitchedTo = new ArrayList<String>();
    /** When the deal was delivered and counted as a sale (0 before). */
    public long soldAt;
    /** When the customer's payment was recorded (0 before). */
    public long paidAt;
    /** When Ibiko last looked for it on the marketplaces in the background (0 never). */
    public long watched;
    /** Listings the owner removed, so the background check doesn't bring them back. */
    public final List<String> dismissed = new ArrayList<String>();

    /** The step after this one (null once delivered or called off). */
    public Stage next() {
        switch (stage) {
            case SOURCING: return Stage.QUOTED;
            case QUOTED: return Stage.AGREED;
            case AGREED: return Stage.PAID_IN;
            case PAID_IN: return Stage.SUPPLIER_PAID;
            case SUPPLIER_PAID: return Stage.DELIVERED;
            default: return null;
        }
    }

    /**
     * What keeps the trade safe before taking a step: the owner holds the customer's money before paying the supplier,
     * and sees the item before paying for it.
     */
    public static String[] checks(Stage to) {
        switch (to) {
            case QUOTED:
                return new String[] {"The seller confirmed it's still available", "Your price covers delivery to the customer"};
            case AGREED:
                return new String[] {"The customer agreed the price, model and condition in writing (WhatsApp)",
                        "You agreed when and where it's delivered"};
            case PAID_IN:
                return new String[] {"The money is in your account (check the bank app, not a screenshot)",
                        "It's the full amount you agreed"};
            case SUPPLIER_PAID:
                return new String[] {"You've seen the item working, in person or on a live video call",
                        "It matches the listing: model, condition, accessories",
                        "You pay the seller only now, to an account in their own name"};
            case DELIVERED:
                return new String[] {"The customer has it and is happy with it", "You kept the seller's receipt or chat"};
            default:
                return new String[0];
        }
    }

    /** Takes a step, with the money it moved (0 when none); a delivery counts once as a sale. */
    public void step(Stage to, long amount, long now) {
        if (to == Stage.PAID_IN && amount > 0) {
            paidIn = amount;
            paidAt = now;
        } else if (to == Stage.SUPPLIER_PAID && amount > 0) {
            paidOut = amount;
        }
        if (to == Stage.QUOTED && quoted <= 0) {
            quoted = price();
        }
        if (to == Stage.DELIVERED && soldAt == 0) {
            soldAt = now;
        }
        stage = to;
        lastAt = now;
    }

    /** What the step expects to move: the customer's price in, the supplier's price out (0 for other steps). */
    public long expected(Stage to) {
        if (to == Stage.PAID_IN) {
            return quoted > 0 ? quoted : price();
        }
        if (to == Stage.SUPPLIER_PAID) {
            return cost();
        }
        return 0;
    }

    /** How long a deal may sit at a stage before it needs a nudge (ms): a day while money is involved, else two. */
    static long patience(Stage s) {
        switch (s) {
            case SOURCING: case AGREED: case PAID_IN: return 86_400_000L;
            case QUOTED: case SUPPLIER_PAID: return 2 * 86_400_000L;
            default: return Long.MAX_VALUE;
        }
    }

    /** True when the deal is still open and nothing has happened on it for longer than its stage allows. */
    public boolean quiet(long now) {
        long since = lastAt > 0 ? lastAt : at;
        long wait = patience(stage);
        return wait != Long.MAX_VALUE && since > 0 && now - since > wait;
    }

    /** What the owner should do next on a quiet deal, in a few words. */
    public String nudge() {
        switch (stage) {
            case SOURCING: return "Send the customer your offer";
            case QUOTED: return "Ask the customer if they still want it";
            case AGREED: return "Remind the customer to pay";
            case PAID_IN: return "The customer has paid: check the item and pay the seller";
            case SUPPLIER_PAID: return "Get it delivered to the customer";
            default: return "";
        }
    }

    /**
     * A friendly reminder to the customer for a quiet offer or an unpaid agreement (null at other stages). Like the
     * pitch, it never names the supplier, the site or the cost.
     */
    public String followUp(String customerName) {
        String hi = customerName == null || customerName.trim().isEmpty() ? "Hello" : "Hello " + customerName.trim().split("\\s+")[0];
        long price = quoted > 0 ? quoted : price();
        if (stage == Stage.QUOTED) {
            return hi + ", just checking in on the " + product + " at " + naira(price) + ". It's still available. Shall I"
                    + " hold it for you?";
        }
        if (stage == Stage.AGREED) {
            return hi + ", the " + product + " (" + naira(price) + ") is ready for you. Once the payment is in, I'll arrange"
                    + " delivery the same day.";
        }
        return null;
    }

    /** The deals that need a nudge, the longest waiting first. */
    public static List<Deal> quiet(List<Deal> all, long now) {
        List<Deal> out = new ArrayList<Deal>();
        for (Deal d : all) {
            if (d.quiet(now)) {
                out.add(d);
            }
        }
        java.util.Collections.sort(out, (a, b) -> Long.compare(a.lastAt > 0 ? a.lastAt : a.at, b.lastAt > 0 ? b.lastAt : b.at));
        return out;
    }

    /** Deals over a period, for Results. */
    public static final class Summary {
        /** Deals delivered in the period, their profit, deals still open, and customers' money held before paying a seller. */
        public int delivered, open;
        public long profit, held;
    }

    /** Totals the deals delivered since {@code since}, and what is open now. */
    public static Summary summary(List<Deal> all, long since) {
        Summary s = new Summary();
        for (Deal d : all) {
            if (d.stage == Stage.DELIVERED) {
                if (d.soldAt >= since) {
                    s.delivered++;
                    s.profit += d.realProfit();
                }
            } else if (d.stage != Stage.CANCELLED) {
                s.open++;
                if (d.stage == Stage.PAID_IN) {
                    s.held += d.paidIn > 0 ? d.paidIn : d.expected(Stage.PAID_IN);
                }
            }
        }
        return s;
    }

    /** True once the customer has paid, so a receipt can be sent. */
    public boolean receiptReady() {
        return paidIn > 0 && stage != Stage.CANCELLED;
    }

    /** The receipt's number: short, stable for the deal, and saying nothing about the supplier. */
    public String receiptNo() {
        String tail = id.replaceAll("[^A-Za-z0-9]", "");
        tail = tail.length() > 6 ? tail.substring(tail.length() - 6) : tail;
        return "IB-" + tail.toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * The customer's receipt for what they paid the owner (null before a payment). It shows only the owner's business,
     * the item and the customer's own price: never the supplier, the site, the listing or the cost.
     */
    public String receipt(String customerName, String business, java.util.TimeZone zone) {
        if (!receiptReady()) {
            return null;
        }
        java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.UK);
        day.setTimeZone(zone);
        Offer s = source();
        String cond = s == null ? "" : plainCondition(s.condition);
        String biz = business == null || business.trim().isEmpty() ? "" : business.trim();
        StringBuilder b = new StringBuilder();
        b.append("RECEIPT").append(biz.isEmpty() ? "" : " from " + biz).append('\n');
        b.append("No. ").append(receiptNo()).append('\n');
        b.append("Date paid: ").append(day.format(new java.util.Date(paidAt > 0 ? paidAt : lastAt))).append('\n');
        if (customerName != null && !customerName.trim().isEmpty()) {
            b.append("Customer: ").append(customerName.trim()).append('\n');
        }
        b.append("Item: ").append(product.trim()).append(cond.isEmpty() ? "" : " (" + cond + ")").append('\n');
        b.append("Amount paid: ").append(naira(paidIn)).append('\n');
        b.append("Status: ").append(stage == Stage.DELIVERED
                ? "Delivered " + day.format(new java.util.Date(soldAt)) : "Paid, delivery being arranged").append('\n');
        b.append("Thank you for your business.");
        return b.toString();
    }

    /** The profit from the money recorded, else as priced. */
    public long realProfit() {
        long in = paidIn > 0 ? paidIn : quoted > 0 ? quoted : price();
        long out = paidOut > 0 ? paidOut : cost();
        return out <= 0 ? 0 : in - out;
    }

    /** The typical price: the middle of the listings found (0 when none has a price). */
    public long typical() {
        List<Long> ps = new ArrayList<Long>();
        for (Offer o : offers) {
            if (o.price > 0) {
                ps.add(o.price);
            }
        }
        if (ps.isEmpty()) {
            return 0;
        }
        java.util.Collections.sort(ps);
        int n = ps.size();
        return n % 2 == 1 ? ps.get(n / 2) : (ps.get(n / 2 - 1) + ps.get(n / 2)) / 2;
    }

    /**
     * A price far under the others (under 60% of the typical one, once there are 3 listings): often a scam, another
     * model or a "price on request" bait, so it is flagged and never picked as the best by itself.
     */
    public boolean tooCheap(Offer o) {
        long t = typical();
        int priced = 0;
        for (Offer x : offers) {
            if (x.price > 0) {
                priced++;
            }
        }
        return priced >= 3 && o.price > 0 && o.price < t * 0.6;
    }

    /** The cheapest believable listing, or -1. */
    public int cheapest() {
        int best = -1;
        for (int i = 0; i < offers.size(); i++) {
            Offer o = offers.get(i);
            if (o.price > 0 && !tooCheap(o) && (best < 0 || o.price < offers.get(best).price)) {
                best = i;
            }
        }
        return best;
    }

    /** The listing the owner buys from: the one picked, else the cheapest; null when none has a price. */
    public Offer source() {
        if (chosen >= 0 && chosen < offers.size() && offers.get(chosen).price > 0) {
            return offers.get(chosen);
        }
        int c = cheapest();
        return c < 0 ? null : offers.get(c);
    }

    /** What the owner pays the supplier (0 when nothing is found yet). */
    public long cost() {
        Offer s = source();
        return s == null ? 0 : s.price;
    }

    /** The customer's price: the cost with the margin, rounded up to a tidy amount. */
    public long price() {
        return sellPrice(cost(), marginPercent, marginFixed);
    }

    /** The owner's profit at that price. */
    public long profit() {
        long c = cost();
        return c <= 0 ? 0 : (quoted > 0 ? quoted : price()) - c;
    }

    /** Cost plus a percentage and a fixed amount, rounded up: to ₦50 under ₦10,000, to ₦100 above. */
    public static long sellPrice(long cost, double percent, long fixed) {
        if (cost <= 0) {
            return 0;
        }
        double raw = cost * (1 + Math.max(0, percent) / 100.0) + Math.max(0, fixed);
        long step = raw < 10000 ? 50 : 100;
        return (long) (Math.ceil(raw / step) * step);
    }

    /**
     * The offer to send the customer, in the owner's voice: the product, its condition, the price and how the trade
     * goes. It never names the supplier or the site, and never links the listing.
     */
    public String pitch(String customerName, String business) {
        Offer s = source();
        String name = customerName == null || customerName.trim().isEmpty() ? "" : " " + customerName.trim().split("\\s+")[0];
        String what = product.trim().isEmpty() && s != null ? s.title : product.trim();
        String cond = s == null ? "" : plainCondition(s.condition);
        StringBuilder b = new StringBuilder();
        b.append("Hello").append(name).append(", good news: I can get you ").append(what);
        if (!cond.isEmpty()) {
            b.append(" (").append(cond).append(")");
        }
        b.append(" for ").append(naira(quoted > 0 ? quoted : price())).append(".");
        b.append(" Pay when I confirm it's ready, and I'll deliver it to you or arrange pickup.");
        if (business != null && !business.trim().isEmpty()) {
            b.append(" ").append(business.trim()).append(".");
        }
        b.append(" Shall I go ahead?");
        return b.toString();
    }

    /**
     * What to ask a seller, as a buyer who pays quickly: is it still there, and their best price. When another
     * believable listing is cheaper, its price is named as the one to beat; otherwise the ask is about 5% off. It never
     * names the owner's customer or the price the customer will pay.
     */
    public String ask(Offer o) {
        long other = 0;
        for (Offer x : offers) {
            if (x != o && x.price > 0 && !tooCheap(x) && (other == 0 || x.price < other)) {
                other = x.price;
            }
        }
        String what = o.title.trim().isEmpty() ? product.trim() : o.title.trim();
        StringBuilder b = new StringBuilder("Hello, is your ").append(what).append(" still available?");
        b.append(" I'm buying for a client and can pay quickly.");
        if (other > 0 && other < o.price) {
            b.append(" I've seen it for ").append(naira(other)).append(" elsewhere. Can you do ").append(naira(other)).append("?");
        } else if (o.price > 0) {
            b.append(" Can you do ").append(naira(target(o.price))).append("? What's your best price?");
        } else {
            b.append(" What's your best price?");
        }
        return b.toString();
    }

    /** About 5% off a price, rounded down to a round figure (₦500 steps above ₦20,000, ₦100 under). */
    static long target(long price) {
        long step = price > 20000 ? 500 : 100;
        return Math.max(step, (long) (Math.floor(price * 0.95 / step) * step));
    }

    /** The seller agreed a new price: kept as the price, the listing's own one remembered; the old offer is void. */
    public void agreed(Offer o, long price) {
        if (price <= 0) {
            return;
        }
        if (o.listed <= 0) {
            o.listed = o.price;
        }
        o.price = price;
        quoted = 0; // the customer's price follows the new cost until the offer is sent again
    }

    private static final java.util.Set<String> SMALL = new java.util.HashSet<String>(java.util.Arrays.asList(
            "the", "and", "for", "with", "new", "used", "one", "pcs", "piece", "pieces", "size", "colour", "color", "any"));

    /** The words that name a product: lower case, 2+ letters or any digits, without filler. */
    static java.util.Set<String> words(String s) {
        java.util.Set<String> out = new java.util.HashSet<String>();
        for (String w : (s == null ? "" : s.toLowerCase(Locale.ROOT)).split("[^a-z0-9]+")) {
            if ((w.length() >= 3 || w.matches(".*[0-9].*")) && !SMALL.contains(w)) {
                out.add(w.endsWith("s") && w.length() > 3 ? w.substring(0, w.length() - 1) : w);
            }
        }
        return out;
    }

    /**
     * Other customers who asked for something like this deal's product, the closest first: every word of the product
     * they share counts, the most recent breaks ties. Left out: the deal's own customer, anyone marked not a fit,
     * anyone without a phone and anyone already sent this offer.
     */
    public List<Customer> prospects(List<Customer> all) {
        final java.util.Set<String> want = words(product);
        final Map<String, Integer> score = new java.util.HashMap<String, Integer>();
        List<Customer> out = new ArrayList<Customer>();
        if (want.isEmpty()) {
            return out;
        }
        for (Customer c : all) {
            if (c.id.equals(customerId) || c.notFit || c.phone.trim().isEmpty() || pitchedTo.contains(c.id)) {
                continue;
            }
            java.util.Set<String> has = words(c.product + " " + c.interest);
            has.retainAll(want);
            if (has.size() >= Math.min(2, want.size())) {
                score.put(c.id, has.size());
                out.add(c);
            }
        }
        out.sort((a, b) -> score.get(a.id).equals(score.get(b.id)) ? Long.compare(b.lastAt, a.lastAt)
                : Integer.compare(score.get(b.id), score.get(a.id)));
        return out;
    }

    /** A post or status for the find: the product, its condition and the owner's price, no supplier. */
    public String post(String business) {
        Offer s = source();
        String cond = s == null ? "" : plainCondition(s.condition);
        String what = product.trim().isEmpty() && s != null ? s.title : product.trim();
        return "Available now: " + what + (cond.isEmpty() ? "" : " (" + cond + ")") + " for " + naira(quoted > 0 ? quoted : price())
                + ". Message me to order. Pay when I confirm it's ready, delivery or pickup."
                + (business == null || business.trim().isEmpty() ? "" : " " + business.trim());
    }

    /** "Brand New", "Foreign Used" … as a buyer reads it; anything unknown is left out rather than guessed. */
    static String plainCondition(String c) {
        String s = c == null ? "" : c.toLowerCase(Locale.ROOT);
        if (s.contains("foreign")) {
            return "foreign used";
        }
        if (s.contains("nigerian") || s.contains("local")) {
            return "Nigerian used";
        }
        if (s.contains("refurb")) {
            return "refurbished";
        }
        if (s.contains("used") || s.contains("second")) {
            return "used";
        }
        if (s.contains("new")) {
            return "brand new";
        }
        return "";
    }

    public static String naira(long amount) {
        return "₦" + String.format(Locale.ROOT, "%,d", amount);
    }

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id);
        m.put("product", product);
        m.put("customerId", customerId);
        m.put("note", note);
        List<Object> os = new ArrayList<Object>();
        for (Offer o : offers) {
            os.add(o.json());
        }
        m.put("offers", os);
        m.put("chosen", chosen);
        m.put("marginPercent", marginPercent);
        m.put("marginFixed", marginFixed);
        m.put("quoted", quoted);
        m.put("stage", stage.name());
        m.put("at", at);
        m.put("lastAt", lastAt);
        m.put("paidIn", paidIn);
        m.put("paidOut", paidOut);
        m.put("soldAt", soldAt);
        m.put("paidAt", paidAt);
        m.put("pitchedTo", new ArrayList<Object>(pitchedTo));
        m.put("watched", watched);
        m.put("dismissed", new ArrayList<Object>(dismissed));
        return m;
    }

    static Deal of(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        Deal d = new Deal();
        d.id = MiniJson.str(m.get("id"), "");
        d.product = MiniJson.str(m.get("product"), "");
        d.customerId = MiniJson.str(m.get("customerId"), "");
        d.note = MiniJson.str(m.get("note"), "");
        for (Object x : MiniJson.list(m.get("offers"))) {
            d.offers.add(Offer.of(x));
        }
        d.chosen = (int) MiniJson.num(m.get("chosen"), -1);
        d.marginPercent = MiniJson.num(m.get("marginPercent"), 10);
        d.marginFixed = (long) MiniJson.num(m.get("marginFixed"), 0);
        d.quoted = (long) MiniJson.num(m.get("quoted"), 0);
        try {
            d.stage = Stage.valueOf(MiniJson.str(m.get("stage"), "SOURCING"));
        } catch (IllegalArgumentException e) {
            d.stage = Stage.SOURCING;
        }
        d.at = (long) MiniJson.num(m.get("at"), 0);
        d.lastAt = (long) MiniJson.num(m.get("lastAt"), 0);
        d.paidIn = (long) MiniJson.num(m.get("paidIn"), 0);
        d.paidOut = (long) MiniJson.num(m.get("paidOut"), 0);
        d.soldAt = (long) MiniJson.num(m.get("soldAt"), 0);
        d.paidAt = (long) MiniJson.num(m.get("paidAt"), 0);
        d.pitchedTo.addAll(MiniJson.strings(m.get("pitchedTo")));
        d.watched = (long) MiniJson.num(m.get("watched"), 0);
        d.dismissed.addAll(MiniJson.strings(m.get("dismissed")));
        return d;
    }
}
