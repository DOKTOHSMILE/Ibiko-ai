package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * Today and tomorrow across every campaign: what needs the person (posts to share, posts that failed, plans to
 * approve), then each day's posts in time order, with how many went out and how many are still to come. Pure Java.
 */
public final class TodayPlan {
    /** What a post that needs the person is waiting for. */
    public enum Need { SHARE, RETRY, APPROVE }

    /** A post that needs the person, and why. */
    public static final class Needed {
        public final Campaign campaign;
        public final Campaign.Item item;
        public final Need need;

        Needed(Campaign campaign, Campaign.Item item, Need need) {
            this.campaign = campaign;
            this.item = item;
            this.need = need;
        }
    }

    public final List<Needed> needs = new ArrayList<Needed>();
    public final List<ContentCalendar.Entry> today = new ArrayList<ContentCalendar.Entry>();
    public final List<ContentCalendar.Entry> tomorrow = new ArrayList<ContentCalendar.Entry>();
    /** Today's posts that went out, and those still to go out. */
    public int out, toCome;

    private TodayPlan() {
    }

    /** The first moment of the day holding {@code at}, moved by {@code days}. */
    public static long dayStart(long at, int days, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(at);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_MONTH, days);
        return cal.getTimeInMillis();
    }

    public static TodayPlan of(List<Campaign> all, long now, TimeZone zone) {
        TodayPlan p = new TodayPlan();
        long start = dayStart(now, 0, zone), next = dayStart(now, 1, zone), after = dayStart(now, 2, zone);
        for (List<ContentCalendar.Entry> d : ContentCalendar.days(all, start, next, zone).values()) {
            p.today.addAll(d);
        }
        for (List<ContentCalendar.Entry> d : ContentCalendar.days(all, next, after, zone).values()) {
            p.tomorrow.addAll(d);
        }
        for (ContentCalendar.Entry e : p.today) {
            if (e.kind == ContentCalendar.Kind.POSTED) {
                p.out++;
            } else if (e.kind == ContentCalendar.Kind.PLANNED || e.kind == ContentCalendar.Kind.DRAFT) {
                p.toCome++;
            }
        }
        for (Object[] m : CampaignRunner.missedShares(all, now)) {
            p.needs.add(new Needed((Campaign) m[0], (Campaign.Item) m[1], Need.SHARE));
        }
        // a post that failed in the last day, while its campaign still runs
        for (Campaign c : all) {
            if (c.status != Campaign.Status.ACTIVE) {
                continue;
            }
            for (Campaign.Item it : c.items) {
                if (it.state == Campaign.State.FAILED && it.at > now - CampaignRunner.SHARE_GRACE_MS && it.at <= now) {
                    p.needs.add(new Needed(c, it, Need.RETRY));
                }
            }
        }
        // one card per plan waiting for approval whose posts fall today or tomorrow
        Map<String, Needed> drafts = new LinkedHashMap<String, Needed>();
        for (List<ContentCalendar.Entry> day : new List[]{p.today, p.tomorrow}) {
            for (ContentCalendar.Entry e : day) {
                if (e.kind == ContentCalendar.Kind.DRAFT && !drafts.containsKey(e.campaign.id)) {
                    drafts.put(e.campaign.id, new Needed(e.campaign, e.item, Need.APPROVE));
                }
            }
        }
        p.needs.addAll(drafts.values());
        return p;
    }

    /** How a post that needs the person is described. */
    public static String why(Needed n) {
        switch (n.need) {
            case SHARE:
                return "Due on " + CampaignRunner.shown(n.item.network) + " and not shared yet";
            case RETRY:
                String r = n.item.result.replaceFirst("^waiting:\\s*", "").trim();
                return "Didn't go out" + (r.isEmpty() ? "" : ": " + r);
            default:
                return "This plan is waiting for your approval";
        }
    }

    /** The button for it. */
    public static String act(Need n) {
        return n == Need.SHARE ? "Share now" : n == Need.RETRY ? "Try again" : "Review plan";
    }
}
