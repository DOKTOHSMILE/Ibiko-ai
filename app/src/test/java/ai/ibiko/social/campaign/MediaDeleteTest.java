package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

/** Deleting a file from the media library: what it touches, the warning, and the posts that lose it. */
public class MediaDeleteTest {
    private static Campaign.Item item(String id, String picture, Campaign.State state, boolean own) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.network = "facebook";
        it.imagePath = picture;
        it.state = state;
        it.own = own;
        it.headline = "Fresh bread daily";
        return it;
    }

    private static Campaign campaign() {
        Campaign c = new Campaign();
        c.id = "c1";
        c.name = "Bakery";
        c.items.add(item("out", "/m/a.jpg", Campaign.State.POSTED, true));
        c.items.add(item("next", "/m/a.jpg", Campaign.State.PLANNED, true));
        Campaign.Item extra = item("more", "/m/b.jpg", Campaign.State.PLANNED, false);
        extra.photos.add("/m/a.jpg");
        c.items.add(extra);
        c.media.add("/m/a.jpg");
        return c;
    }

    @Test
    public void usesCountPostsOutPostsToComeAndThePool() {
        CampaignMedia.Uses u = CampaignMedia.uses(Arrays.asList(campaign()), "/m/a.jpg");
        assertEquals(1, u.posted);
        assertEquals(2, u.coming);
        assertEquals(1, u.pool);
        assertEquals(Arrays.asList("Bakery"), u.campaigns);
    }

    @Test
    public void theWarningSaysWhatHappens() {
        String w = CampaignMedia.warning(CampaignMedia.uses(Arrays.asList(campaign()), "/m/a.jpg"), false, false);
        assertTrue(w, w.contains("2 posts still to go out use it"));
        assertTrue(w, w.contains("draw a new picture"));
        assertTrue(w, w.contains("1 post that already went out used it. They stay on the networks"));
        assertTrue(w, w.contains("taken off"));
        assertTrue(w, w.endsWith("This can't be undone."));
        String none = CampaignMedia.warning(new CampaignMedia.Uses(), false, false);
        assertTrue(none, none.startsWith("No post uses it."));
        String made = CampaignMedia.warning(new CampaignMedia.Uses(), true, true);
        assertTrue(made, made.contains("Ibiko makes the video again"));
    }

    @Test
    public void forgettingTakesItOffPostsToComeOnly() {
        Campaign c = campaign();
        assertTrue(CampaignMedia.forget(c, "/m/a.jpg"));
        assertEquals("/m/a.jpg", c.items.get(0).imagePath); // already out: its record stays
        Campaign.Item next = c.items.get(1);
        assertEquals("", next.imagePath);
        assertFalse("Ibiko draws it now", next.own);
        assertFalse(next.imageHtml.isEmpty());
        assertTrue(c.items.get(2).photos.isEmpty());
        assertEquals("/m/b.jpg", c.items.get(2).imagePath);
        assertTrue(c.media.isEmpty());
        assertFalse("nothing left to take off", CampaignMedia.forget(c, "/m/a.jpg"));
    }
}
