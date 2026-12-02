package ai.ibiko;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/**
 * Watches the screen's thread so a freeze is never silent again (0.99.747 went "not responding" after Send): every
 * second it asks that thread to answer; when it hasn't within {@link #BLOCKED_MS} (half of Android's five seconds), it
 * writes what that thread was doing to Download/Ibiko (ibiko-slow-….txt): the code that must move to the background.
 * At most {@link #MOST_REPORTS} a run, one per place. Its own thread; nothing on the screen's.
 */
public final class MainThreadWatch {
    static final long BLOCKED_MS = 2500;
    static final int MOST_REPORTS = 3;

    private MainThreadWatch() {
    }

    private static volatile boolean started;

    public static synchronized void start(final Context app) {
        if (started) {
            return;
        }
        started = true;
        final Handler main = new Handler(Looper.getMainLooper());
        final long[] answered = {System.currentTimeMillis()};
        Thread t = new Thread(() -> {
            java.util.Set<String> told = new java.util.HashSet<String>();
            long asked = 0;
            while (told.size() < MOST_REPORTS) {
                long now = System.currentTimeMillis();
                if (asked == 0 || answered[0] >= asked) {
                    asked = now;
                    main.post(() -> answered[0] = System.currentTimeMillis());
                } else if (blocked(asked, answered[0], now)) {
                    StackTraceElement[] st = Looper.getMainLooper().getThread().getStackTrace();
                    String place = place(st);
                    if (told.add(place)) {
                        report(app, now - asked, st);
                    }
                    asked = 0; // asked afresh once it answers
                    while (answered[0] < now && System.currentTimeMillis() - now < 30_000) {
                        sleep(200);
                    }
                }
                sleep(1000);
            }
        }, "ibiko-main-watch");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Whether the screen's thread, asked at {@code asked} and last answering at {@code answered}, is blocked now. */
    static boolean blocked(long asked, long answered, long now) {
        return answered < asked && now - asked >= BLOCKED_MS;
    }

    /** The first frame of the app's own code: where the blocking work is. */
    static String place(StackTraceElement[] st) {
        for (StackTraceElement e : st) {
            if (e.getClassName().startsWith("ai.ibiko.")) {
                return e.getClassName() + "." + e.getMethodName();
            }
        }
        return st.length > 0 ? st[0].toString() : "?";
    }

    /** Ibiko v1's answer thread still working after {@code ms}: where it is, in Download/Ibiko (ibiko-slow-….txt). */
    public static void reportAnswer(Context app, Thread answering, long ms) {
        StackTraceElement[] st = answering.getStackTrace();
        StringBuilder trace = new StringBuilder();
        for (StackTraceElement e : st) {
            trace.append("\tat ").append(e).append('\n');
        }
        try {
            String text = CrashLog.report(app, "Ibiko v1 was still working out an answer after " + ms / 1000 + " s. Its thread was here:",
                    trace.toString(), null);
            CrashLog.toDownloads(app, "ibiko-slow-" + CrashLog.stamp(System.currentTimeMillis()) + ".txt", text);
        } catch (RuntimeException ignored) {
            // the watch never troubles the app
        }
    }

    private static void report(Context app, long ms, StackTraceElement[] st) {
        StringBuilder trace = new StringBuilder();
        for (StackTraceElement e : st) {
            trace.append("\tat ").append(e).append('\n');
        }
        try {
            String text = CrashLog.report(app, "The screen's thread was blocked for " + ms + " ms (Android says \"not responding\" at 5000):"
                    + " this work belongs in the background.", trace.toString(), null);
            CrashLog.toDownloads(app, "ibiko-slow-" + CrashLog.stamp(System.currentTimeMillis()) + ".txt", text);
        } catch (RuntimeException ignored) {
            // the watch never troubles the app
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
