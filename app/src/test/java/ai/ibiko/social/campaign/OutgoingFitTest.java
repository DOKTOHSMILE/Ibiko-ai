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

    /** X counts ✅ ₦ … as two: a post full of them is cut to X's own 280, and the WhatsApp link always goes. */
    @Test
    public void xCountsLikeXAndCarriesWhatsApp() {
        assertEquals(2, CampaignRunner.xLength("\u2705"));
        assertEquals(2, CampaignRunner.xLength("\u20A6"));
        assertEquals(23, CampaignRunner.xLength("wa.me/2348031234567?text=Hi%20ref%20Q4-7"));
        Campaign c = new Campaign();
        c.id = "camp-1";
        c.brief.whatsapp = "+234 803 123 4567";
        StringBuilder t = new StringBuilder();
        while (t.length() < 270) {
            t.append("\u2705 \u20A6500 ");
        }
        Campaign.Item it = new Campaign.Item();
        it.id = "camp-1-3";
        it.network = "x";
        it.text = t.toString().trim();
        c.items.add(it);
        String out = CampaignRunner.outgoing(c, it);
        assertTrue(out, CampaignRunner.xLength(out) <= 280);
        assertTrue(out, out.contains("wa.me/2348031234567"));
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

    @Test
    public void aClipIsSharedInsteadOfItsPoster() {
        java.io.File poster = new java.io.File("/m/poster.jpg");
        java.io.File clip = new java.io.File("/m/land.mp4");
        assertEquals(java.util.Collections.singletonList(clip),
                CampaignRunner.sharedMedia(java.util.Arrays.asList(poster, clip)));
        assertEquals(java.util.Collections.singletonList(poster),
                CampaignRunner.sharedMedia(java.util.Collections.singletonList(poster)));
    }
}
