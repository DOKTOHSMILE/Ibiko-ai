package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import ai.ibiko.social.ApiPoster;
import org.junit.Test;

public class StagesAndKeysTest {
    @Test
    public void aPostsStageFollowsItsStateNoteAndCampaign() {
        Campaign c = new Campaign();
        Campaign.Item it = new Campaign.Item();
        c.status = Campaign.Status.DRAFT;
        assertEquals(Campaign.Stage.DRAFT, it.stage(c));
        c.status = Campaign.Status.PAUSED;
        assertEquals(Campaign.Stage.APPROVED, it.stage(c));
        c.status = Campaign.Status.ACTIVE;
        assertEquals(Campaign.Stage.SCHEDULED, it.stage(c));
        it.result = "waiting: try 2 of 4 in 30 minutes (time-out)";
        assertEquals(Campaign.Stage.WAITING, it.stage(c));
        it.state = Campaign.State.FAILED;
        assertEquals(Campaign.Stage.FAILED, it.stage(c));
        it.state = Campaign.State.POSTED;
        assertEquals("Posted", it.stage(c).shown);
        // a saved post, read back, has the same stage: nothing to migrate
        Campaign.Item back = Campaign.Item.of(it.json());
        assertEquals(Campaign.Stage.POSTED, back.stage(c));
    }

    @Test
    public void theKeyIsWarnedAboutAWeekAhead() throws Exception {
        long now = 1_800_000_000_000L;
        ApiPoster.Health fine = health("200", "{\"data\":{\"is_valid\":true,\"expires_at\":0}}");
        assertNull(KeyWatch.warning(fine, now));
        long in3 = (now + 3 * KeyWatch.DAY_MS) / 1000;
        String soon = KeyWatch.warning(health("200", "{\"data\":{\"is_valid\":true,\"expires_at\":" + in3 + "}}"), now);
        assertTrue(soon, soon.contains("in 3 days"));
        long in30 = (now + 30 * KeyWatch.DAY_MS) / 1000;
        assertNull(KeyWatch.warning(health("200", "{\"data\":{\"is_valid\":true,\"expires_at\":" + in30 + "}}"), now));
        String dead = KeyWatch.warning(health("400",
                "{\"error\":{\"message\":\"Error validating access token: Session has expired\",\"code\":190}}"), now);
        assertTrue(dead, dead.contains("no longer works"));
        assertNull("not reachable: nothing certain", KeyWatch.warning(health("500", "{}"), now));
    }

    private static ApiPoster.Health health(String code, String body) throws Exception {
        java.lang.reflect.Method m = ApiPoster.class.getDeclaredMethod("health", String.class, String.class);
        m.setAccessible(true);
        return (ApiPoster.Health) m.invoke(null, code, body);
    }
}
