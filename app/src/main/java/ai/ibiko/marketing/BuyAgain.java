package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;

/**
 * Past buyers worth a friendly check-in: they paid, and neither side has written for {@link #QUIET_DAYS} days or more.
 * The message asks how the product is working and leaves the door open, without a discount or pressure. Pure Java.
 */
public final class BuyAgain {
    public static final int QUIET_DAYS = 30;
    /** At most this many cards at once, the longest quiet first. */
    public static final int MOST = 3;
    private static final long DAY = 86_400_000L;

    private BuyAgain() {
    }

    /** The buyers to check in with, the longest quiet first. Skips not-fit customers and those with no phone. */
    public static List<Customer> who(List<Customer> all, long now) {
        List<Customer> out = new ArrayList<Customer>();
        for (Customer c : all) {
            if (c.notFit || c.phone.trim().isEmpty() || c.paidAt <= 0 || c.stage.ordinal() < Customer.Stage.PAID.ordinal()) {
                continue;
            }
            if (now - Math.max(c.lastAt, c.paidAt) >= QUIET_DAYS * DAY) {
                out.add(c);
            }
        }
        out.sort((a, b) -> Long.compare(Math.max(a.lastAt, a.paidAt), Math.max(b.lastAt, b.paidAt)));
        return out.size() > MOST ? new ArrayList<Customer>(out.subList(0, MOST)) : out;
    }

    /** Whole days since they last wrote or bought. */
    public static long days(Customer c, long now) {
        return (now - Math.max(c.lastAt, c.paidAt)) / DAY;
    }

    /** "Hi Ada, it's been a while since you got the Stun torch from us. How is it working for you? …" */
    public static String message(Customer c, String business) {
        String name = c.name.trim().split("\\s+")[0];
        String what = c.product.trim().isEmpty() ? "your order" : "the " + c.product.trim();
        String from = business == null || business.trim().isEmpty() ? "us" : business.trim();
        return (name.isEmpty() ? "Hi" : "Hi " + name) + ", it's been a while since you got " + what + " from " + from
                + ". How is it working for you? If you need anything else, just reply here.";
    }
}
