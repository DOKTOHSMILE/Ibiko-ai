package ai.ibiko.social.campaign;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Once a day, one summary of what the campaigns did: posts out, skipped or failed (with why), new leads and people due
 * a follow-up, what people did with the posts, and what goes out tomorrow. A notification, and the same in the chat.
 */
public final class Digest {
    /** The hour of the day it comes (8 in the evening, the day's posting done). */
    static final int HOUR = 20;
    static final String ACTION = "ai.ibiko.CAMPAIGN_DIGEST", PREFS = "ibiko_digest", LAST = "last", OFF = "off";
    /** The chat screen's extra that shows the latest digest in the chat. */
    public static final String EXTRA = "show_digest";
    private static final String CHANNEL = "campaign_digest";

    private Digest() {
    }

    /** The day's summary; "" when there's nothing to say (no running campaign, nothing posted, no leads). */
    public static String compose(List<Campaign> campaigns, List<Lead> leads, Results results, long now, TimeZone zone) {
        long since = now - 24 * 3_600_000L;
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(now);
        cal.add(Calendar.DAY_OF_YEAR, 1);
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        long tomorrowEnd = cal.getTimeInMillis();
        Calendar mid = Calendar.getInstance(zone);
        mid.setTimeInMillis(now);
        mid.add(Calendar.DAY_OF_YEAR, 1);
        mid.set(Calendar.HOUR_OF_DAY, 0);
        mid.set(Calendar.MINUTE, 0);
        mid.set(Calendar.SECOND, 0);
        mid.set(Calendar.MILLISECOND, 0);
        long todayEnd = mid.getTimeInMillis();
        SimpleDateFormat time = new SimpleDateFormat("EEE h:mm a", Locale.US);
        time.setTimeZone(zone);

        int out = 0, skipped = 0, failed = 0, views = 0, reactions = 0, talk = 0, running = 0;
        List<String> problems = new ArrayList<String>(), coming = new ArrayList<String>(), later = new ArrayList<String>();
        for (Campaign c : campaigns) {
            running += c.status == Campaign.Status.ACTIVE ? 1 : 0;
            for (Campaign.Item it : c.items) {
                if (it.state == Campaign.State.POSTED && it.at >= since && it.at <= now) {
                    out++;
                }
                if (it.state == Campaign.State.POSTED && results != null) {
                    Results.Count n = results.of(it.id);
                    if (n != null) {
                        views += n.views;
                        reactions += n.reactions;
                        talk += n.talk;
                    }
                }
                if (it.at >= since && it.at <= now && (it.state == Campaign.State.SKIPPED || it.state == Campaign.State.FAILED)) {
                    skipped += it.state == Campaign.State.SKIPPED ? 1 : 0;
                    failed += it.state == Campaign.State.FAILED ? 1 : 0;
                    problems.add("• " + c.name + " · " + CampaignRunner.shown(it.network) + " · "
                            + (it.state == Campaign.State.SKIPPED ? "skipped" : "didn't go out") + ": "
                            + (it.result.isEmpty() ? "no reason given" : it.result.replaceFirst("^Skipped: ", "")));
                }
                if (c.status == Campaign.Status.ACTIVE && it.state == Campaign.State.PLANNED && it.at > now && it.at <= tomorrowEnd) {
                    String t = it.text.replaceAll("https?://\\S+", "").replaceAll("\\s+", " ").trim();
                    (it.at < todayEnd ? later : coming).add("• " + time.format(new Date(it.at)) + " · " + CampaignRunner.shown(it.network) + " · "
                            + c.name + ": " + (t.length() > 80 ? t.substring(0, 80) + "…" : t));
                }
            }
        }
        int newLeads = 0;
        int[] n = LeadSender.tally(leads, now);
        for (Lead l : leads) {
            newLeads += l.at >= since && l.kind == Lead.Kind.LEAD ? 1 : 0;
        }
        if (running == 0 && out == 0 && problems.isEmpty() && n[0] == 0 && n[4] == 0) {
            return "";
        }
        StringBuilder s = new StringBuilder("Your day in marketing\n\n");
        s.append(out).append(out == 1 ? " post" : " posts").append(" went out");
        if (skipped > 0) {
            s.append(", ").append(skipped).append(" skipped");
        }
        if (failed > 0) {
            s.append(", ").append(failed).append(" didn't go out");
        }
        s.append(". So far people gave ").append(views).append(views == 1 ? " view, " : " views, ").append(reactions)
                .append(reactions == 1 ? " reaction and " : " reactions and ").append(talk).append(talk == 1 ? " comment." : " comments.");
        s.append("\n\nLeads: ").append(newLeads).append(" new today, ").append(n[0]).append(" waiting for you")
                .append(n[4] > 0 ? ", " + n[4] + " due a follow-up" : "").append(n[3] > 0 ? ", " + n[3] + " bought so far" : "").append('.');
        if (!problems.isEmpty()) {
            s.append("\n\nNeeds a look:\n").append(String.join("\n", problems));
        }
        if (!later.isEmpty()) {
            s.append("\n\nLater today:\n").append(String.join("\n", later));
        }
        s.append("\n\n").append(coming.isEmpty() ? "Nothing goes out tomorrow." : "Going out tomorrow:\n" + String.join("\n", coming));
        return s.toString().trim();
    }

