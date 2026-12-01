package ai.ibiko.llm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The Usage and Workload numbers, as the pilot's screenshots showed them wrong. */
public class UsageNumbersTest {
    @Test
    public void speedIsTheWritingAloneNotTheWaitBeforeIt() {
        // 2,000 tokens read for 76 s, then 8 tokens written in 2 s: 4 tokens a second, not 0.1
        UsageLog.Call c = new UsageLog.Call("On this device: Qwen3 0.6B", 4096, 1900, 36, 100, 8, false, 2000, 1000, 76_000);
        assertEquals(4.0f, c.speed(), 0.01f);
        assertEquals(76_000, c.firstMs);
    }

    @Test
    public void theWaitIsKeptAcrossARestartAndOlderSavesStillRead() {
        UsageLog log = new UsageLog();
        long now = System.currentTimeMillis();
        log.record(new UsageLog.Call("API: Custom gateway (gpt-5-mini)", 128000, 500, 20, 30, 200, true, 4000, now, 1500));
        UsageLog back = new UsageLog();
        back.restore(log.save(), now);
        assertEquals(1500, back.last().firstMs);
        String older = log.save().replaceAll("\t1500$", "");
        UsageLog old = new UsageLog();
        old.restore(older, now);
        assertNotNull(old.last());
        assertEquals(0, old.last().firstMs);
    }

    @Test
    public void ibikoAskingTheApiCountsAsARequestWithoutReplacingTheLastReply() {
        UsageLog log = new UsageLog();
        long now = System.currentTimeMillis();
        log.record(new UsageLog.Call("On this device: Qwen3 0.6B", 4096, 100, 0, 10, 20, false, 1000, now));
        log.recordSide(300, 50, 1000, now);
        assertEquals(2, log.callsToday(now));
        assertEquals(410, log.inToday(now));
        assertEquals(70, log.outToday(now));
        assertTrue(log.last().brain.contains("Qwen3"));
    }

    @Test
    public void ibikoV1sAnswersAddUp() {
        UsageLog log = new UsageLog();
        long now = System.currentTimeMillis();
        log.recordOwn(UsageLog.Own.MEMORY, now);
        log.recordOwn(UsageLog.Own.RESEARCH, now);
        log.recordOwn(UsageLog.Own.OTHER, now);
        log.recordOwn(UsageLog.Own.OTHER, now);
        assertEquals(4, log.ownToday(now));
        assertEquals(log.ownToday(now), log.ownMemoryToday(now) + log.ownResearchToday(now) + log.ownOtherToday(now));
    }

    @Test
    public void aContextFromAnotherModelIsSaidToBe() {
        long now = System.currentTimeMillis();
        UsageLog.Call c = new UsageLog.Call("On this device: Qwen3 0.6B", 4096, 1900, 36, 100, 8, false, 2000, now - 8 * 3_600_000L);
        String note = ai.ibiko.chat.ui.WorkloadSheetAccess.stale(c, "gpt-5-mini", now);
        assertNotNull(note);
        assertTrue(note, note.contains("gpt-5-mini hasn't answered since"));
        assertNull(ai.ibiko.chat.ui.WorkloadSheetAccess.stale(c, "Qwen3 0.6B", now));
    }
}
