package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ai.ibiko.social.campaign.WhatsApp;

/**
 * Referrals: each customer gets a code and a WhatsApp link to pass to friends. A friend who messages through the link
 * carries the code ("ref F1AB2"), so their card's source names who sent them. Once a friend pays, the customer who sent
 * them is owed the reward the owner set, until the owner marks it given. Pure Java.
 */
public final class Referrals {
    public static final String DEFAULT_REWARD = "₦1,000 off your next order";

    private Referrals() {
    }

    /** One customer's referrals: friends who came, friends who paid, and rewards still owed. */
    public static final class Row {
        public final Customer who;
        public int came, paid;

        Row(Customer who) {
            this.who = who;
        }

        public int owed() {
            return Math.max(0, paid - who.rewarded);
        }
    }

    /** The customer's code: "F" and 4 letters or digits from their id, so it stays the same. */
    public static String code(Customer c) {
        return "F" + Experiment.code(c.id.hashCode() & 0x7fffffffL);
    }

    /** The link the customer passes on: the business's WhatsApp with the friend's first message written. */
    public static String link(String whatsapp, Customer c) {
        return WhatsApp.link(whatsapp, "Hello, a friend sent me to you (ref " + code(c) + ")");
    }

    /** The message inviting the customer to refer friends. */
    public static String invite(Customer c, String business, String reward, String link) {
        String first = c.name.trim().isEmpty() ? "" : " " + c.name.trim().split("\\s+")[0];
        String from = business == null || business.trim().isEmpty() ? "us" : business.trim();
        String r = reward == null || reward.trim().isEmpty() ? DEFAULT_REWARD : reward.trim();
        return "Hello" + first + ", thank you for buying from " + from + "! If a friend would like one too, send them this"
                + " link. When they buy, you get " + r + ".\n" + (link == null ? "" : link);
    }

    /** Who referred this customer (the customer whose code is in their source), or null. */
    public static Customer sentBy(Customer friend, List<Customer> all) {
        String s = friend.source.trim().toUpperCase(Locale.ROOT);
        if (!s.startsWith("REF F")) {
            return null;
        }
        String code = s.substring(4).trim();
        for (Customer c : all) {
            if (c != friend && code(c).equals(code)) {
                return c;
            }
        }
        return null;
    }

    /** The customers who brought friends, the most paying friends first. */
    public static List<Row> board(List<Customer> all) {
        List<Row> rows = new ArrayList<Row>();
        for (Customer friend : all) {
            Customer by = sentBy(friend, all);
            if (by == null) {
                continue;
            }
            Row row = null;
            for (Row r : rows) {
                if (r.who == by) {
                    row = r;
                }
            }
            if (row == null) {
                row = new Row(by);
                rows.add(row);
            }
            row.came++;
            if (friend.stage.ordinal() >= Customer.Stage.PAID.ordinal()) {
                row.paid++;
            }
        }
        rows.sort((a, b) -> a.paid != b.paid ? Integer.compare(b.paid, a.paid) : Integer.compare(b.came, a.came));
        return rows;
    }

    /** The row's line, e.g. "Ada brought 3 friends, 2 bought · 1 reward owed". */
    public static String line(Row r) {
        String who = r.who.name.trim().isEmpty() ? (r.who.phone.trim().isEmpty() ? "A customer" : r.who.phone.trim()) : r.who.name.trim();
        String s = who + " brought " + r.came + (r.came == 1 ? " friend, " : " friends, ") + r.paid + " bought";
        int owed = r.owed();
        return s + (owed > 0 ? " · " + owed + (owed == 1 ? " reward owed" : " rewards owed") : "");
    }
}
