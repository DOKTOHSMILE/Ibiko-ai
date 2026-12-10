package ai.ibiko.social;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The posting screen's steps follow the page's stages; a dropped connection or a missing picture is tried again. */
public class PostStepsTest {
    @Test
    public void stepsFollowTheStages() {
        assertEquals(0, PostWindow.done("opening"));
        assertEquals(1, PostWindow.done("typing"));
        assertEquals(2, PostWindow.done("typed"));
        assertEquals(2, PostWindow.done("imgload"));
        assertEquals(2, PostWindow.done("imgcheck")); // the picture went missing: not ticked
        assertEquals(3, PostWindow.done("imgready"));
        assertEquals(3, PostWindow.done("clicked"));
        assertEquals(4, PostWindow.done("done"));
    }

    @Test
    public void dropsAndMissingPicturesAreTriedAgain() {
        assertTrue(SocialPoster.retryable("offline"));
        assertTrue(SocialPoster.retryable("imgcheck"));
        String js = SocialPoster.script("facebook", "Hi", java.util.Collections.<String>emptyList(), false, true);
        assertTrue(js.contains("if(image&&!pic())"));
    }
}
