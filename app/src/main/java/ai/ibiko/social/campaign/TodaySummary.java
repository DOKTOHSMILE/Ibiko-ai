package ai.ibiko.social.campaign;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** Today across running campaigns at a glance: posted, still to go, late, failed, and the next post's time. */
public final class TodaySummary {
    public int posted, toGo, late, failed;
    /** The next post still to go (today or later), or 0. */
    public long next;
    public String nextNetwork = "";

    public static TodaySummary of(List<Campaign> all, long now, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long start = cal.getTimeInMillis();
        cal.add(Calendar.DAY_OF_MONTH, 1);
        long end = cal.getTimeInMillis();
        TodaySummary s = new TodaySummary();
        for (Campaign c : all) {
            if (c.status != Campaign.Status.ACTIVE) {
                continue;
            }
            for (Campaign.Item it : c.items) {
                boolean today = it.at >= start && it.at < end;
                if (it.state == Campaign.State.PLANNED) {
                    if (it.at < now - LatePosts.LATE_MS) {
                        s.late++;
                    } else if (today) {
                        s.toGo++;
                    }
                    if (it.at >= now - LatePosts.LATE_MS && (s.next == 0 || it.at < s.next)) {
                        s.next = it.at;
                        s.nextNetwork = it.network == null ? "" : it.network;
                    }
                } else if (today && it.state == Campaign.State.POSTED) {
                    s.posted++;
                } else if (today && it.state == Campaign.State.FAILED) {
                    s.failed++;
                }
            }
        }
        return s;
    }

    /** The headline: "2 late · tap Post now", "Next post 14:30 on Facebook", or "Nothing planned". */
    public String headline(java.text.DateFormat time) {
        if (late > 0) {
            return late + (late == 1 ? " post is late" : " posts are late");
        }
        if (next > 0) {
            return "Next post " + time.format(new java.util.Date(next))
                    + (nextNetwork.isEmpty() ? "" : " on " + CampaignRunner.shown(nextNetwork));
        }
        return "Nothing planned";
    }

    /** "3 out · 2 to go · 1 failed" (parts that are 0 left out; "Nothing out yet" when all are). */
    public String line() {
        StringBuilder b = new StringBuilder();
        if (posted > 0) {
            b.append(posted).append(" out");
        }
        if (toGo > 0) {
            b.append(b.length() > 0 ? " · " : "").append(toGo).append(" to go today");
        }
        if (failed > 0) {
            b.append(b.length() > 0 ? " · " : "").append(failed).append(" failed");
        }
        return b.length() == 0 ? "Nothing out yet today" : b.toString();
    }
}
