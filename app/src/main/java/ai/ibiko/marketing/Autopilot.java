package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.Sales;

/**
 * Objective-based Autopilot: tracks the month's goal ("30 customers", "sell ₦500,000") against the pace it needs,
 * and proposes what to change: moving effort from campaigns that bring no sales to the one that sells, using an
 * experiment's winner, following up quiet customers. It only proposes; the owner approves each change, and nothing
 * here spends money. Pure Java.
 */
public final class Autopilot {
    private Autopilot() {
    }

    /** One proposed change, with why, and what approving it does. */
    public static final class Proposal {
        public final String what, why;
        /** "pause:<campaign id>", "shift:<paid campaign id>", "inbox", "experiments" or "" (nothing to run: advice). */
        public final String action;

        Proposal(String what, String why, String action) {
            this.what = what;
            this.why = why;
            this.action = action;
        }
    }

    /** The review: progress against the goal's pace, and the proposals. */
    public static final class Review {
        public long done, target, expected;
        public boolean money;
        public String progress = "";
        public final List<Proposal> proposals = new ArrayList<Proposal>();
    }

    private static final TimeZone LAGOS = TimeZone.getTimeZone("Africa/Lagos");

    /** The start of this month (Lagos time). */
    static long monthStart(long now) {
        Calendar c = Calendar.getInstance(LAGOS);
        c.setTimeInMillis(now);
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static int daysInMonth(long now) {
        Calendar c = Calendar.getInstance(LAGOS);
        c.setTimeInMillis(now);
        return c.getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    public static Review review(StrategyPlanner.Goal goal, List<Campaign> campaigns, List<Sales.Sale> sales,
                                List<Customer> customers, List<Experiment> experiments, long now) {
        return review(goal, campaigns, sales, customers, experiments, new ArrayList<PaidCampaign>(), now);
    }

    /** As above, and for running ads: move money from an ad that brings no sales to the one that sells (same total). */
    public static Review review(StrategyPlanner.Goal goal, List<Campaign> campaigns, List<Sales.Sale> sales,
                                List<Customer> customers, List<Experiment> experiments, List<PaidCampaign> paid, long now) {
        Review r = new Review();
        long from = monthStart(now);
        int days = daysInMonth(now);
        double elapsed = Math.max(1, (now - from) / 86_400_000.0);
        r.money = goal != null && "naira".equals(goal.kind);
        r.target = goal == null ? 0 : goal.target;
        int newCustomers = 0;
        for (Customer c : customers) {
            newCustomers += c.paidAt >= from && c.stage.ordinal() >= Customer.Stage.PAID.ordinal() ? 1 : 0;
        }
        r.done = r.money ? Sales.total(sales, from) : Math.max(newCustomers, Sales.count(sales, from));
        if (r.target > 0) {
            r.expected = Math.round(r.target * Math.min(1.0, elapsed / days));
            long projected = Math.round(r.done / elapsed * days);
            String unit = r.money ? "" : " " + (goal.kind.isEmpty() ? "customers" : goal.kind);
            String done = r.money ? Sales.naira(r.done) : r.done + unit;
            String target = r.money ? Sales.naira(r.target) : r.target + unit;
            String pace = r.done >= r.expected ? "on pace" : "behind: by now it should be " + (r.money ? Sales.naira(r.expected)
                    : r.expected + unit);
            r.progress = done + " of " + target + " this month, " + pace + ". At this rate: "
                    + (r.money ? Sales.naira(projected) : projected + unit) + " by the month's end.";
        } else {
            r.progress = "No target set. Set one in Your business, and Autopilot tracks it.";
        }

        // campaigns: which sold in the last 30 days, which posted and sold nothing
        long since = now - 30L * 86_400_000L;
        Map<String, Long> money = new LinkedHashMap<String, Long>();
        Map<String, Integer> sold = new LinkedHashMap<String, Integer>();
        for (Sales.Sale s : sales) {
            if (s.at >= since && !s.campaign.isEmpty()) {
                sold.put(s.campaign, sold.getOrDefault(s.campaign, 0) + 1);
                money.put(s.campaign, money.getOrDefault(s.campaign, 0L) + s.amount);
            }
        }
        Campaign best = null;
        List<Campaign> weak = new ArrayList<Campaign>();
        for (Campaign c : campaigns) {
            if (c.status != Campaign.Status.ACTIVE) {
                continue;
            }
            int out = 0;
            for (Campaign.Item it : c.items) {
                out += it.state == Campaign.State.POSTED && it.postedAt >= since ? 1 : 0;
            }
            int n = sold.getOrDefault(c.id, 0);
            if (n > 0 && (best == null || n > sold.getOrDefault(best.id, 0))) {
                best = c;
            }
            if (n == 0 && out >= 5) {
                weak.add(c);
            }
        }
        if (best != null) {
            for (Campaign w : weak) {
                r.proposals.add(new Proposal("Pause “" + w.name + "” and put its effort into “" + best.name + "”",
                        "“" + w.name + "” posted 5 or more times in 30 days with no sale; “" + best.name + "” made "
                                + sold.get(best.id) + (sold.get(best.id) == 1 ? " sale" : " sales") + " ("
                                + Sales.naira(money.get(best.id)) + ").", "pause:" + w.id));
            }
        }
        for (PaidCampaign pc : paid) {
            pc.count(customers);
            PaidCampaign.Ad[] two = pc.shiftable();
            if (two != null) {
                long cash = pc.budget * (two[1].share - PaidCampaign.FLOOR) / 100;
                r.proposals.add(new Proposal("Move " + Sales.naira(cash) + " of the " + pc.product + " ads from the "
                        + two[1].angle.toLowerCase(java.util.Locale.ROOT) + " ad to the " + two[0].angle.toLowerCase(java.util.Locale.ROOT) + " ad",
                        "The " + two[0].angle.toLowerCase(java.util.Locale.ROOT) + " ad made " + two[0].sales
                                + (two[0].sales == 1 ? " sale" : " sales") + "; the " + two[1].angle.toLowerCase(java.util.Locale.ROOT)
                                + " ad brought " + two[1].enquiries + (two[1].enquiries == 1 ? " enquiry" : " enquiries")
                                + " and no sale. The total stays " + Sales.naira(pc.budget) + ".", "shift:" + pc.id));
            }
        }
        for (Experiment e : experiments) {
            e.count(customers);
            Experiment.Version w = e.winner();
            if (w != null) {
                r.proposals.add(new Proposal("Write the next " + e.product + " posts " + w.angle.toLowerCase(java.util.Locale.ROOT),
                        e.verdict(), "experiments"));
            }
        }
        int quiet = Readiness.stalled(customers, now, null).size();
        if (quiet > 0) {
            r.proposals.add(new Proposal("Follow up " + quiet + (quiet == 1 ? " quiet customer" : " quiet customers"),
                    "They asked and went quiet; the drafts are ready in the Inbox.", "inbox"));
        }
        if (r.target > 0 && r.done < r.expected && r.proposals.isEmpty()) {
            r.proposals.add(new Proposal("Test 3 versions of your best product's post",
                    "Behind the goal's pace with nothing yet to show what sells. An experiment finds out.", "experiments"));
        }
        return r;
    }
}
