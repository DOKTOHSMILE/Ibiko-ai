package ai.ibiko.social.campaign;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Posts that come due long after their time: the phone paused Ibiko (some makers freeze apps in the background until
 * they're opened). Each campaign says what such a post does: goes out now, is skipped, or moves to the same time the
 * next day. After a run that found late posts, Ibiko says so once in a while, with the way to keep it running.
 */
public final class LatePosts {
    private LatePosts() {
    }

    /** A post found this long after its time was held up by the phone, not by Ibiko's own spacing. */
    static final long LATE_MS = 30 * 60_000L;
    static final long DAY_MS = 24 * 3_600_000L;
    /** The note about a paused phone comes at most this often. */
    static final long TELL_EVERY_MS = 12 * 3_600_000L;

    public static final String POST = "post", SKIP = "skip", TOMORROW = "tomorrow";
    public static final String[] MODES = {POST, SKIP, TOMORROW};

    /** The campaign's choice, POST when unset or unknown. */
    public static String mode(Campaign c) {
        return c != null && java.util.Arrays.asList(MODES).contains(c.latePosts) ? c.latePosts : POST;
    }

    /** What a run found: how many posts were late and the latest of them. */
    public static final class Found {
        public int count;
        public long most;

        void saw(long late) {
            count++;
            most = Math.max(most, late);
        }
    }

    /**
     * Applies the campaign's choice to a due post. True when it goes out now; false when it was skipped or moved (its
     * state, time and note are set: save it).
     */
    public static boolean go(Campaign.Item it, String mode, long now, Found found) {
        long late = now - it.at;
        if (late < LATE_MS) {
            return true;
        }
        if (found != null) {
            found.saw(late);
        }
        String why = "It was due " + howLate(late) + " earlier; the phone had paused Ibiko.";
        if (SKIP.equals(mode)) {
            it.state = Campaign.State.SKIPPED;
            it.result = "Skipped: " + why;
            return false;
        }
        if (TOMORROW.equals(mode)) {
            while (it.at <= now) {
                it.at += DAY_MS;
            }
            it.result = "Moved to the same time the next day: " + why;
            return false;
        }
        return true;
    }

    /** "40 minutes", "2 hours", "3 days". */
    public static String howLate(long ms) {
        long min = Math.max(1, ms / 60_000L);
        if (min < 90) {
            return min + (min == 1 ? " minute" : " minutes");
        }
        long h = Math.round(min / 60.0);
        if (h < 36) {
            return h + (h == 1 ? " hour" : " hours");
        }
        long d = Math.round(h / 24.0);
        return d + (d == 1 ? " day" : " days");
    }

    /** The note's words for what a run found. */
    public static String said(Found f) {
        return (f.count == 1 ? "A post came due " : f.count + " posts came due up to ") + howLate(f.most)
                + " late: your phone paused Ibiko in the background. Tap to keep Ibiko running.";
    }

    /** Says once in a while that the phone paused Ibiko, opening Settings › Work and actions when tapped. */
    static void tell(Context c, Found f, long now) {
        if (f == null || f.count == 0) {
            return;
        }
        SharedPreferences p = c.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        if (now - p.getLong("late_told", 0) < TELL_EVERY_MS) {
            return;
        }
        p.edit().putLong("late_told", now).putInt("late_count", f.count).putLong("late_most", f.most).apply();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        if (nm.getNotificationChannel(CampaignRunner.CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CampaignRunner.CHANNEL, "Campaigns",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("How your social media campaigns are going");
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(c, 7301,
                new Intent(c, ai.ibiko.chat.ui.SettingsWorkActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = said(f);
        Notification n = new Notification.Builder(c, CampaignRunner.CHANNEL)
                .setSmallIcon(ai.ibiko.R.drawable.ic_send)
                .setContentTitle("Posts went out late")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            ai.ibiko.main.Notices.log(c, 7301, n);
            nm.notify(7301, n);
        } catch (SecurityException noPermission) {
            // notifications off: the post's own note says it
        }
    }
}
