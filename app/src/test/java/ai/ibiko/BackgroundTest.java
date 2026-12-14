package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class BackgroundTest {
    @Test
    public void jobsRunNamedAndWorkersAreReused() throws Exception {
        final CountDownLatch one = new CountDownLatch(1);
        final String[] name = new String[1];
        Background.job(() -> {
            name[0] = Thread.currentThread().getName();
            one.countDown();
        }, "ibiko-test").start();
        assertTrue(one.await(5, TimeUnit.SECONDS));
        assertEquals("ibiko-test", name[0]);
        final AtomicInteger done = new AtomicInteger();
        for (int round = 0; round < 20; round++) {
            final CountDownLatch l = new CountDownLatch(1);
            Background.run("ibiko-test", () -> {
                done.incrementAndGet();
                l.countDown();
            });
            assertTrue(l.await(5, TimeUnit.SECONDS));
            Thread.sleep(20); // the worker goes back to idle
        }
        assertEquals(20, done.get());
        assertTrue("one after another reuse a worker: " + Background.workers(), Background.workers() <= 3);
    }

    @Test
    public void jobsThatWaitOnEachOtherNeverStall() throws Exception {
        final CountDownLatch gate = new CountDownLatch(1), out = new CountDownLatch(50);
        for (int i = 0; i < 50; i++) {
            Background.run("wait", () -> {
                try {
                    gate.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    // ends
                }
                out.countDown();
            });
        }
        Background.run("open", gate::countDown); // a worker is there even with fifty busy
        assertTrue(out.await(10, TimeUnit.SECONDS));
    }

    @Test
    public void aFailedJobLeavesTheWorkersUsable() throws Exception {
        Background.run("boom", () -> {
            throw new IllegalStateException("test");
        });
        final CountDownLatch l = new CountDownLatch(1);
        Background.run("after", l::countDown);
        assertTrue(l.await(5, TimeUnit.SECONDS));
    }
}
