package ai.ibiko;

import android.content.Context;
import android.os.Debug;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the app's memory looked like in the minutes before it ended: once a minute a line (Java heap, native heap,
 * graphics, total, threads, and the busiest threads by name) is kept in a small file, the last {@link #KEEP}. A report
 * of a freeze or a kill, written after the process is gone, carries these lines, so it says what was filling the
 * memory, not what the next start uses. Its own low-priority thread; reading the counts takes a few milliseconds.
 */
public final class MemoryTrail {
    static final int KEEP = 12;
    static final long EVERY_MS = 60_000L;
    private static volatile boolean started;

    private MemoryTrail() {
    }

    static File file(Context c) {
        return new File(c.getFilesDir(), "memory-trail.txt");
    }

    public static synchronized void start(final Context app) {
        if (started) {
            return;
        }
        started = true;
        final File f = file(app);
        // the last run's lines are what a report of how it ended needs: kept aside before this run writes its own
        File last = new File(app.getFilesDir(), "memory-trail-last.txt");
        if (f.isFile()) {
            last.delete();
            f.renameTo(last);
        }
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    add(f, line(System.currentTimeMillis()));
                } catch (RuntimeException | java.io.IOException ignored) {
                    // a missed minute is fine
                }
                try {
                    Thread.sleep(EVERY_MS);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "ibiko-memory-trail");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** One minute's line. */
    static String line(long now) {
        Runtime rt = Runtime.getRuntime();
        Debug.MemoryInfo mi = new Debug.MemoryInfo();
        Debug.getMemoryInfo(mi);
        StringBuilder b = new StringBuilder();
        b.append(new java.text.SimpleDateFormat("HH:mm", Locale.US).format(new java.util.Date(now)))
                .append("  java ").append((rt.totalMemory() - rt.freeMemory()) >> 20).append("/").append(rt.maxMemory() >> 20).append(" MB")
                .append(", native ").append(Debug.getNativeHeapAllocatedSize() >> 20).append(" MB")
                .append(", graphics ").append(kb(mi, "summary.graphics") >> 10).append(" MB")
                .append(", code ").append(kb(mi, "summary.code") >> 10).append(" MB")
                .append(", total ").append(mi.getTotalPss() >> 10).append(" MB")
                .append(", threads ").append(Thread.activeCount());
        String busy = threads();
        if (!busy.isEmpty()) {
            b.append("  [").append(busy).append("]");
        }
        return b.toString();
    }

    private static int kb(Debug.MemoryInfo mi, String key) {
        try {
            return Integer.parseInt(mi.getMemoryStat(key));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** The app's own working threads by name (the names say which part is running): "ibiko-campaign-work ×1". */
    static String threads() {
        java.util.Map<String, Integer> n = new java.util.TreeMap<String, Integer>();
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            String name = t.getName();
            if (name.startsWith("ibiko-") && !name.equals("ibiko-memory-trail") && !name.equals("ibiko-main-watch")) {
                n.merge(name, 1, Integer::sum);
            }
        }
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : n.entrySet()) {
            b.append(b.length() == 0 ? "" : ", ").append(e.getKey()).append(e.getValue() > 1 ? " ×" + e.getValue() : "");
        }
        return b.toString();
    }

    static synchronized void add(File f, String line) throws java.io.IOException {
        List<String> lines = f.isFile() ? new ArrayList<String>(Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) : new ArrayList<String>();
        lines.add(line);
        while (lines.size() > KEEP) {
            lines.remove(0);
        }
        Files.write(f.toPath(), (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    /** The last run's memory, minute by minute, for a report of how it ended; "" when none was kept. */
    public static String lastRun(Context c) {
        File last = new File(c.getFilesDir(), "memory-trail-last.txt");
        try {
            return last.isFile() ? new String(Files.readAllBytes(last.toPath()), StandardCharsets.UTF_8).trim() : "";
        } catch (java.io.IOException e) {
            return "";
        }
    }

    /** This run's memory so far (for a report written while the app is still running). */
    public static String thisRun(Context c) {
        try {
            File f = file(c);
            return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim() : "";
        } catch (java.io.IOException e) {
            return "";
        }
    }
}
