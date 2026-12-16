package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.TimeZone;
import org.junit.Test;

/** Videos are made free on the phone unless the owner allows paid AI pictures; scenes without a photo are designed. */
public class FreeVideoTest {
    @Test
    public void paidScenePicturesAreOffUnlessAllowedAndKept() {
        Campaign c = new Campaign();
        assertFalse("free by default", c.aiScenes);
        c.aiScenes = true;
        assertTrue(Campaign.of(c.json()).aiScenes);
        assertFalse(Campaign.of(new Campaign().json()).aiScenes);
    }

    @Test
    public void theStudioChatCanTurnThemOnAndOff() {
        Campaign c = new Campaign();
        StudioEdit.Done d = StudioEdit.apply(c, "{\"reply\":\"Done\",\"settings\":{\"aiScenes\":true}}", java.util.Collections.<CampaignPlanner.Seat>emptyList(),
                TimeZone.getTimeZone("UTC"));
        assertTrue(c.aiScenes);
        assertEquals(1, d.settings);
        assertTrue(StudioEdit.SYSTEM.contains("aiScenes"));
    }

    @Test
    public void designedScenesTakeTurns() {
        HashSet<String> seen = new HashSet<String>();
        for (int k = 0; k < VideoStudio.GROUNDS.length; k++) {
            seen.add(VideoStudio.ground(k, 3f));
        }
        assertEquals("every designed scene comes up in a video of five scenes", VideoStudio.GROUNDS.length, seen.size());
        assertFalse("next scenes differ", VideoStudio.ground(0, 3f).equals(VideoStudio.ground(1, 3f)));
    }

    @Test
    public void thePosterSitsOnlyUnderTheEndCard() {
        File poster = new File("/m/poster.jpg");
        List<File> turns = CampaignRunner.designedTurns(Arrays.asList(poster), 4);
        assertEquals(4, turns.size());
        assertNull(turns.get(0));
        assertNull(turns.get(2));
        assertEquals(poster, turns.get(3));
    }
}
