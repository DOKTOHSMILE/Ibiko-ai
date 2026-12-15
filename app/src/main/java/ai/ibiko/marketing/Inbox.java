package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Inbox's lists from the customer cards: All (newest first), Leads (not yet paid, the readiest first) and
 * Messages (those with a chat, newest first). Comments live on the social leads screen. Pure Java.
 */
public final class Inbox {
    private Inbox() {
    }

    public enum Tab {
        ALL("All"), LEADS("Leads"), COMMENTS("Comments"), MESSAGES("Messages");

        public final String shown;

        Tab(String shown) {
            this.shown = shown;
        }
    }

    /** Where customers come from, as the Inbox's filter shows it. */
    public static final String WHATSAPP = "WhatsApp", POSTS = "Posts", ADS = "Ads and tests", REFERRALS = "Referrals",
            OTHER = "Other";

    /** The channel a customer came through, from their card's source. */
    public static String channel(Customer c) {
        String s = c.source.trim().toUpperCase(Locale.ROOT);
        if (s.isEmpty() || s.equals("WHATSAPP")) {
            return WHATSAPP;
        }
        if (s.startsWith("REF F")) {
            return REFERRALS;
        }
        if (s.startsWith("REF P-")) {
            return POSTS;
        }
        return s.startsWith("REF ") ? ADS : OTHER;
    }

    /** The channels these customers came through, in a fixed order; the filter shows only when there are 2 or more. */
    public static List<String> channels(List<Customer> all) {
        List<String> out = new ArrayList<String>();
        for (String ch : new String[]{WHATSAPP, POSTS, ADS, REFERRALS, OTHER}) {
            for (Customer c : all) {
                if (channel(c).equals(ch)) {
                    out.add(ch);
                    break;
                }
            }
        }
        return out;
    }

    /** The customers a tab lists, in its order (Comments lists none here). */
    public static List<Customer> list(List<Customer> all, Tab tab) {
        return list(all, tab, "");
    }

    /** As above, only those from one channel ("" for every channel). */
    public static List<Customer> list(List<Customer> all, Tab tab, String from) {
        List<Customer> out = new ArrayList<Customer>();
        for (Customer c : all) {
            if (!from.isEmpty() && !channel(c).equals(from)) {
                continue;
            }
            if (tab == Tab.ALL
                    || tab == Tab.LEADS && !c.notFit && c.stage.ordinal() < Customer.Stage.PAID.ordinal()
                    || tab == Tab.MESSAGES && !c.chat.isEmpty()) {
                out.add(c);
            }
        }
        if (tab == Tab.LEADS) {
            out.sort((a, b) -> {
                int d = Integer.compare(Readiness.score(b), Readiness.score(a));
                return d != 0 ? d : Long.compare(b.lastAt, a.lastAt);
            });
        } else {
            out.sort((a, b) -> Long.compare(b.lastAt, a.lastAt));
        }
        return out;
    }

    /** The card's lines: who, the stage and readiness, and the last thing said. */
    public static String card(Customer c) {
        StringBuilder s = new StringBuilder();
        s.append(c.name.trim().isEmpty() ? (c.phone.trim().isEmpty() ? "A customer" : c.phone.trim()) : c.name.trim());
        if (!c.area.trim().isEmpty()) {
            s.append(" · ").append(c.area.trim());
        }
        s.append('\n').append(c.notFit ? "Not a fit" : c.stage.shown);
        if (!c.notFit && c.stage.ordinal() < Customer.Stage.PAID.ordinal()) {
            s.append(" · ready to buy ").append(Readiness.score(c)).append('%');
        }
        if (!c.product.trim().isEmpty()) {
            s.append(" · ").append(c.product.trim());
        }
        if (!c.chat.isEmpty()) {
            String last = c.chat.get(c.chat.size() - 1);
            last = last.startsWith("them: ") ? "They said: " + last.substring(6) : last.startsWith("us: ") ? "You said: " + last.substring(4) : last;
            s.append('\n').append(last.length() > 120 ? last.substring(0, 119) + "…" : last);
        }
        return s.toString();
    }

    /** A new id for a customer card. */
    public static String newId(long now, String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        return "c" + Long.toString(now, 36) + (digits.length() > 4 ? digits.substring(digits.length() - 4) : "")
                .toLowerCase(Locale.ROOT);
    }
}
