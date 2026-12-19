package ai.ibiko.social.campaign;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * The numbers on the Activity overview, counted from what Ibiko already keeps: the posts that went out (handovers left
 * out, as on Results), the reactions, comments and shares and views those posts' pages showed, and the sales logged
 * this month. Pure Java.
 */
public final class ActivitySummary {
    public int posts, reactions, talk, views, sales;
    public long salesTotal;

    public static ActivitySummary of(List<Campaign> campaigns, java.util.function.Function<String, Results.Count> counts,
                                     List<Sales.Sale> sold, long monthStart) {
        ActivitySummary s = new ActivitySummary();
        for (Library.Row r : Library.results(campaigns, counts)) {
            s.posts++;
            s.reactions += r.count.reactions;
            s.talk += r.count.talk;
            s.views += r.count.views;
        }
        s.sales = Sales.count(sold, monthStart);
        s.salesTotal = Sales.total(sold, monthStart);
        return s;
    }

    /** Midnight on the first of this month, in the phone's time zone. */
    public static long monthStart(long now, TimeZone zone) {
        Calendar c = Calendar.getInstance(zone);
        c.setTimeInMillis(now);
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** New comments and shares since the person last opened Feedback: never below 0 (a deleted post lowers the total). */
    public static int unseen(int talk, int seen) {
        return Math.max(0, talk - seen);
    }
}
