package ai.ibiko.social.campaign;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

/**
 * A campaign's posts still to go, in the phone's calendar: one event a post at its time, with a reminder. The calendar
 * app is never paused by the phone's power saving, so its reminder comes even when Ibiko is held back; the event's
 * link (ibiko://run) opens Ibiko and the due posts go. The events follow the campaign: posts out, skipped, moved or
 * deleted are taken off or moved on the next sync.
 */
public final class CampaignCalendar {
    private CampaignCalendar() {
    }

    /** How long each event lasts in the calendar. */
    static final long LENGTH_MS = 15 * 60_000L;

    /** The words in each event that say which campaign it belongs to (found again on the next sync). */
    static String mark(String campaignId) {
        return "ibiko-campaign:" + campaignId;
    }

    /** The link that opens Ibiko and posts what is due. */
    public static String link(String campaignId) {
        return "ibiko://run?campaign=" + Uri.encode(campaignId);
    }

    /** The same link with this phone's run key, so only a calendar event Ibiko wrote can post. */
    public static String link(Context c, String campaignId) {
        return link(campaignId) + "&k=" + Uri.encode(key(c));
    }

    /** True when {@code u} carries the key this phone put on its own calendar links. */
    public static boolean keyed(Context c, Uri u) {
        if (c == null || u == null) {
            return false;
        }
        String k = u.getQueryParameter("k");
        return k != null && !k.isEmpty() && k.equals(key(c));
    }

    static String key(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("campaigns", Context.MODE_PRIVATE);
        String k = p.getString("run_key", "");
        if (k == null || k.isEmpty()) {
            byte[] b = new byte[16];
            new java.security.SecureRandom().nextBytes(b);
            StringBuilder s = new StringBuilder();
            for (byte x : b) {
                s.append(String.format("%02x", x & 0xff));
            }
            k = s.toString();
            p.edit().putString("run_key", k).apply();
        }
        return k;
    }

    static String title(Campaign c, Campaign.Item it) {
        String net = it.network == null || it.network.isEmpty() ? "Post" : it.network;
        return "Ibiko: " + net + " post · " + (c.name.isEmpty() ? "campaign" : c.name);
    }

    static String description(Campaign c, Campaign.Item it) {
        return description(c, it, link(c.id));
    }

    static String description(Campaign c, Campaign.Item it, String open) {
        return CampaignRunner.firstWords(it.text == null ? "" : it.text, 30)
                + "\n\nIbiko posts this at its time. If it hasn't gone out, open Ibiko: " + open
                + "\n\n" + mark(c.id);
    }

    /** Whether Ibiko may write to the calendar. */
    public static boolean allowed(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    /** NO_PERMISSION or NO_CALENDAR, else how many posts are in the calendar now. */
    public static final int NO_PERMISSION = -1, NO_CALENDAR = -2;

    /**
     * Puts the campaign's posts still to go in the calendar (replacing what an earlier sync put there); a campaign not
     * running, or with the calendar off, has its events taken away.
     */
    public static int sync(Context ctx, Campaign c) {
        if (!allowed(ctx)) {
            return NO_PERMISSION;
        }
        ContentResolver cr = ctx.getContentResolver();
        try {
            remove(cr, c.id);
            if (!c.calendar || c.status != Campaign.Status.ACTIVE) {
                return 0;
            }
            long cal = calendarId(cr);
            if (cal < 0) {
                return NO_CALENDAR;
            }
            int n = 0;
            long now = System.currentTimeMillis();
            for (Campaign.Item it : c.planned()) {
                if (it.at < now - LENGTH_MS) {
                    continue;
                }
                ContentValues v = new ContentValues();
                v.put(CalendarContract.Events.CALENDAR_ID, cal);
                v.put(CalendarContract.Events.TITLE, title(c, it));
                v.put(CalendarContract.Events.DESCRIPTION, description(c, it, link(ctx, c.id)));
                v.put(CalendarContract.Events.DTSTART, it.at);
                v.put(CalendarContract.Events.DTEND, it.at + LENGTH_MS);
                v.put(CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().getID());
                v.put(CalendarContract.Events.HAS_ALARM, 1);
                Uri made = cr.insert(CalendarContract.Events.CONTENT_URI, v);
                if (made == null) {
                    continue;
                }
                ContentValues r = new ContentValues();
                r.put(CalendarContract.Reminders.EVENT_ID, Long.parseLong(made.getLastPathSegment()));
                r.put(CalendarContract.Reminders.MINUTES, 0);
                r.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT);
                cr.insert(CalendarContract.Reminders.CONTENT_URI, r);
                n++;
            }
            return n;
        } catch (RuntimeException e) {
            return NO_CALENDAR;
        }
    }

    /** Takes the campaign's events out of the calendar. */
    public static void remove(Context ctx, String campaignId) {
        if (!allowed(ctx)) {
            return;
        }
        try {
            remove(ctx.getContentResolver(), campaignId);
        } catch (RuntimeException ignored) {
            // the calendar app is gone or busy: taken away on the next sync
        }
    }

    private static void remove(ContentResolver cr, String campaignId) {
        cr.delete(CalendarContract.Events.CONTENT_URI, CalendarContract.Events.DESCRIPTION + " LIKE ?",
                new String[]{"%" + mark(campaignId)});
    }

    /** The phone's main calendar Ibiko can write to (the primary one first), or -1. */
    static long calendarId(ContentResolver cr) {
        long best = -1;
        try (Cursor q = cr.query(CalendarContract.Calendars.CONTENT_URI,
                new String[]{CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY,
                        CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.VISIBLE},
                null, null, null)) {
            while (q != null && q.moveToNext()) {
                if (q.getInt(2) < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR || q.getInt(3) == 0) {
                    continue;
                }
                if (q.getInt(1) == 1) {
                    return q.getLong(0);
                }
                if (best < 0) {
                    best = q.getLong(0);
                }
            }
        } catch (RuntimeException ignored) {
            // no calendar provider
        }
        return best;
    }
}
