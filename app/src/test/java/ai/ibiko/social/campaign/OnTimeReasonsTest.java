package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

/** Results shows posts planned against published, the typical delay, and why posts failed, counted on the phone. */
public class OnTimeReasonsTest {
    private static Campaign.Item item(Campaign.State state, long at, long postedAt, String why) {
        Campaign.Item it = new Campaign.Item();
        it.state = state;
        it.at = at;
        it.postedAt = postedAt;
        it.result = why;
        return it;
    }

    @Test
    public void failuresAreCountedByReasonMostFirst() {
        long t = 1_000_000_000_000L, min = 60_000L;
        Campaign c = new Campaign();
        c.items.addAll(Arrays.asList(
                item(Campaign.State.POSTED, t, t + 2 * min, ""),
                item(Campaign.State.POSTED, t + 10 * min, t + 30 * min, ""),
                item(Campaign.State.FAILED, t, 0, "Facebook said: Error validating access token: Session has expired"),
                item(Campaign.State.FAILED, t, 0, "X said 401 Unauthorized"),
                item(Campaign.State.FAILED, t, 0, "Couldn't connect: the internet is off"),
                item(Campaign.State.PLANNED, t + 99_000 * min, 0, "")));
        OnTime o = OnTime.of(Arrays.asList(c), t - min, t + 60 * min);
        assertEquals(5, o.due);
        assertEquals(2, o.posted);
        assertEquals(40, o.percent());
        assertEquals("Sign-in or token 2, No internet 1", o.failures());
        assertEquals(20, o.worstLate);
    }

    @Test
    public void reasonsAreShortKinds() {
        assertEquals("Missing permission", OnTime.reason("Facebook said: requires pages_manage_posts permission"));
        assertEquals("Picture", OnTime.reason("The picture isn't on the phone any more"));
        assertEquals("Left to share by hand", OnTime.reason("Instagram: handed to you to share"));
        assertEquals("Unknown", OnTime.reason(""));
        assertEquals("Other", OnTime.reason("Something odd"));
    }
}
