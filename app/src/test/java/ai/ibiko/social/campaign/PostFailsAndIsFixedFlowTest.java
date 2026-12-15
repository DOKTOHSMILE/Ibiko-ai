package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

/**
 * The plan's flow test "a post fails and is fixed", with no network: a post that can't reach the network waits and is
 * tried again on the 5, 30 and 120 minute ladder, then fails for good with a fix the owner can follow; "Post it again"
 * puts it back with a fresh ladder, and once it goes out the on-time report counts it from its first planned time.
 */
public class PostFailsAndIsFixedFlowTest {
    private static final long MIN = 60_000L;

    @Test
    public void aPostThatCantReachTheNetworkWaitsFailsWithAFixAndGoesOutAgain() {
        long t0 = 1_800_000_000_000L;
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        Campaign.Item it = new Campaign.Item();
        it.id = "p1";
        it.network = "facebook";
        it.at = t0;
        c.items.add(it);
        assertEquals(Campaign.Stage.SCHEDULED, it.stage(c));

        // 1. the network can't be reached: it waits and is tried again, three times
        String why = "Facebook couldn't be reached (UnknownHost)";
        assertTrue(CampaignRunner.passing(why));
        long now = t0;
        for (int i = 0; i < CampaignRunner.LADDER_MS.length; i++) {
            assertTrue("try " + (i + 2) + " is set", CampaignRunner.ladder(it, why, now));
            assertEquals(Campaign.Stage.WAITING, it.stage(c));
            assertEquals(now + CampaignRunner.LADDER_MS[i], it.at);
            now = it.at;
        }
        assertEquals("the first planned time is kept", t0, it.firstAt);

        // 2. the last try fails too: it fails for good, and the fix says what to do
        assertFalse("no fourth wait", CampaignRunner.ladder(it, why, now));
        it.state = Campaign.State.FAILED;
        it.result = why;
        assertEquals(Campaign.Stage.FAILED, it.stage(c));
        assertTrue(Fix.hint(why), Fix.hint(why).contains("Post it again"));

        // 3. the owner taps Post it again: back in the queue, with a fresh ladder
        long tapped = now + 60 * MIN;
        CampaignRunner.again(it, tapped);
        assertEquals(Campaign.State.PLANNED, it.state);
        assertEquals(Campaign.Stage.SCHEDULED, it.stage(c));
        assertEquals("", it.result);
        assertEquals(0, it.tries);
        assertEquals(tapped, it.at);
        assertFalse("a failed post isn't a repost", it.repost);
        assertTrue("its retries start over", CampaignRunner.ladder(it, why, tapped));
        it.at = tapped;
        it.tries = 0;
        it.result = "";

        // 4. it goes out; the on-time report counts it, late, from its first planned time
        it.state = Campaign.State.POSTED;
        it.postedAt = tapped + 2 * MIN;
        OnTime o = OnTime.of(Arrays.asList(c), t0 - MIN, tapped + 10 * MIN);
        assertEquals(1, o.due);
        assertEquals(1, o.posted);
        assertEquals(0, o.failed);
        assertEquals((it.postedAt - t0) / MIN, o.worstLate);
    }

    @Test
    public void postingAPostedOneAgainIsTheOwnersChoice() {
        Campaign.Item it = new Campaign.Item();
        it.state = Campaign.State.POSTED;
        it.at = 1000;
        it.checked = 1;
        CampaignRunner.again(it, 5000);
        assertTrue(it.repost);
        assertEquals(CampaignRunner.AGAIN_NOTE, it.result);
        assertEquals(0, it.checked);
        assertEquals(5000, it.at);
    }
}
