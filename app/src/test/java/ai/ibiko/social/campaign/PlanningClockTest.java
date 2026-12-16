package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The planning card's clock: the time so far while it plans, how long it took once done. */
public class PlanningClockTest {
    @Test
    public void theClockRunsThenStops() throws Exception {
        assertEquals(-1, CampaignDraft.took("never-planned", System.currentTimeMillis()));
        CampaignDraft.started("clock-1");
        long now = System.currentTimeMillis();
        assertTrue(CampaignDraft.took("clock-1", now + 5_000) >= 5_000);
        CampaignDraft.finished(null, "clock-1");
        long took = CampaignDraft.took("clock-1", now + 60_000);
        assertTrue("stopped when it finished: " + took, took < 5_000);
    }
}
