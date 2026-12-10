package ai.ibiko.stage;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** While Ibiko works the chat shows the last four steps under "Thinking"; when it ends they fold to one line. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class LiveFeedTest {
    private static int shown(android.view.View root, String words) {
        ArrayList<android.view.View> out = new ArrayList<android.view.View>();
        root.findViewsWithText(out, words, android.view.View.FIND_VIEWS_WITH_TEXT);
        return out.size();
    }

    @Test
    public void fourRowsSlideUpThenFoldToOneLine() throws Exception {
        ActivityController<ai.ibiko.MainActivity> c = Robolectric.buildActivity(ai.ibiko.MainActivity.class).create().start().resume().visible();
        java.lang.reflect.Field f = ai.ibiko.MainActivity.class.getDeclaredField("chatPane");
        f.setAccessible(true);
        ChatPane pane = (ChatPane) f.get(c.get());
        android.view.View root = c.get().getWindow().getDecorView();
        pane.setThinking("Thinking");
        for (int i = 1; i <= 6; i++) {
            pane.activityStep("Step number " + i);
        }
        ShadowLooper.idleMainLooper();
        assertEquals("the oldest steps have slid out", 0, shown(root, "Step number 2"));
        for (int i = 3; i <= 6; i++) {
            assertEquals("Step number " + i, 1, shown(root, "Step number " + i));
        }
        pane.activityEnd();
        ShadowLooper.idleMainLooper();
        assertEquals("done: the rows fold away", 0, shown(root, "Step number 6"));
        c.pause().stop().destroy();
    }

    @Test
    public void aPicturesStepCarriesItsPictures() {
        String step = "Designing pictures 12 of 120" + ai.ibiko.agent.StepDetail.pictures("c-1", 7, 12);
        assertEquals("Designing pictures 12 of 120", ai.ibiko.agent.StepDetail.words(step));
        assertArrayEquals(new String[]{"c-1", "7", "12"}, ai.ibiko.agent.StepDetail.pictures(step));
        assertNull(ai.ibiko.agent.StepDetail.pictures("Designing pictures 12 of 120"));
        assertTrue(ai.ibiko.agent.StepDetail.id(step) == null);
    }

    @Test
    public void planningShowsAsAWorker() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        int before = ai.ibiko.agent.AgentBoard.now().size();
        ai.ibiko.social.campaign.CampaignDraft.at(app, "plan-x", "Awareness", "Designing pictures 3 of 10");
        java.util.List<ai.ibiko.agent.AgentBoard.Entry> now = ai.ibiko.agent.AgentBoard.now();
        assertEquals(before + 1, now.size());
        assertEquals("Designing pictures 3 of 10", now.get(now.size() - 1).step);
        ai.ibiko.social.campaign.CampaignDraft.finished(app, "plan-x");
        assertEquals(before, ai.ibiko.agent.AgentBoard.now().size());
    }
}