    /** The summary as a notification line: the first sentence after the title. */
    static String headline(String digest) {
        String[] parts = digest.split("\n\n", 3);
        return parts.length > 1 ? parts[1] : digest;
    }

    /** When the next digest comes: today at {@link #HOUR} if that's still ahead, else tomorrow. */
    static long next(long now, TimeZone zone) {
        Calendar c = Calendar.getInstance(zone);
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, HOUR);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) {
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return c.getTimeInMillis();
    }

    /** Sets the alarm for the next digest (once a day, at {@link #HOUR}); none when the person turned it off. */
    public static void arm(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        PendingIntent fire = PendingIntent.getBroadcast(c, 7, new Intent(c, CampaignRunner.class).setAction(ACTION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(OFF, false)) {
            am.cancel(fire);
            return;
        }
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(System.currentTimeMillis(), TimeZone.getDefault()), fire);
        } catch (RuntimeException ignored) {
            // set again when the app next starts
        }
    }

    /** Turns the daily digest on or off. */
    public static void setOn(Context c, boolean on) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(OFF, !on).apply();
        arm(c);
    }

    /** The latest digest, made now from the phone's campaigns and leads. */
    public static String now(Context c) {
        return compose(CampaignRunner.store(c).all(), LeadSender.store(c).all(), CampaignRunner.results(c),
                System.currentTimeMillis(), TimeZone.getDefault());
    }

    /** The last digest sent ("" before the first). */
    public static String last(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(LAST, "");
    }

    /** Makes today's digest and sends it as a notification that opens it in the chat; nothing on a quiet day. */
    static void send(Context c) {
        String d = now(c);
        if (d.isEmpty()) {
            return;
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(LAST, d).apply();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Daily campaign summary", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Once a day: what your campaigns did, new leads, and what goes out tomorrow");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, ai.ibiko.MainActivity.class).putExtra(EXTRA, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(ai.ibiko.R.drawable.ic_send)
                .setContentTitle("Your day in marketing")
                .setContentText(headline(d))
                .setStyle(new Notification.BigTextStyle().bigText(d.replaceFirst("^Your day in marketing\\s*", "")))
                .setContentIntent(PendingIntent.getActivity(c, 8, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .build();
        try {
            ai.ibiko.main.Notices.log(c, CHANNEL.hashCode(), n);
            nm.notify(CHANNEL.hashCode(), n);
        } catch (SecurityException noPermission) {
            // notifications off: "how did my campaigns do today" in the chat still shows it
        }
    }
}
