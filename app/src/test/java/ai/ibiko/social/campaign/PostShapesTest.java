package ai.ibiko.social.campaign;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Pictures are drawn in the shape each network shows, and each post asks for its own photo. */
public class PostShapesTest {
    private static Campaign.Item on(String network) {
        Campaign.Item it = new Campaign.Item();
        it.id = "p1";
        it.network = network;
        return it;
    }

    @Test
    public void eachNetworkGetsItsShape() {
        assertArrayEquals(new int[]{1080, 1920}, CampaignImage.size(null, on("whatsapp")));
        assertArrayEquals(new int[]{1080, 1920}, CampaignImage.size(null, on("tiktok")));
        assertArrayEquals(new int[]{1080, 1350}, CampaignImage.size(null, on("instagram")));
        assertArrayEquals(new int[]{1080, 1350}, CampaignImage.size(null, on("Facebook")));
        assertArrayEquals(new int[]{1080, 1350}, CampaignImage.size(null, on("threads")));
        assertArrayEquals(new int[]{1080, 1080}, CampaignImage.size(null, on("x")));
    }

    @Test
    public void thePageSaysItsOwnSize() {
        Campaign c = AdPosterTest.land();
        Campaign.Item it = on("instagram");
        it.headline = "100x50 plots";
        String tall = AdPoster.make(c, it, new AdPoster.Art(), 1080, 1350);
        assertArrayEquals(new int[]{1080, 1350}, CampaignImage.sizeOf(tall));
        assertArrayEquals(new int[]{1080, 1080}, CampaignImage.sizeOf("<html><body>hi</body></html>"));
        assertArrayEquals(new int[]{1080, 1080}, CampaignImage.sizeOf(null));
    }

    @Test
    public void eachPostAsksForItsOwnPhoto() {
        Campaign c = AdPosterTest.land();
        Campaign.Item a = on("facebook");
        a.theme = "Plots for sale";
        a.headline = "Dry land, ready to build";
        a.seed = 1;
        Campaign.Item b = on("facebook");
        b.id = "p2";
        b.theme = "Payment plan";
        b.headline = "Pay in 6 months";
        b.seed = 2;
        String pa = CampaignArt.prompt(c.brief, a), pb = CampaignArt.prompt(c.brief, b);
        assertTrue(pa.contains("Dry land, ready to build"));
        assertTrue(pb.contains("Pay in 6 months"));
        assertTrue(pa.startsWith(CampaignArt.prompt(c.brief)));
        assertNotEquals(pa, pb);
    }
}
