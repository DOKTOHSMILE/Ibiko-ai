package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** An X post with the AI label still fits X's 280; a video post is known as one, so it can be previewed. */
public class OutgoingFitTest {
    @Test
    public void xPostStaysWithinTheLimit() {
        Campaign c = new Campaign();
        c.aiLabel = true;
        c.brief.link = "https://shop.example";
        StringBuilder t = new StringBuilder();
        while (t.length() < 250) {
            t.append("fresh cakes ");
        }
        Campaign.Item it = new Campaign.Item();
        it.network = "x";
        it.text = t.toString().trim() + " https://shop.example #cakes";
        String out = CampaignRunner.outgoing(c, it);
        assertTrue(out, CampaignRunner.xLength(out) <= 280);
        assertTrue(out, out.endsWith(CampaignRunner.AI_LABEL) && out.contains("https://shop.example"));
        it.text = "Short post";
        assertEquals("Short post\n\n" + CampaignRunner.AI_LABEL, CampaignRunner.outgoing(c, it));
    }

    @Test
    public void videoPostsAreKnown() {
        Campaign c = new Campaign();
        Campaign.Item it = new Campaign.Item();
        it.network = "facebook";
        it.format = Campaign.FORMAT_VIDEO;
        assertTrue(CampaignRunner.isVideo(c, it));
        it.format = Campaign.FORMAT_PICTURE;
        assertFalse(CampaignRunner.isVideo(c, it));
    }
}
