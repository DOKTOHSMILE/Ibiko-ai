package ai.ibiko.ibiko1;

/**
 * Ibiko v1's endpoint: the one door the app talks to the model through, as it does with an API model or the offline
 * engine. It runs inside the app (no network port is opened), at {@link #ADDRESS}; a message goes in with
 * {@link #chat}, and the answer comes back through the {@link Ibiko1.Host} the app plugged in: steps while it
 * thinks, then text, or a function code for the app to carry out.
 */
public final class Endpoint {
    /** The model's address inside the app, shown where a model's endpoint is shown. */
    public static final String ADDRESS = "ibiko://ibiko1/v1/chat";
    public static final String MODEL = "ibiko-1-0.1";

    private final Ibiko1 model;

    Endpoint(Ibiko1 model) {
        this.model = model;
    }

    /**
     * Where answers are worked out: one thread of their own, in order, never the screen's. Reading a message searches
     * hundreds of thousands of taught answers and may wait on the sentence encoder; on the screen's thread that froze the
     * app (0.99.747: "not responding" after Send). Its steps and reply reach the screen through the host.
     */
    private static final java.util.concurrent.ExecutorService WORK = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ibiko1-answer");
        t.setDaemon(true);
        return t;
    });
    /** Told when an answer is still being worked out after {@link #SLOW_MS}: the answer thread, to report where it is. */
    public static volatile java.util.function.BiConsumer<Thread, Long> slow;
    static final long SLOW_MS = 120_000;
    private static final java.util.concurrent.ScheduledExecutorService WATCH = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ibiko1-answer-watch");
        t.setDaemon(true);
        return t;
    });
    private static final java.util.concurrent.atomic.AtomicLong ASKED = new java.util.concurrent.atomic.AtomicLong();
    private static volatile long done;
    private static volatile Thread answering;

    /** Off for tests that check the answer right after asking. */
    public static volatile boolean inBackground = true;

    /** One user message for the model to answer. */
    public void chat(final String message) {
        model.queued(); // Stop shows at once, while it is worked out
        final long id = ASKED.incrementAndGet();
        Runnable work = () -> {
            answering = Thread.currentThread();
            try {
                model.answer(message);
            } catch (RuntimeException | LinkageError e) {
                // one broken formula (a pattern Android can't compile, say) answers that it broke; it never closes the app
                model.broke(e);
            } catch (OutOfMemoryError e) {
                model.broke(new IllegalStateException("not enough memory for this question"));
            } finally {
                done = Math.max(done, id);
            }
        };
        // a message still being read after two minutes (0.99.764 waited minutes behind a store being read): where the
        // answer thread is goes into a report, so the cause is found, not guessed
        WATCH.schedule(() -> {
            java.util.function.BiConsumer<Thread, Long> s = slow;
            Thread t = answering;
            if (s != null && t != null && done < id && model.isThinking()) {
                try {
                    s.accept(t, SLOW_MS);
                } catch (RuntimeException ignored) {
                    // the report never troubles the answer
                }
            }
        }, SLOW_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        if (inBackground) {
            WORK.execute(work);
        } else {
            work.run();
        }
    }

    /** The pilot marked an answer right or wrong. */
    public void feedback(String question, String answer, boolean right) {
        model.rate(question, answer, right);
    }
}
