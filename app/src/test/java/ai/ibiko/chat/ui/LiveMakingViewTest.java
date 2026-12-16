package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import ai.ibiko.social.campaign.LiveMaking;

/** The making shows on screen as it happens: the frame, the step, how far along, tips; then it says it's done. */
@RunWith(RobolectricTestRunner.class)
public class LiveMakingViewTest {
    @Test
    public void theVideoBuildsOnScreen() {
        Activity a = Robolectric.buildActivity(Activity.class).create().start().resume().visible().get();
        Ui.init(a);
        LiveMaking.State s = LiveMaking.begin("vid-1", "video");
        final boolean[] finished = {false, false};
        LiveMakingView v = new LiveMakingView(a, "vid-1", true, true, ok -> {
            finished[0] = true;
            finished[1] = ok;
        });
        a.setContentView(v);
        s.stage = "Building scene 2 of 4";
        s.done = 0.5f;
        Bitmap frame = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888);
        s.preview = frame;
        ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("Building scene 2 of 4…", ((TextView) v.findViewWithTag("live_stage")).getText().toString());
        ProgressBar bar = v.findViewWithTag("live_bar");
        assertFalse(bar.isIndeterminate());
        assertEquals(500, bar.getProgress());
        assertTrue(((TextView) v.findViewWithTag("live_numbers")).getText().toString().startsWith("50% · "));
        assertSame(frame, ((BitmapDrawable) ((ImageView) v.findViewWithTag("live_frame")).getDrawable()).getBitmap());
        assertTrue(((TextView) v.findViewWithTag("live_tip")).getText().toString().startsWith("Tip: "));
        LiveMaking.end(s, true);
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue("it says when it's done", finished[0] && finished[1]);
        assertEquals("Your video is ready", ((TextView) v.findViewWithTag("live_stage")).getText().toString());
    }

    @Test
    public void aTileSaysHowFarAlong() {
        Activity a = Robolectric.buildActivity(Activity.class).create().start().resume().visible().get();
        Ui.init(a);
        LiveMaking.State s = LiveMaking.begin("vid-2", "video");
        s.done = 0.3f;
        FrameLayout tile = new FrameLayout(a);
        ImageView pic = new ImageView(a);
        tile.addView(pic);
        a.setContentView(tile);
        VideoTile.dress(a, tile, pic, null, null, false, 0, "vid-2");
        ShadowLooper.idleMainLooper(600, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("Making video 30%", ((TextView) tile.findViewWithTag("video_length")).getText().toString());
        LiveMaking.end(s, true);
    }
}
