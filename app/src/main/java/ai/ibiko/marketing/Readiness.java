package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;

/**
 * How ready a customer is to buy, from 0 to 100, read from their own words in the chat (Nigerian English and
 * Pidgin): asking the price, delivery, how to pay, naming a size or saying they'll take it raise it; "too
 * expensive", "later" or silence lower it. Also names the likely objection of a stalled customer and drafts a
 * follow-up for the owner to approve. Pure Java.
 */
public final class Readiness {
    private Readiness() {
    }

    /** From this score a customer counts as ready to buy. */
    public static final int READY = 60;
    /** A customer engaged but quiet this long is stalled. */
    public static final long STALL_MS = 2L * 24 * 3600_000L;

    static final String[] PRICE = {"how much", "price", "hw much", "how much be", "wetin be the price", "cost"};
    static final String[] DELIVERY = {"deliver", "delivery", "location", "where are you", "where una dey", "send to", "dispatch", "waybill"};
    static final String[] PAY = {"account number", "acct", "account details", "send account", "how do i pay", "how i go pay",
            "pay on delivery", "transfer", " pos "};
    static final String[] CHOICE = {"size", "colour", "color", "black one", "white one", "pieces", "pcs", "two of", "2 of", "quantity"};
    static final String[] TAKE = {"i want it", "i want to buy", "i'll take", "i will take", "i go take", "i don pay", "i have paid",
            "i've paid", "book it", "reserve", "abeg send", "add me one"};
    static final String[] OBJECT_PRICE = {"too expensive", "too cost", "e too cost", "too much", "reduce", "last price", "discount", "cheaper"};
    static final String[] LATER = {"later", "next week", "next month", "when i get paid", "when salary", "i go call you", "let me think"};

    private static boolean any(String words, String[] signs) {
        for (String s : signs) {
            if (words.contains(s)) {
                return true;
            }
        }
        return false;
    }

    /** The score from the customer's words (0 to 100). */
    public static int score(Customer c) {
        String w = c.theirWords();
        if (w.trim().isEmpty()) {
            return c.stage.ordinal() >= Customer.Stage.PAID.ordinal() ? 100 : 0;
        }
        int s = 10;
        s += any(w, PRICE) ? 15 : 0;
        s += any(w, DELIVERY) ? 15 : 0;
        s += any(w, CHOICE) ? 15 : 0;
        s += any(w, PAY) ? 25 : 0;
        s += any(w, TAKE) ? 30 : 0;
        s -= any(w, OBJECT_PRICE) ? 15 : 0;
        s -= any(w, LATER) ? 20 : 0;
        if (c.stage.ordinal() >= Customer.Stage.PAID.ordinal()) {
            s = 100;
        }
        return Math.max(0, Math.min(100, s));
    }

    /** A customer engaged but not paid, quiet for {@link #STALL_MS}, with the likely objection and a follow-up. */
    public static final class Stalled {
        public Customer customer;
        public String objection = "", followUp = "";
        public long quietMs;
    }

    /** The stalled customers, the longest quiet first. */
    public static List<Stalled> stalled(List<Customer> all, long now, String productLine) {
        List<Stalled> out = new ArrayList<Stalled>();
        for (Customer c : all) {
            int st = c.stage.ordinal();
            if (c.notFit || st < Customer.Stage.INTEREST.ordinal() || st >= Customer.Stage.PAID.ordinal() || now - c.lastAt < STALL_MS) {
                continue;
            }
            Stalled s = new Stalled();
            s.customer = c;
            s.quietMs = now - c.lastAt;
            String w = c.theirWords();
            String name = c.name.trim().isEmpty() ? "" : " " + c.name.trim().split("\\s+")[0];
            String what = c.product.trim().isEmpty() ? (productLine == null ? "it" : productLine) : c.product.trim();
            if (any(w, OBJECT_PRICE)) {
                s.objection = "The price";
                s.followUp = "Hello" + name + ", about the " + what + ": it is still available. If the full price is hard right now,"
                        + " tell me what works for you and I will see what I can do.";
            } else if (any(w, LATER)) {
                s.objection = "Timing: they said later";
                s.followUp = "Hello" + name + ", just checking in about the " + what + ". Is now a better time? I can keep one for you.";
            } else if (any(w, DELIVERY)) {
                s.objection = "Delivery: they asked how it gets to them";
                s.followUp = "Hello" + name + ", we can deliver the " + what + " to you. Send your area and I will tell you the delivery"
                        + " cost and how long it takes.";
            } else if (any(w, PRICE)) {
                s.objection = "Asked the price, then went quiet";
                s.followUp = "Hello" + name + ", you asked about the " + what + ". It is still available. Would you like me to keep one"
                        + " for you?";
            } else {
                s.objection = "No reply yet";
                s.followUp = "Hello" + name + ", did you see my last message about the " + what + "? Happy to answer any question.";
            }
            out.add(s);
        }
        out.sort((a, b) -> Long.compare(b.quietMs, a.quietMs));
        return out;
    }

    /** How many customers are at each stage (the funnel in Results), in stage order. */
    public static int[] funnel(List<Customer> all) {
        int[] n = new int[Customer.Stage.values().length];
        for (Customer c : all) {
            for (int i = 0; i <= c.stage.ordinal(); i++) {
                n[i]++; // reaching a stage means passing every one before it
            }
        }
        return n;
    }
}
