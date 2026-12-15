package ai.ibiko.social.campaign;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import ai.ibiko.social.ApiPoster;
import ai.ibiko.social.Platform;

/**
 * Once a day, asks Facebook whether the saved Page key still works and when it runs out, and tells the owner a week
 * before it does (or at once when it already stopped), so posts don't start failing without warning.
 */
public final class KeyWatch {
    private KeyWatch() {
    }

    static final long DAY_MS = 24 * 3_600_000L, WARN_MS = 7 * DAY_MS;
    static final String CHECKED = "key_checked", SAID = "key_said";

    /** What to tell the owner about the key, or null when it's fine. */
    static String warning(ApiPoster.Health h, long now) {
        if (h == null || !h.known) {
            return null; // not reachable or not saved: nothing certain to say
        }
        if (!h.valid) {
            return "Your Facebook Page key no longer works (" + h.why + "), so Page posts will fail. Enter a new one in"
                    + " Settings › Social media and campaigns.";
        }
        if (h.expiresAt > 0 && h.expiresAt - now <= WARN_MS) {
            long days = Math.max(0, (h.expiresAt - now + DAY_MS - 1) / DAY_MS);
            return "Your Facebook Page key runs out " + (days <= 0 ? "today" : days == 1 ? "tomorrow" : "in " + days + " days")
                    + ". Enter a new one in Settings › Social media and campaigns before then, or Page posts will fail.";
        }
        return null;
    }

    /** The daily check; called from the posting backstop. Off the main thread. */
    static void daily(Context c) {
        if (!ApiPoster.ready(c, Platform.FACEBOOK)) {
            return;
        }
        SharedPreferences p = c.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - p.getLong(CHECKED, 0) < DAY_MS) {
            return;
        }
        p.edit().putLong(CHECKED, now).apply();
        String said = warning(ApiPoster.facebookHealth(c), now);
        p.edit().putString(SAID, said == null ? "" : said).apply();
        if (said != null) {
            tell(c, said);
        }
    }

    private static void tell(Context c, String text) {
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
        PendingIntent open = PendingIntent.getActivity(c, 7302,
                new Intent(c, ai.ibiko.chat.ui.SettingsSocialActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CampaignRunner.CHANNEL)
                .setSmallIcon(ai.ibiko.R.drawable.ic_send)
                .setContentTitle("Facebook key")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            ai.ibiko.main.Notices.log(c, 7302, n);
            nm.notify(7302, n);
        } catch (SecurityException noPermission) {
            // notifications off: Settings shows the key's state when checked
        }
    }
}
