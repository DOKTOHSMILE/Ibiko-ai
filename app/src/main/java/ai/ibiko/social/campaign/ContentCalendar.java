package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

/**
 * Every campaign's posts on one calendar: what is planned, what went out, what failed, what is held, and the posts of
 * campaigns still waiting for approval. Days are keyed yyyymmdd in the phone's time zone.
 */
public final class ContentCalendar {
    /** What a post is, as the calendar shows it. */
    public enum Kind {
        DRAFT("Waiting for approval"), PLANNED("Planned"), HELD("Held"), POSTED("Posted"), FAILED("Failed"),
        SKIPPED("Skipped");

        public final String shown;

        Kind(String shown) {
            this.shown = shown;
        }
    }

    /** What a held post says: it stays off until the person lets it go. */
    public static final String HELD_NOTE = "Held: it won't go out until you let it.";

    public static final class Entry {
        public final Campaign campaign;
        public final Campaign.Item item;
        public final Kind kind;

        Entry(Campaign campaign, Campaign.Item item, Kind kind) {
            this.campaign = campaign;
            this.item = item;
            this.kind = kind;
        }
    }

    private ContentCalendar() {
    }

    public static Kind kind(Campaign c, Campaign.Item it) {
        switch (it.state) {
            case POSTED:
                return Kind.POSTED;
            case FAILED:
                return Kind.FAILED;
            case SKIPPED:
                return held(it) ? Kind.HELD : Kind.SKIPPED;
            default:
                return c.status == Campaign.Status.DRAFT ? Kind.DRAFT
                        : c.status == Campaign.Status.PAUSED ? Kind.HELD : Kind.PLANNED;
        }
    }

    public static boolean held(Campaign.Item it) {
        return it.state == Campaign.State.SKIPPED && it.result.startsWith("Held");
    }

    /** Keeps a planned post off the schedule until it is let go. */
    public static void hold(Campaign.Item it) {
        if (it.state == Campaign.State.PLANNED || it.state == Campaign.State.FAILED) {
            it.state = Campaign.State.SKIPPED;
            it.result = HELD_NOTE;
        }
    }

    /**
     * Puts a held post back on the schedule; one whose time has passed goes out at the next run. A campaign that ended
     * because only held posts were left runs again for it.
     */
    public static void letGo(Campaign c, Campaign.Item it, long now) {
        if (held(it)) {
            it.state = Campaign.State.PLANNED;
            it.result = "";
            it.at = Math.max(it.at, now);
            if (c.status == Campaign.Status.DONE) {
                c.status = Campaign.Status.ACTIVE;
            }
        }
    }

    /** Day key (yyyymmdd) of {@code at} in {@code zone}. */
    public static int day(long at, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(at);
        return cal.get(Calendar.YEAR) * 10000 + (cal.get(Calendar.MONTH) + 1) * 100 + cal.get(Calendar.DAY_OF_MONTH);
    }

    /** Every post of {@code all} from {@code from} (inclusive) to {@code to} (exclusive), by day, each day in time order. */
    public static Map<Integer, List<Entry>> days(List<Campaign> all, long from, long to, TimeZone zone) {
        Map<Integer, List<Entry>> out = new TreeMap<Integer, List<Entry>>();
        for (Campaign c : all) {
            for (Campaign.Item it : c.items) {
                if (it.at < from || it.at >= to) {
                    continue;
                }
                List<Entry> d = out.get(day(it.at, zone));
                if (d == null) {
                    d = new ArrayList<Entry>();
                    out.put(day(it.at, zone), d);
                }
                d.add(new Entry(c, it, kind(c, it)));
            }
        }
        for (List<Entry> d : out.values()) {
            d.sort((x, y) -> Long.compare(x.item.at, y.item.at));
        }
        return out;
    }

    /** The first moment of the month holding {@code at}, moved by {@code months}. */
    public static long monthStart(long at, int months, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(at);
        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.MONTH, months);
        return cal.getTimeInMillis();
    }

    /** The first moment of the week holding {@code at} (the phone's first weekday), moved by {@code weeks}. */
    public static long weekStart(long at, int weeks, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(at);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        int back = (cal.get(Calendar.DAY_OF_WEEK) - cal.getFirstDayOfWeek() + 7) % 7;
        cal.add(Calendar.DAY_OF_MONTH, -back + 7 * weeks);
        return cal.getTimeInMillis();
    }

    /** The day {@code day} (yyyymmdd) at the same time of day as {@code at}. */
    public static long onDay(long at, int day, TimeZone zone) {
        Calendar from = Calendar.getInstance(zone);
        from.setTimeInMillis(at);
        Calendar to = Calendar.getInstance(zone);
        to.clear();
        to.set(day / 10000, (day / 100) % 100 - 1, day % 100, from.get(Calendar.HOUR_OF_DAY), from.get(Calendar.MINUTE));
        return to.getTimeInMillis();
    }

    /**
     * Moves a post to another day at its own time (dragged in the planner). Only a post still to go out, or held,
     * can move, and never into the past. Returns why it can't, or "" when it moved.
     */
    public static String moveTo(Campaign.Item it, int day, TimeZone zone, long now) {
        if (it.state != Campaign.State.PLANNED && !held(it)) {
            return "Only a post still to go out can move.";
        }
        long to = onDay(it.at, day, zone);
        if (to < now) {
            return "That time has passed; pick today or a later day.";
        }
        it.at = to;
        it.tries = 0;
        return "";
    }

    /** Posts that should have gone out over {@code grace} ago and haven't: still planned, not held. */
    public static List<Entry> late(List<Campaign> all, long now, long grace) {
        List<Entry> out = new ArrayList<Entry>();
        for (Campaign c : all) {
            if (c.status != Campaign.Status.ACTIVE) {
                continue;
            }
            for (Campaign.Item it : c.items) {
                if (it.state == Campaign.State.PLANNED && it.at < now - grace) {
                    out.add(new Entry(c, it, kind(c, it)));
                }
            }
        }
        out.sort((x, y) -> Long.compare(x.item.at, y.item.at));
        return out;
    }
}
