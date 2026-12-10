package ai.ibiko.social.campaign;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * What worked best in a campaign so far: its best post (by response: reactions, comments and shares worth three, then
 * views) and the time of day its posts did best. Pure Java over the campaign and its counts.
 */
public final class CampaignBest {
    private CampaignBest() {
    }

    /** Posts out before a best time is named: fewer say nothing. */
    static final int MIN_FOR_TIME = 3;

    public static final class Found {
        /** The best post, or null when none has had a response yet. */
        public Campaign.Item post;
        public int score, views;
        /** The best part of the day ("morning", "afternoon", "evening", "night") and its hour, or "" when not known yet. */
        public String part = "";
        public int hour = -1;
    }

    static String partOf(int hour) {
        return hour < 5 ? "night" : hour < 12 ? "morning" : hour < 17 ? "afternoon" : hour < 21 ? "evening" : "night";
    }

    public static Found of(Campaign c, Results r, TimeZone zone) {
        Found f = new Found();
        int[] hourScore = new int[24];
        int[] hourPosts = new int[24];
        int out = 0;
        Calendar cal = Calendar.getInstance(zone);
        for (Campaign.Item it : c.items) {
            if (it.state != Campaign.State.POSTED) {
                continue;
            }
            out++;
            Results.Count n = r == null ? null : r.of(it.id);
            int score = n == null ? 0 : n.score(), views = n == null ? 0 : n.views;
            if (score + views > 0 && (f.post == null || score > f.score || (score == f.score && views > f.views))) {
                f.post = it;
                f.score = score;
                f.views = views;
            }
            cal.setTimeInMillis(it.at);
            int h = cal.get(Calendar.HOUR_OF_DAY);
            hourScore[h] += score * 10 + Math.min(views, 1000) / 100; // response first, views break ties
            hourPosts[h]++;
        }
        if (out >= MIN_FOR_TIME) {
            double best = 0;
            for (int h = 0; h < 24; h++) {
                if (hourPosts[h] > 0 && (double) hourScore[h] / hourPosts[h] > best) {
                    best = (double) hourScore[h] / hourPosts[h];
                    f.hour = h;
                }
            }
            if (f.hour >= 0) {
                f.part = partOf(f.hour);
            }
        }
        return f;
    }

    /** In words, for the campaign's page; "" when there's nothing to say yet. */
    public static String words(Campaign c, Results r, TimeZone zone) {
        Found f = of(c, r, zone);
        StringBuilder s = new StringBuilder();
        if (f.post != null) {
            SimpleDateFormat when = new SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault());
            when.setTimeZone(zone);
            s.append("Best post: “").append(CampaignRunner.firstWords(f.post.text, 10)).append("…” on ")
                    .append(CampaignRunner.shown(f.post.network)).append(", ").append(when.format(new Date(f.post.at)))
                    .append(" · ").append(f.score).append(f.score == 1 ? " point" : " points")
                    .append(f.views > 0 ? ", " + f.views + " views" : "").append('.');
        }
        if (f.hour >= 0) {
            s.append(s.length() > 0 ? "\n" : "").append("Best time: the ").append(f.part).append(", around ")
                    .append(String.format(Locale.US, "%02d:00", f.hour)).append('.')
                    .append(c.optimize ? " Posts still to go move toward it as more results come in." : "");
        }
        return s.toString();
    }
}
