package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** One idea, written for every network, with the hashtags people use for the niche now. */
public class EveryNetworkTest {
    @Test
    public void theNichesHashtagsAreTheOnesSeenMoreThanOnce() {
        String page = "Best #LagosCakes in town #fyp\nBirthday cake #LagosCakes #CakesInLagos\n#CakesInLagos order now #viral"
                + " #OnceOnly email me@x.com #LagosCakes";
        assertEquals(Arrays.asList("#LagosCakes", "#CakesInLagos"), Hashtags.counted(page));
        Campaign.Brief b = new Campaign.Brief();
        b.offer = "Custom birthday cakes, delivered in Lekki & VI!";
        assertEquals("Custom birthday cakes delivered in", Hashtags.query(b));
        assertEquals("#LagosCakes #CakesInLagos", Hashtags.find(b, q -> page));
        assertEquals("", Hashtags.find(b, null));
        b.hashtags = "#LagosCakes #CakesInLagos";
        assertTrue(b.words(), b.words().contains("Hashtags people use for this now"));
    }

    @Test
    public void eachNetworkGetsItsOwnForm() {
        List<String[]> slots = new ArrayList<String[]>();
        slots.add(new String[]{"x", "cakes", "weekend"});
        slots.add(new String[]{"instagram", "cakes", "weekend"});
        slots.add(new String[]{"facebook", "cakes", "weekend"});
        String p = CampaignPlanner.postsPrompt(new Campaign.Brief(), slots);
        assertTrue(p, p.contains("one punchy tweet"));
        assertTrue(p, p.contains("5-10 fitting hashtags"));
        assertTrue(p, p.contains("a short story in 2-4 short paragraphs"));
    }
}
