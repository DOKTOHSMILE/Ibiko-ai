package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FramedPhotoTest {

    private static Campaign.Item post(Campaign c, String id) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.headline = "Plots In Ugberikoko";
        c.items.add(it);
        return it;
    }

    @Test
    public void aStillPhotoGoesInsideTheBanner() {
        Campaign c = AdPosterTest.land();
        Campaign.Item a = post(c, "a");
        CampaignMedia.take(c, a, "/data/campaigns/c1/media/own-1-0.jpg");
        assertFalse(a.own);
        assertEquals("/data/campaigns/c1/media/own-1-0.jpg", a.ownPhoto);
        assertTrue(a.imageHtml.contains(CampaignArt.ART + "media/own-1-0.jpg"));
        assertTrue("the contact bar is on it", a.imageHtml.contains("Enquiries"));
    }

    @Test
    public void severalPhotosMakeACollageAndVideosStayAsTheyAre() {
        Campaign c = AdPosterTest.land();
        Campaign.Item a = post(c, "a"), b = post(c, "b"), v = post(c, "v");
        CampaignMedia.take(c, a, "/x/media/own-1-0.jpg");
        CampaignMedia.take(c, b, "/x/media/own-1-1.jpg");
        CampaignMedia.take(c, v, "/x/media/own-1-2.mp4");
        assertEquals(2, CampaignMedia.framedArt(c, a).framed.size());
        assertEquals("its own photo leads", CampaignArt.ART + "media/own-1-1.jpg", CampaignMedia.framedArt(c, b).framed.get(0));
        assertTrue(v.own);
        assertEquals("", v.ownPhoto);
        CampaignMedia.plain(a);
        assertTrue(a.own);
        assertEquals("/x/media/own-1-0.jpg", a.imagePath);
    }
}
