package ai.ibiko.main;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.TrafficStats;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

import ai.ibiko.brain.MiniJson;

/**
 * How much mobile data and Wi-Fi Ibiko itself used, day by day: Android's count of the app's bytes in and out, read
 * now and then (the Usage screen, the 15-minute backstop) and added to the day it was read on. Kept for 14 days.
 * Plus the Data saver switch: pictures stay off when Ibiko reads pages, and the marketplace check waits for Wi-Fi.
 */
public final class DataMeter {
    private DataMeter() {
    }

    static final String KEY = "data_meter";
    public static final String SAVER = "data_saver";
    static final int DAYS_KEPT = 14;

    /** Whether Data saver is on. */
    public static boolean saver(Context c) {
        return prefs(c).getBoolean(SAVER, false);
    }

    public static void setSaver(Context c, boolean on) {
        prefs(c).edit().putBoolean(SAVER, on).apply();
    }

    /** Reads Android's count for Ibiko and adds what's new to today. */
    public static synchronized void sample(Context c) {
        long rx = TrafficStats.getUidRxBytes(android.os.Process.myUid());
        long tx = TrafficStats.getUidTxBytes(android.os.Process.myUid());
        if (rx < 0 || tx < 0) {
            return; // the phone doesn't count per app
        }
        SharedPreferences p = prefs(c);
        p.edit().putString(KEY, update(p.getString(KEY, ""), rx + tx, day(System.currentTimeMillis(), 0))).apply();
    }

    /** Bytes used today and over the last 7 days (today included). */
    public static long[] used(Context c) {
        sample(c);
        String json = prefs(c).getString(KEY, "");
        long now = System.currentTimeMillis();
        List<String> week = new ArrayList<String>();
        for (int i = 0; i < 7; i++) {
            week.add(day(now, i));
        }
        return new long[] {sum(json, week.subList(0, 1)), sum(json, week)};
    }

    /**
     * The meter after a reading of {@code total} bytes on {@code day}: the growth since the last reading is added to
     * that day. A smaller reading means the phone restarted and counts from zero again, so all of it is new.
     */
    static String update(String json, long total, String day) {
        Map<String, Object> m = parse(json);
        long last = (long) MiniJson.num(m.get("last"), -1);
        Map<String, Object> days = new TreeMap<String, Object>(MiniJson.obj(m.get("days")));
        long grew = last < 0 ? 0 : total >= last ? total - last : total;
        days.put(day, (long) MiniJson.num(days.get(day), 0) + grew);
        while (days.size() > DAYS_KEPT) {
            days.remove(((TreeMap<String, Object>) days).firstKey());
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("last", total);
        out.put("days", days);
        return MiniJson.write(out);
    }

    static long sum(String json, List<String> days) {
        Map<String, Object> d = MiniJson.obj(parse(json).get("days"));
        long s = 0;
        for (String k : days) {
            s += (long) MiniJson.num(d.get(k), 0);
        }
        return s;
    }

    /** "20261216" for the day {@code back} days before {@code now}, on the phone's clock. */
    static String day(long now, int back) {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
        f.setTimeZone(TimeZone.getDefault());
        return f.format(new Date(now - back * 86_400_000L));
    }

    /** "0 KB", "850 KB", "12.4 MB", "1.2 GB". */
    public static String size(long bytes) {
        if (bytes < 1024 * 1024) {
            return Math.max(0, bytes / 1024) + " KB";
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
        }
        return String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }

    private static Map<String, Object> parse(String json) {
        try {
            return json == null || json.isEmpty() ? new LinkedHashMap<String, Object>() : MiniJson.obj(MiniJson.parse(json));
        } catch (RuntimeException e) {
            return new LinkedHashMap<String, Object>();
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
    }
}
