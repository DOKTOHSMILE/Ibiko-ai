package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Once a day: what went out, what was skipped and why, leads, and tomorrow's posts. */
@RunWith(RobolectricTestRunner.class)
public class DigestTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    @Test
    public void theDaySummedUp() {
        long now = 1_800_000_000_000L - 1_800_000_000_000L % 86_400_000L + 20 * 3_600_000L; // 8 pm
        Campaign c = new Campaign();
        c.id = "d1";
        c.name = "Cakes week";
        c.status = Campaign.Status.ACTIVE;
        c.items.add(item("a", "facebook", Campaign.State.POSTED, now - 10 * 3_600_000L, ""));
        c.items.add(item("b", "linkedin", Campaign.State.SKIPPED, now - 9 * 3_600_000L, "Skipped: not signed in to LinkedIn"));
        c.items.add(item("c", "x", Campaign.State.PLANNED, now + 13 * 3_600_000L, ""));
        c.items.add(item("old", "x", Campaign.State.POSTED, now - 3 * 86_400_000L, ""));
        Lead l = new Lead();
        l.at = now - 3_600_000L;
        String d = Digest.compose(Arrays.asList(c), Arrays.asList(l), null, now, UTC);
        assertTrue(d, d.startsWith("Your day in marketing"));
        assertTrue(d, d.contains("1 post went out, 1 skipped"));
        assertTrue("why it was skipped: " + d, d.contains("LinkedIn") && d.contains("not signed in to LinkedIn"));
        assertTrue(d, d.contains("Leads: 1 new today, 1 waiting for you"));
        assertTrue("tomorrow's post: " + d, d.contains("Going out tomorrow:") && d.contains("X · Cakes week: Post c"));
        assertEquals("a quiet day says nothing", "", Digest.compose(new ArrayList<Campaign>(), new ArrayList<Lead>(), null, now, UTC));
        assertEquals("8 pm, tomorrow if it's past", now + 86_400_000L, Digest.next(now, UTC));
        assertEquals(now, Digest.next(now - 3_600_000L, UTC));
    }

    @Test
    public void askedForInChatAndTurnedOff() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        String off = CampaignCommand.run(app, "stop the daily summary", (s, p, t) -> "{\"do\":\"digest\"}");
        assertTrue(off, off.contains("off"));
        assertTrue(app.getSharedPreferences(Digest.PREFS, Context.MODE_PRIVATE).getBoolean(Digest.OFF, false));
        String on = CampaignCommand.run(app, "turn on the daily summary", (s, p, t) -> "{\"do\":\"digest\"}");
        assertTrue(on, on.contains("every evening"));
    }

    private static Campaign.Item item(String id, String net, Campaign.State st, long at, String result) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.network = net;
        it.state = st;
        it.at = at;
        it.text = "Post " + id;
        it.result = result;
        return it;
    }
}
