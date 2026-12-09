package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import java.util.Arrays;
import java.util.TimeZone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Every campaign function by prompt: the brain's answer becomes the action, with no screen to fill in. */
@RunWith(RobolectricTestRunner.class)
public class CampaignCommandTest {
    private static Campaign running(String id, String name) throws Exception {
        Campaign c = new Campaign();
        c.id = id;
        c.name = name;
        c.status = Campaign.Status.ACTIVE;
        c.startAt = System.currentTimeMillis();
        for (int i = 0; i < 3; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = id + "-" + i;
            it.network = "facebook";
            it.account = "fb";
            it.text = "Post " + i;
            it.at = System.currentTimeMillis() + (i + 1) * 3_600_000L;
            c.items.add(it);
        }
        return c;
    }

    @Test
    public void theStudioHoldsMovesAndChangesSettingsByPrompt() throws Exception {
        Campaign c = running("s", "Cakes");
        String reply = "{\"reply\":\"Done.\",\"hold\":[1],\"move\":[{\"n\":2,\"day\":3,\"time\":\"19:00\"}],"
                + "\"settings\":{\"replyMode\":\"ask\",\"botMode\":\"off\",\"goalTarget\":40,\"goalKind\":\"customers\",\"autoPitch\":true},"
                + "\"brief\":{\"facts\":\"Cakes from ₦25,000\"}}";
        StudioEdit.Done d = StudioEdit.apply(c, reply, java.util.Collections.<CampaignPlanner.Seat>emptyList(), TimeZone.getDefault());
        assertEquals(1, d.held);
        assertTrue(ContentCalendar.held(c.items.get(0)));
        assertEquals(1, d.moved);
        assertEquals("ask", c.replyMode);
        assertEquals("off", c.botMode);
        assertEquals(40, c.goalTarget);
        assertEquals("customers", c.goalKind);
        assertTrue(c.autoPitch);
        assertEquals("Cakes from ₦25,000", c.brief.facts);
        // the held post is still listed, so it can be let go by its number
        StudioEdit.Done back = StudioEdit.apply(c, "{\"letgo\":[1]}", java.util.Collections.<CampaignPlanner.Seat>emptyList(),
                TimeZone.getDefault());
        assertEquals(1, back.letGo);
        assertEquals(Campaign.State.PLANNED, c.items.get(0).state);
    }

    @Test
    public void approvingIsOnlyForAPlanWaiting() {
        Campaign c = new Campaign();
        c.status = Campaign.Status.DRAFT;
        assertTrue(!StudioEdit.apply(c, "{\"approve\":true}", java.util.Collections.<CampaignPlanner.Seat>emptyList(),
                TimeZone.getDefault()).approve); // nothing planned yet
        Campaign.Item it = new Campaign.Item();
        it.id = "x";
        c.items.add(it);
        assertTrue(StudioEdit.apply(c, "{\"approve\":true}", java.util.Collections.<CampaignPlanner.Seat>emptyList(),
                TimeZone.getDefault()).approve);
    }

    @Test
    public void reportsSavesABusinessAndPicksTheOnlyCampaign() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Campaign c = running("r", "Cakes week");
        CampaignRunner.store(app).put(c);
        String said = CampaignCommand.run(app, "how are my campaigns doing?",
                (system, prompt, tokens) -> "{\"reply\":\"Here's how they're doing.\",\"do\":\"list\"}");
        assertTrue(said, said.contains("Cakes week") && said.contains("running"));
        assertEquals("r", CampaignCommand.pick(Arrays.asList(c), "").id);
        assertNull(CampaignCommand.pick(Arrays.asList(c, running("r2", "Other")), ""));

        String saved = CampaignCommand.run(app, "remember my bakery",
                (system, prompt, tokens) -> "{\"do\":\"brand\",\"brand\":{\"name\":\"Ada's Bakery\",\"about\":\"custom cakes in Lekki\","
                        + "\"facts\":\"Cakes from ₦25,000\"}}");
        assertTrue(saved, saved.startsWith("Saved Ada's Bakery"));
        Brand b = CampaignRunner.brands(app).all().get(0);
        assertEquals("Cakes from ₦25,000", b.facts);
        CampaignRunner.brands(app).remove(b.id);
        CampaignRunner.store(app).remove("r");
    }

    @Test
    public void aNewCampaignNeedsAnAccountAndIsNeverInvented() {
        Context app = RuntimeEnvironment.getApplication();
        String said = CampaignCommand.run(app, "a week of posts for my bakery",
                (system, prompt, tokens) -> "{\"do\":\"new\",\"brief\":{\"business\":\"Ada's Bakery\",\"networks\":[\"facebook\"]}}");
        assertTrue(said, said.contains("no account to post from"));
        String none = CampaignCommand.run(app, "start a campaign", (system, prompt, tokens) -> "{\"do\":\"new\",\"brief\":{}}");
        assertTrue(none, none.contains("what the business is"));
        assertNotNull(CampaignCommand.run(app, "x", null));
    }
}
