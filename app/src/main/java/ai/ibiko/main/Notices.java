package ai.ibiko.main;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ai.ibiko.brain.MiniJson;

/**
 * Every notification Ibiko shows, kept for the Notifications page: what it said, when, and whether it was read. A
 * notification shown again under the same id (a campaign's progress) replaces its entry. Ongoing ones (work in hand,
 * a download's bar) are not kept: they say what is going on now, not something that happened. The newest
 * {@link #MOST} are kept.
 */
public final class Notices {
    public static final int MOST = 200;
    /** Opens what each notification opened, while this run of the app lasts (a PendingIntent can't be saved). */
    private static final Map<Integer, PendingIntent> OPEN = new java.util.concurrent.ConcurrentHashMap<Integer, PendingIntent>();
    /** Told when the list changes (the open page draws it again). */
    public static volatile Runnable changed;

    public static final class Entry {
        public int id;
        public String title = "", text = "", channel = "";
        public long at;
        public boolean read;
    }

    private Notices() {
    }

    private static File file(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "notices.json");
    }

    /** Records {@code n}, shown under {@code id}. Never throws: a notification is shown whether or not it is kept. */
    public static void log(Context c, int id, Notification n) {
        try {
            if (n == null || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0) {
                return;
            }
            android.os.Bundle x = n.extras;
            CharSequence title = x == null ? null : x.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence big = x == null ? null : x.getCharSequence(Notification.EXTRA_BIG_TEXT);
            CharSequence text = big != null ? big : x == null ? null : x.getCharSequence(Notification.EXTRA_TEXT);
            add(c, id, title == null ? "" : title.toString(), text == null ? "" : text.toString(),
                    n.getChannelId() == null ? "" : n.getChannelId(), System.currentTimeMillis());
            if (n.contentIntent != null) {
                OPEN.put(id, n.contentIntent);
            }
        } catch (RuntimeException ignored) {
            // the notification still shows
        }
    }

    static synchronized void add(Context c, int id, String title, String text, String channel, long at) {
        if (title.trim().isEmpty() && text.trim().isEmpty()) {
            return;
        }
        List<Entry> all = all(c);
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).id == id) {
                all.remove(i);
            }
        }
        Entry e = new Entry();
        e.id = id;
        e.title = title.trim();
        e.text = text.trim();
        e.channel = channel;
        e.at = at;
        all.add(0, e);
        while (all.size() > MOST) {
            all.remove(all.size() - 1);
        }
        save(c, all);
    }

    /** Newest first. */
    public static synchronized List<Entry> all(Context c) {
        List<Entry> out = new ArrayList<Entry>();
        File f = file(c);
        if (!f.isFile()) {
            return out;
        }
        try {
            Object root = MiniJson.parse(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8));
            for (Object o : MiniJson.list(root)) {
                Map<String, Object> m = MiniJson.obj(o);
                Entry e = new Entry();
                e.id = (int) MiniJson.num(m.get("id"), 0);
                e.title = MiniJson.str(m.get("title"), "");
                e.text = MiniJson.str(m.get("text"), "");
                e.channel = MiniJson.str(m.get("channel"), "");
                e.at = (long) MiniJson.num(m.get("at"), 0);
                e.read = Boolean.TRUE.equals(m.get("read"));
                out.add(e);
            }
        } catch (java.io.IOException | RuntimeException e) {
            // a damaged list starts again
        }
        return out;
    }

    public static synchronized int unread(Context c) {
        int n = 0;
        for (Entry e : all(c)) {
            if (!e.read) {
                n++;
            }
        }
        return n;
    }

    public static synchronized void read(Context c, int id) {
        List<Entry> all = all(c);
        for (Entry e : all) {
            if (id == 0 || e.id == id) {
                e.read = true;
            }
        }
        save(c, all);
    }

    /** All read. */
    public static void readAll(Context c) {
        read(c, 0);
    }

    public static synchronized void clear(Context c) {
        save(c, new ArrayList<Entry>());
        OPEN.clear();
    }

    /** What tapping the entry opens (as the notification did), or null when the app has restarted since. */
    public static PendingIntent opens(int id) {
        return OPEN.get(id);
    }

    private static void save(Context c, List<Entry> all) {
        List<Object> out = new ArrayList<Object>();
        for (Entry e : all) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", e.id);
            m.put("title", e.title);
            m.put("text", e.text);
            m.put("channel", e.channel);
            m.put("at", e.at);
            m.put("read", e.read);
            out.add(m);
        }
        try {
            ai.ibiko.learn.SafeFile.write(file(c), MiniJson.write(out));
        } catch (java.io.IOException ignored) {
            // kept next time
        }
        Runnable r = changed;
        if (r != null) {
            r.run();
        }
    }
}
