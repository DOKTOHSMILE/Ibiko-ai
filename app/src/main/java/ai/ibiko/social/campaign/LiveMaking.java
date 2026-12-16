package ai.ibiko.social.campaign;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What is being made right now, post by post, so the screens can show it happening: the step it is on ("Designing scene
 * 2 of 5"), how far along it is, and the latest frame drawn (a small picture of the video as it builds). The makers
 * write it as they go; the screens read it a few times a second. Kept only while it is being made.
 */
public final class LiveMaking {
    /** One post's making. */
    public static final class State {
        public final String item;
        /** "video" or "picture". */
        public final String kind;
        public final long started;
        /** The step it is on, in words. */
        public volatile String stage = "Getting ready";
        /** How far along, 0 to 1; below 0 while it can't be told (a picture from the AI picture model). */
        public volatile float done = -1f;
        /** The latest frame drawn (an android.graphics.Bitmap), or null before the first. */
        public volatile Object preview;
        /** Finished: true once made, with {@link #ok} saying whether it worked. */
        public volatile boolean finished, ok;

        State(String item, String kind, long started) {
            this.item = item;
            this.kind = kind;
            this.started = started;
        }
    }

    private static final Map<String, State> NOW = new ConcurrentHashMap<String, State>();
    /** The making on this thread, for makers deep down (the video studio) to report to. */
    private static final ThreadLocal<State> CURRENT = new ThreadLocal<State>();

    private LiveMaking() {
    }

    /** The post's making now, or null when nothing is being made for it (finished ones stay a moment for the screen). */
    public static State of(String item) {
        return item == null ? null : NOW.get(item);
    }

    /** Starts the post's making on this thread. */
    public static State begin(String item, String kind) {
        State s = new State(item, kind, System.currentTimeMillis());
        NOW.put(item, s);
        CURRENT.set(s);
        return s;
    }

    /** Ends it: the screens see it finished, then it is forgotten a few seconds later. */
    public static void end(final State s, boolean ok) {
        if (s == null) {
            return;
        }
        s.ok = ok;
        s.done = ok ? 1f : s.done;
        s.stage = ok ? ("video".equals(s.kind) ? "Your video is ready" : "Your picture is ready")
                : ("video".equals(s.kind) ? "The video couldn't be made" : "The picture couldn't be made");
        s.finished = true;
        if (CURRENT.get() == s) {
            CURRENT.remove();
        }
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(8_000);
            } catch (InterruptedException ignored) {
                // forgotten now
            }
            NOW.remove(s.item, s);
        }, "ibiko-live-forget");
        t.setDaemon(true);
        t.start();
    }

    /** The making on this thread, or null. */
    static State current() {
        return CURRENT.get();
    }

    /** The step this thread's making is on (nothing when nothing is being made here). */
    static void stage(String words) {
        State s = CURRENT.get();
        if (s != null) {
            s.stage = words;
        }
    }

    /** How far along this thread's making is, between {@code from} and {@code to} of the whole by {@code part} (0 to 1). */
    static void progress(float from, float to, float part) {
        State s = CURRENT.get();
        if (s != null) {
            s.done = Math.max(s.done, from + (to - from) * Math.max(0f, Math.min(1f, part)));
        }
    }

    /** The latest frame of this thread's making. */
    static void preview(Object bitmap) {
        State s = CURRENT.get();
        if (s != null && bitmap != null) {
            s.preview = bitmap;
        }
    }

    /** "42%" (nothing below 0: it can't be told). */
    public static String percent(float done) {
        return done < 0 ? "" : Math.round(Math.max(0f, Math.min(1f, done)) * 100) + "%";
    }

    /** The time so far as a clock: "0:07", "1:23". */
    public static String elapsed(long ms) {
        long s = Math.max(0, ms / 1000);
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    /** About how long is left ("about 40 seconds left"), from the time so far and how far along it is; "" when unknown. */
    public static String left(long ms, float done) {
        if (done < 0.08f || done >= 1f || ms < 3_000) {
            return "";
        }
        long rest = Math.round(ms * (1 - done) / done / 1000.0);
        if (rest < 5) {
            return "almost done";
        }
        if (rest < 60) {
            return "about " + (rest < 15 ? rest : Math.round(rest / 5.0) * 5) + " seconds left";
        }
        long m = Math.round(rest / 60.0);
        return "about " + m + (m == 1 ? " minute left" : " minutes left");
    }

    /** Tips shown in turns while it is made: practical marketing advice, no promises. */
    public static final String[] TIPS = {
        "Tip: put the price in the post. People ask less and decide faster.",
        "Tip: one clear photo of the real product beats a busy picture.",
        "Tip: answer WhatsApp messages quickly; the first reply often wins the sale.",
        "Tip: post at the times your customers are on their phones: early morning and evening.",
        "Tip: short videos keep people watching; the first two seconds matter most.",
        "Tip: tell people exactly what to do: \"Call or WhatsApp to order\".",
        "Tip: post the same offer in a few different ways and keep the one that gets replies.",
        "Tip: a happy customer's words are worth more than any slogan. Ask them for a review.",
        "Tip: keep your phone number the same on every post so people remember it.",
        "Tip: show the product being used, not just sitting still.",
    };

    /** The tip for {@code seconds} into the wait: a new one every 5 seconds, starting from one picked by the post. */
    public static String tip(String item, long seconds) {
        int start = Math.abs((item == null ? 0 : item.hashCode()) % TIPS.length);
        return TIPS[(int) ((start + seconds / 5) % TIPS.length)];
    }
}
