package ai.ibiko;

import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * One shared set of worker threads for the app's one-off background jobs (a network call, a file saved, a page read),
 * in place of a new thread per job. An idle worker is reused and ends after half a minute with nothing to do, so a busy
 * minute doesn't leave dozens of threads behind. A job never waits for another job's worker: there is always a worker
 * for it (as a new thread was), only fewer are made.
 */
public final class Background {
    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(0, Integer.MAX_VALUE, 30, TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>(), r -> {
                Thread t = new Thread(r, "ibiko-worker");
                t.setDaemon(true);
                return t;
            });

    /** A job, started with {@link #start()} as a thread would be. */
    public static final class Job {
        private final Runnable work;
        private final String name;

        Job(Runnable work, String name) {
            this.work = work;
            this.name = name;
        }

        public void start() {
            run(name, work);
        }
    }

    private Background() {
    }

    /** As {@code new Thread(work)}: call {@link Job#start()}. */
    public static Job job(Runnable work) {
        return new Job(work, "ibiko-job");
    }

    /** As {@code new Thread(work, name)}: call {@link Job#start()}. */
    public static Job job(Runnable work, String name) {
        return new Job(work, name);
    }

    /** Runs the job on a shared worker, named for it while it runs (as a thread of its own would be). */
    public static void run(final String name, final Runnable work) {
        POOL.execute(() -> {
            Thread me = Thread.currentThread();
            String was = me.getName();
            me.setName(name == null ? "ibiko-job" : name);
            try {
                work.run();
            } catch (RuntimeException | Error e) {
                Thread.UncaughtExceptionHandler h = Thread.getDefaultUncaughtExceptionHandler();
                if (h != null && e instanceof Error) {
                    h.uncaughtException(me, e); // as a thread of its own would have
                }
                if (!(e instanceof Error)) {
                    e.printStackTrace(); // in the log; the app goes on (a job's crash no longer closes it)
                }
            } finally {
                me.setName(was);
                Thread.interrupted(); // a job's interrupt doesn't follow the worker to the next job
            }
        });
    }

    /** Workers alive now (for tests and the diagnostics screen). */
    public static int workers() {
        return POOL.getPoolSize();
    }
}
