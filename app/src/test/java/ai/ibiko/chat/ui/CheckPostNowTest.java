package ai.ibiko.chat.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** "Check if it's posted": offered only on posts the network hasn't shown yet, and it says plainly what it found. */
public class CheckPostNowTest {

    private static Campaign.Item item(Campaign.State state, int checked, boolean handoff) {
        Campaign.Item it = new Campaign.Item();
        it.state = state;
        it.checked = checked;
        it.handoff = handoff;
        return it;
    }

    @Test
    public void offeredOnlyWhileThePostIsUnconfirmed() {
        assertTrue("pressed Post, not seen yet", CampaignRunner.unconfirmed(item(Campaign.State.POSTED, 0, false)));
        assertTrue("not found once: it may still turn up", CampaignRunner.unconfirmed(item(Campaign.State.FAILED, -1, false)));
        assertFalse("already checked", CampaignRunner.unconfirmed(item(Campaign.State.POSTED, 1, false)));
        assertFalse("handed to the person to post", CampaignRunner.unconfirmed(item(Campaign.State.POSTED, 0, true)));
        assertFalse("failed before posting: nothing to look for", CampaignRunner.unconfirmed(item(Campaign.State.FAILED, 0, false)));
        assertFalse("not posted yet", CampaignRunner.unconfirmed(item(Campaign.State.PLANNED, 0, false)));
    }

    @Test
    public void itSaysWhatItFound() {
        assertTrue(PostGrid.checkSaid(Boolean.TRUE, "X").startsWith("It's on X"));
        assertTrue(PostGrid.checkSaid(Boolean.FALSE, "Facebook").contains("isn't on your Facebook profile"));
        assertTrue(PostGrid.checkSaid(null, "X").contains("couldn't tell"));
    }
}
