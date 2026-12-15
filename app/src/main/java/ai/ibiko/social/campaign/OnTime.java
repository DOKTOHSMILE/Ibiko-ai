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
    /** Failed posts by why, most first ("Sign-in or token": 2); kept in the order first met while counting. */
    public final java.util.LinkedHashMap<String, Integer> reasons = new java.util.LinkedHashMap<String, Integer>();

    /** A failure's reason in a few words, so failures can be counted by kind. */
    public static String reason(String why) {
        String w = why == null ? "" : why.toLowerCase(Locale.ROOT);
        if (w.trim().isEmpty()) {
            return "Unknown";
        }
        if (w.contains("permission") || w.contains("pages_manage_posts") || w.contains("forbidden") || w.contains("403")) {
            return "Missing permission";
        }
        if (w.contains("token") || w.contains("oauth") || w.contains("session has expired") || w.contains("signed out")
                || w.contains("sign in") || w.contains("sign-in") || w.contains("unauthorized") || w.contains("401")
                || w.contains("key couldn't be opened")) {
            return "Sign-in or token";
        }
        if (w.contains("credits") || w.contains("payment")) {
            return "API credits";
        }
        if (w.contains("picture") || w.contains("photo") || w.contains("image")) {
            return "Picture";
        }
        if (w.contains("handed to you")) {
            return "Left to share by hand";
        }
        if (w.contains("internet") || w.contains("timed out") || w.contains("timeout") || w.contains("network")
                || w.contains("connect")) {
            return "No internet";
        }
        return "Other";
    }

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
                        t.reasons.merge(reason(it.result), 1, Integer::sum);
                        break;
                    case SKIPPED:
                        t.skipped++;
                        break;
                    default:
                        t.waiting++;
                }
            }
        }
        java.util.List<java.util.Map.Entry<String, Integer>> byCount = new java.util.ArrayList<>(t.reasons.entrySet());
        byCount.sort((a, b) -> b.getValue() - a.getValue());
        t.reasons.clear();
        for (java.util.Map.Entry<String, Integer> e : byCount) {
            t.reasons.put(e.getKey(), e.getValue());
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
        if (!reasons.isEmpty()) {
            s.append("\nFailures: ").append(failures()).append('.');
        }
        return s.toString();
    }

    /** The failures by reason in words, most first: "Sign-in or token 2, No internet 1" ("" when none failed). */
    public String failures() {
        StringBuilder s = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : reasons.entrySet()) {
            if (s.length() > 0) {
                s.append(", ");
            }
            s.append(e.getKey()).append(' ').append(e.getValue());
        }
        return s.toString();
    }

    /** Published out of planned, as a whole percent (0 when nothing came due). */
    public int percent() {
        return due == 0 ? 0 : (int) Math.round(100.0 * posted / due);
    }
}
