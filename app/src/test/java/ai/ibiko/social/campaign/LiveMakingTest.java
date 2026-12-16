package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What is being made, as the screens read it while it is made. */
public class LiveMakingTest {
    @Test
    public void numbersReadPlainly() {
        assertEquals("", LiveMaking.percent(-1f));
        assertEquals("42%", LiveMaking.percent(0.42f));
        assertEquals("100%", LiveMaking.percent(1.3f));
        assertEquals("0:07", LiveMaking.elapsed(7_400));
        assertEquals("1:23", LiveMaking.elapsed(83_000));
        assertEquals("", LiveMaking.left(10_000, -1f));
        assertEquals("about 30 seconds left", LiveMaking.left(30_000, 0.5f));
        assertEquals("about 2 minutes left", LiveMaking.left(60_000, 0.33f));
        assertEquals("almost done", LiveMaking.left(60_000, 0.97f));
    }

    @Test
    public void tipsChangeEveryFewSeconds() {
        assertEquals(LiveMaking.tip("p1", 0), LiveMaking.tip("p1", 4));
        assertNotEquals(LiveMaking.tip("p1", 0), LiveMaking.tip("p1", 5));
        for (String t : LiveMaking.TIPS) {
            assertTrue(t, t.startsWith("Tip: "));
        }
    }

    @Test
    public void theMakerReportsAndTheScreenReads() {
        LiveMaking.State s = LiveMaking.begin("post-9", "video");
        assertSame(s, LiveMaking.of("post-9"));
        LiveMaking.stage("Designing scene 2 of 5");
        LiveMaking.progress(0.2f, 0.98f, 0.5f);
        Object frame = new Object();
        LiveMaking.preview(frame);
        assertEquals("Designing scene 2 of 5", s.stage);
        assertEquals(0.59f, s.done, 0.001f);
        assertSame(frame, s.preview);
        LiveMaking.progress(0f, 0.1f, 1f);
        assertEquals("it never goes backwards", 0.59f, s.done, 0.001f);
        LiveMaking.end(s, true);
        assertTrue(s.finished && s.ok);
        assertEquals("Your video is ready", s.stage);
        assertEquals(1f, s.done, 0f);
        assertNull("nothing reports here now", LiveMaking.current());
        LiveMaking.stage("ignored");
        assertEquals("Your video is ready", s.stage);
    }
}
