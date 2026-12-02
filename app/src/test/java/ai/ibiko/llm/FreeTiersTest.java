package ai.ibiko.llm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Pooling free tiers: how long a provider rests when its limit runs out, the free presets, and the per-provider tally. */
public class FreeTiersTest {
    private static final long NOW = 1_796_112_600_000L; // a fixed moment

    @Test
    public void aDailyQuotaRestsUntilMidnightUtc() {
        long until = LocalModel.restUntil("HTTP (429): Rate limit reached for model on tokens per day (TPD): Limit 100000", NOW);
        long day = 86_400_000L;
        assertEquals((NOW / day + 1) * day + 60_000L, until);
        assertEquals(until, LocalModel.restUntil("You exceeded your current quota, please check your plan", NOW));
    }

    @Test
    public void aProviderThatSaysWhenRestsExactlyThatLong() {
        assertEquals(NOW + 433_500L, LocalModel.restUntil("(429) Please try again in 7m12.5s.", NOW));
        assertEquals(NOW + 31_000L, LocalModel.restUntil("Too many requests: retry after 30 seconds", NOW));
    }

    @Test
    public void otherFailuresRestBriefly() {
        assertEquals(NOW + LocalModel.REST_LONG_MS, LocalModel.restUntil("(429) too many requests", NOW));
        assertEquals(NOW + LocalModel.REST_MS, LocalModel.restUntil("the connection was reset", NOW));
    }

    @Test
    public void theFreeTiersArePresets() {
        int free = 0;
        for (Providers p : Providers.values()) {
            if (p.free) {
                free++;
                assertTrue(p.name(), p.address.startsWith("https://") && !p.model.isEmpty());
            }
        }
        assertTrue("free tiers: " + free, free >= 7);
        assertTrue(Providers.GROQ.free && Providers.CEREBRAS.free && Providers.NVIDIA.free && Providers.GITHUB.free);
        assertTrue(!Providers.ANTHROPIC.free);
    }

    @Test
    public void eachProvidersShareIsKeptAcrossARestart() {
        UsageLog log = new UsageLog();
        long now = System.currentTimeMillis();
        log.providerUsed("Groq", 1000, 200, now);
        log.providerFailed("Gemini", now);
        log.providerSwitchedTo("Groq", now);
        UsageLog back = new UsageLog();
        back.restore(log.save(), now);
        java.util.Map<String, long[]> p = back.providersToday(now);
        assertEquals(1, p.get("Groq")[0]);
        assertEquals(1000, p.get("Groq")[1]);
        assertEquals(1, p.get("Groq")[4]);
        assertEquals(1, p.get("Gemini")[3]);
    }
}
