package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

/** A video in a grid looks like one: a play button and its length, as in a phone's gallery. */
@RunWith(RobolectricTestRunner.class)
public class VideoTileTest {
    @Test
    public void lengthsReadAsGalleriesWriteThem() {
        assertEquals("0:07", VideoTile.length(7_000));
        assertEquals("0:15", VideoTile.length(14_600));
        assertEquals("1:05", VideoTile.length(65_000));
        assertEquals("1:02:03", VideoTile.length(3_723_000));
        assertEquals("a 15s clip is read after the brand sting", 2_500_000L, VideoTile.frameAt(15_000));
        assertEquals(500_000L, VideoTile.frameAt(1_000));
        assertTrue(VideoTile.frameAt(15_000) > 1_000_000L);
    }

    @Test
    public void aVideoStillBeingMadeSaysSo() {
        Activity a = Robolectric.buildActivity(Activity.class).create().get();
        FrameLayout tile = new FrameLayout(a);
        ImageView pic = new ImageView(a);
        tile.addView(pic);
        VideoTile.dress(a, tile, pic, null, null, false, 0);
        assertNotNull(tile.findViewWithTag("video_play"));
        TextView corner = tile.findViewWithTag("video_length");
        assertEquals("Making video…", corner.getText().toString());
    }
}
