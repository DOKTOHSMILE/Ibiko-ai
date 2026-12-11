package ai.ibiko.social;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The posting screen's steps follow the page's stages; a dropped connection or a missing picture is tried again. */
public class PostStepsTest {
    @Test
    public void stepsFollowTheStages() {
        assertEquals(0, PostWindow.done("opening"));
        assertEquals(1, PostWindow.done("imgload")); // the picture goes in first
        assertEquals(1, PostWindow.done("imgcheck")); // the picture went missing: not ticked
        assertEquals(2, PostWindow.done("imgready"));
        assertEquals(2, PostWindow.done("typing"));
        assertEquals(3, PostWindow.done("typed"));
        assertEquals(3, PostWindow.done("clicked"));
        assertEquals(4, PostWindow.done("done"));
    }

    @Test
    public void dropsAndMissingPicturesAreTriedAgain() {
        assertTrue(SocialPoster.retryable("offline"));
        assertTrue(SocialPoster.retryable("imgcheck"));
        String js = SocialPoster.script("facebook", "Hi", java.util.Collections.<String>emptyList(), false, true);
        assertTrue(js.contains("if(image&&!pic())"));
        // the picture before the words
        assertTrue(js.indexOf("return att();if(!anyHas())put(b,text,false)") > 0);
    }

    @Test
    public void anOldLongWhatsAppLinkGoesOutShort() {
        String t = "Chat me on WhatsApp: https://wa.me/2348000000000?text=Hello%2C%20I%20saw%20your%20post%20about%20x.%20%28ref%20V9-7%29\n\n#Tag";
        assertEquals("Chat me on WhatsApp: wa.me/2348000000000?text=Hi%20ref%20V9-7\n\n#Tag", ai.ibiko.social.campaign.Funnel.shorten(t));
        assertEquals("no link", ai.ibiko.social.campaign.Funnel.shorten("no link"));
    }
}
