package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Deleting a campaign stops it for good but keeps its history; erasing removes the history too. */
@RunWith(RobolectricTestRunner.class)
public class DeleteKeepsHistoryTest {
    @Test
    public void deleteKeepsTheHistoryAndEraseRemovesIt() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        Campaign camp = new Campaign();
        camp.id = "hist";
        camp.name = "Cakes week";
        camp.status = Campaign.Status.ACTIVE;
        Campaign.Item out = new Campaign.Item();
        out.id = "hist-1";
        out.network = "facebook";
        out.text = "Went out";
        out.at = now - 3_600_000;
        out.state = Campaign.State.POSTED;
        Campaign.Item later = new Campaign.Item();
        later.id = "hist-2";
        later.network = "facebook";
        later.text = "Still to go";
        later.at = now + 3_600_000;
        camp.items.add(out);
        camp.items.add(later);
        CampaignRunner.store(c).put(camp);
        Results r = CampaignRunner.results(c);
        r.summarized("hist", 123L); // its results, as kept with it
        r.save();

        CampaignRunner.delete(c, camp);
        assertNull("it leaves the campaigns", CampaignRunner.store(c).get("hist"));
        Campaign kept = CampaignRunner.archive(c).get("hist");
        assertNotNull("its history is kept", kept);
        assertTrue(kept.deletedAt > 0);
        assertEquals(Campaign.Status.DONE, kept.status);
        assertEquals(Campaign.State.POSTED, CampaignRunner.item(kept, "hist-1").state);
        assertEquals("nothing more goes out", Campaign.State.SKIPPED, CampaignRunner.item(kept, "hist-2").state);
        assertEquals("its results are kept", 123L, CampaignRunner.results(c).summarizedAt("hist"));
        // a planner or run still holding it can't bring it back into the campaigns
        CampaignRunner.store(c).put(camp);
        assertNull(CampaignRunner.store(c).get("hist"));
        assertEquals("never posted again", 0, CampaignRunner.store(c).all().stream().filter(x -> x.id.equals("hist")).count());

        CampaignRunner.erase(c, kept);
        assertNull("erased", CampaignRunner.archive(c).get("hist"));
        assertEquals("and its results", 0L, CampaignRunner.results(c).summarizedAt("hist"));
    }
}
