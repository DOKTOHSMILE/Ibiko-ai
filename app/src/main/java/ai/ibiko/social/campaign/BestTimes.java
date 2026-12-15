package ai.ibiko.social.campaign;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The best times heatmap: day of the week by part of the day, scored from the posts that went out then. A post's
 * reactions count 1 each, comments and shares 3, and each sale it brought 10, so the map leans on what sells.
 * With fewer than {@link #ENOUGH} posts out it says "not enough data yet" rather than naming a winner. Pure Java.
 */
public final class BestTimes {
    private BestTimes() {
    }

    public static final int ENOUGH = 8;
    /** Monday first. */
    public static final String[] DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    public static final String[] DAY_NAMES = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};
    /** 6 to 12, 12 to 17, 17 to 21, 21 to 6. */
    public static final String[] PARTS = {"Morning", "Afternoon", "Evening", "Night"};

    public static final class Map {
        public final int[][] score = new int[7][4];
        public final int[][] posts = new int[7][4];
        public int total;
        public int bestDay = -1, bestPart = -1;

        public int most() {
            int m = 0;
            for (int[] row : score) {
                for (int v : row) {
                    m = Math.max(m, v);
                }
            }
            return m;
        }

        public boolean enough() {
            return total >= ENOUGH && bestDay >= 0;
        }

        /** "Best so far: Saturday evening." or why there's no answer yet. */
        public String line() {
            if (!enough()) {
                return "Not enough data yet: " + total + " of " + ENOUGH + " posts out. The map fills in as posts go out.";
            }
            return "Best so far: " + DAY_NAMES[bestDay] + " " + PARTS[bestPart].toLowerCase(Locale.ROOT)
                    + ". Darker means more reactions, comments and sales.";
        }
    }

    static int part(int hour) {
        return hour >= 6 && hour < 12 ? 0 : hour >= 12 && hour < 17 ? 1 : hour >= 17 && hour < 21 ? 2 : 3;
    }

    /** Monday 0 to Sunday 6. */
    static int day(Calendar c) {
        return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    public static Map of(List<Library.Row> rows, List<Sales.Sale> sales, TimeZone zone) {
        Map m = new Map();
        Calendar c = Calendar.getInstance(zone);
        for (Library.Row r : rows) {
            long at = r.item.postedAt > 0 ? r.item.postedAt : r.item.at;
            if (at <= 0) {
                continue;
            }
            c.setTimeInMillis(at);
            int d = day(c), p = part(c.get(Calendar.HOUR_OF_DAY));
            int sold = 0;
            for (Sales.Sale s : sales) {
                sold += !s.item.isEmpty() && s.item.equals(r.item.id) ? 1 : 0;
            }
            m.score[d][p] += r.count.reactions + 3 * r.count.talk + 10 * sold;
            m.posts[d][p]++;
            m.total++;
        }
        int best = 0;
        for (int d = 0; d < 7; d++) {
            for (int p = 0; p < 4; p++) {
                // a slot's average per post, so one busy slot doesn't win on numbers alone
                int avg = m.posts[d][p] == 0 ? 0 : m.score[d][p] / m.posts[d][p];
                if (avg > best) {
                    best = avg;
                    m.bestDay = d;
                    m.bestPart = p;
                }
            }
        }
        return m;
    }
}
