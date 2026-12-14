package ai.ibiko.social.campaign;

import java.util.List;
import java.util.Locale;

/**
 * The on-time report for the tester trial: of the posts that came due, how many went out, how many failed or were
 * skipped, and how late the ones that went out were (median and worst, in minutes, from their planned time). Counted
 * on the phone from the campaigns themselves; nothing is sent anywhere. Pure Java.
 */
public final class OnTime {
    public int due, posted, failed, skipped, waiting, within10;
    /** Lateness of posted posts, in minutes: middle value and worst (-1 when none is known). */
    public long medianLate = -1, worstLate = -1;

    public static OnTime of(List<Campaign> all, long since, long now) {
        OnTime t = new OnTime();
        java.util.ArrayList<Long> late = new java.util.ArrayList<Long>();
        for (Campaign c : all) {
            for (Campaign.Item it : c.items) {
                long planned = it.firstAt > 0 ? it.firstAt : it.at;
                if (planned < since || planned > now) {
                    continue;
                }
                t.due++;
                switch (it.state) {
                    case POSTED:
                        t.posted++;
                        if (it.postedAt > 0) {
                            long m = Math.max(0, it.postedAt - planned) / 60_000L;
                            late.add(m);
                            if (m <= 10) {
                                t.within10++;
                            }
                        }
                        break;
                    case FAILED:
                        t.failed++;
                        break;
                    case SKIPPED:
                        t.skipped++;
                        break;
                    default:
                        t.waiting++;
                }
            }
        }
        if (!late.isEmpty()) {
            java.util.Collections.sort(late);
            t.medianLate = late.get(late.size() / 2);
            t.worstLate = late.get(late.size() - 1);
        }
        return t;
    }

    /** The report in words, ready to share with whoever runs the trial. */
    public String words(int days) {
        if (due == 0) {
            return "No posts came due in the last " + days + " days.";
        }
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.ROOT, "Last %d days: %d posts came due, %d went out (%d%%), %d failed, %d skipped, %d still waiting.",
                days, due, posted, Math.round(100.0 * posted / due), failed, skipped, waiting));
        if (medianLate >= 0) {
            s.append(String.format(Locale.ROOT, "\nOn time (within 10 minutes): %d of %d posted. Typical delay %d min, worst %d min.",
                    within10, posted, medianLate, worstLate));
        }
        return s.toString();
    }
}
