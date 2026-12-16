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

    @Test
    public void aCutOutProductStandsOnThePlainGround() {
        Campaign c = AdPosterTest.land();
        Campaign.Item it = on("facebook");
        it.headline = "Sneakers";
        AdPoster.Art art = new AdPoster.Art();
        art.hero = "ibiko-photo:shoe";
        art.cutout = "ibiko-art:cut-shoe.png";
        String html = AdPoster.make(c, it, art, 1080, 1350);
        assertTrue(html.contains("src=\"ibiko-art:cut-shoe.png\""));
        assertTrue(html.contains("object-fit:contain"));
        assertTrue("the photo with its background isn't the ground", !html.contains("ibiko-photo:shoe"));
    }

    @Test
    public void withoutAPhotoTheGroundIsOnePlainColour() {
        Campaign c = AdPosterTest.land();
        Campaign.Item it = on("x");
        it.headline = "Plots for sale";
        String html = AdPoster.make(c, it, new AdPoster.Art(), 1080, 1080);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<svg width='(\\d+)'").matcher(html);
        while (m.find()) {
            assertTrue("only small icons, no drawn scene", Integer.parseInt(m.group(1)) <= 64);
        }
        assertTrue(!html.contains("radial-gradient("));
    }

    @Test
    public void theChosenDarkColourIsTheGround() {
        Campaign c = AdPosterTest.land();
        c.brief.ground = "Maroon";
        Campaign.Item it = on("facebook");
        it.headline = "Plots for sale";
        assertTrue(AdPoster.make(c, it, new AdPoster.Art(), 1080, 1350).contains("background:#4a0d1a"));
        String card = CampaignPlanner.picture(it, "", 1080, 1080, AdPoster.ground(c.brief));
        assertTrue(card.contains("background:#4a0d1a"));
        c.brief.ground = "";
        assertTrue("brand colour: nothing forced", AdPoster.ground(c.brief).isEmpty());
        Campaign back = Campaign.of(ai.ibiko.brain.MiniJson.parse(ai.ibiko.brain.MiniJson.write(c.json())));
        assertTrue(back.brief.ground.isEmpty());
        c.brief.ground = "Navy";
        assertTrue(Campaign.of(ai.ibiko.brain.MiniJson.parse(ai.ibiko.brain.MiniJson.write(c.json()))).brief.ground.equals("Navy"));
    }
}
