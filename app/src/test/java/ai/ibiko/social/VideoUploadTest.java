package ai.ibiko.social;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A video post gets the time to upload on slow data, says "video", and shows how much of it is up. */
public class VideoUploadTest {
    @Test
    public void aVideoGetsTimeToUploadOnSlowData() {
        assertEquals(SocialPoster.POST_MS, SocialPoster.budget(5_000_000, false));
        long twelveMb = 12L * 1024 * 1024;
        assertEquals("12 MB at 24 KB/s: 512 s on top of the minute", SocialPoster.POST_MS + 512_000, SocialPoster.budget(twelveMb, true));
        assertEquals(SocialPoster.POST_MS + SocialPoster.MOST_UPLOAD_MS, SocialPoster.budget(500L * 1024 * 1024, true));
    }

    @Test
    public void thePostingScreenSaysVideo() {
        PostWindow.video = true;
        try {
            assertEquals("Video", PostWindow.step(1));
            assertEquals("Adding the video…", PostWindow.saying("imgset"));
            assertTrue(PostWindow.saying("disabled").startsWith("Uploading the video"));
        } finally {
            PostWindow.video = false;
        }
        assertEquals("Picture", PostWindow.step(1));
        assertEquals("Adding the picture…", PostWindow.saying("imgset"));
        assertEquals(null, PostWindow.saying("disabled"));
    }

    @Test
    public void theMeterSaysHowMuchIsUp() {
        long mb = 1024 * 1024;
        UploadMeter m = new UploadMeter(12 * mb, 1_000, 0);
        m.read(1_000 + 3 * mb, 20_000);
        assertEquals(0.25f, m.done(), 0.001f);
        assertEquals(3 * mb * 1000 / 20_000, m.speed());
        String w = m.words();
        assertTrue(w, w.startsWith("Uploading the video: 3.0 MB of 12 MB (25%) \u00B7 153 KB/s \u00B7 about 1 minute left"));
        assertFalse(m.stalled(30_000, 120_000));
        assertTrue("nothing sent for over two minutes", m.stalled(150_000, 120_000));
        m.read(1_000 + 20 * mb, 60_000);
        assertEquals("kept under 100% until the network says it's done", 0.99f, m.done(), 0.001f);
    }

    @Test
    public void xVideosGoToTheV2UploadThatTakesTheAccountsToken() {
        assertEquals("https://api.x.com/2/media/upload", ApiPoster.X_UPLOAD);
        String body = ApiPoster.xInit(1_048_576, "video/mp4");
        assertEquals("{\"media_type\":\"video/mp4\",\"total_bytes\":1048576,\"media_category\":\"tweet_video\"}", body);
        assertTrue(ai.ibiko.brain.MiniJson.obj(ai.ibiko.brain.MiniJson.parse(body)).containsKey("total_bytes"));
    }
}
