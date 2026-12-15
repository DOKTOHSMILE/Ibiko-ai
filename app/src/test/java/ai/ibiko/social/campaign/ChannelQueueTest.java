package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

/** Each network's queue: its next posts, in time order, and how much of today's daily limit is used. */
public class ChannelQueueTest {
    private static final TimeZone LAGOS = TimeZone.getTimeZone("Africa/Lagos");
    private static final long HOUR = 3600_000L;

    private static Campaign.Item item(String network, long at, Campaign.State state) {
        Campaign.Item it = new Campaign.Item();
        it.id = network + at;
        it.network = network;
        it.account = network + "-1";
        it.at = at;
        it.state = state;
        it.text = "Leather sandals, ₦15,000";
        if (state == Campaign.State.POSTED) {
            it.postedAt = at;
        }
        return it;
    }

    @Test
    public void linesUpEachNetworkAndCountsToday() {
        long noon = ChannelQueue.dayStart(1_800_000_000_000L, LAGOS) + 12 * HOUR;
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        c.items.add(item("facebook", noon - 3 * HOUR, Campaign.State.POSTED));
        c.items.add(item("facebook", noon + 30 * HOUR, Campaign.State.PLANNED));
        c.items.add(item("facebook", noon + 2 * HOUR, Campaign.State.PLANNED));
        c.items.add(item("facebook", noon + 60 * HOUR, Campaign.State.PLANNED));
        c.items.add(item("facebook", noon + 90 * HOUR, Campaign.State.PLANNED));
        c.items.add(item("instagram", noon + HOUR, Campaign.State.PLANNED));
        c.items.add(item("instagram", noon - HOUR, Campaign.State.FAILED));
        c.items.add(item("x", noon + HOUR, Campaign.State.SKIPPED));
        Campaign stopped = new Campaign();
        stopped.status = Campaign.Status.DRAFT;
        stopped.items.add(item("tiktok", noon + HOUR, Campaign.State.PLANNED));

        List<ChannelQueue.Lane> lanes = ChannelQueue.of(Arrays.asList(c, stopped), noon, LAGOS, 3);
        assertEquals("only running campaigns, skipped posts left out", 2, lanes.size());
        ChannelQueue.Lane fb = lanes.get(0);
        assertEquals("facebook", fb.network);
        assertEquals(4, fb.waiting);
        assertEquals(3, fb.next.size());
        assertEquals("soonest first", noon + 2 * HOUR, fb.next.get(0).at);
        assertEquals(noon + 30 * HOUR, fb.next.get(1).at);
        assertEquals("one out this morning, one due this afternoon", 2, fb.today);
        assertEquals(CampaignPlanner.MOST_PER_DAY, fb.limit);
        assertFalse(fb.full());
        assertEquals("2 of 10 today", fb.todayLine());
        ChannelQueue.Lane ig = lanes.get(1);
        assertEquals("a failed post doesn't count against the limit", 1, ig.today);
    }

    @Test
    public void saysWhenTodaysLimitIsReached() {
        long noon = ChannelQueue.dayStart(1_800_000_000_000L, LAGOS) + 12 * HOUR;
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        for (int i = 0; i < CampaignPlanner.MOST_PER_DAY; i++) {
            c.items.add(item("facebook", noon - 11 * HOUR + i * HOUR, Campaign.State.POSTED));
        }
        ChannelQueue.Lane fb = ChannelQueue.of(Arrays.asList(c), noon, LAGOS, 3).get(0);
        assertTrue(fb.full());
        assertTrue(fb.todayLine(), fb.todayLine().endsWith("today's limit is reached; more wait for tomorrow."));
    }
}
