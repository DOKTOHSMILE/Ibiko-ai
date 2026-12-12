package ai.ibiko.llm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** A scene's picture is animated by Sora or Veo: the job is started, asked after, and the clip saved. */
public class VideoMakerTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    /** Answers in turn, and remembers what was asked. */
    static final class Fake implements VideoMaker.Net {
        final List<String> asked = new ArrayList<String>();
        final List<byte[]> answers = new ArrayList<byte[]>();
        final List<String[]> headers = new ArrayList<String[]>();
        String lastBody = "";

        Fake answer(String s) {
            answers.add(s.getBytes(StandardCharsets.UTF_8));
            return this;
        }

        Fake answer(byte[] b) {
            answers.add(b);
            return this;
        }

        @Override
        public byte[] call(String method, String url, String[] h, byte[] body) {
            asked.add(method + " " + url);
            headers.add(h);
            if (body != null) {
                lastBody = new String(body, StandardCharsets.ISO_8859_1);
            }
            return answers.remove(0);
        }

        @Override
        public void pause(long ms) {
        }
    }

    static byte[] clip() {
        byte[] b = new byte[4096];
        Arrays.fill(b, (byte) 7);
        return b;
    }

    @Test
    public void soraStartsAJobWaitsForItAndSavesTheClip() throws Exception {
        VideoMaker.Source s = new VideoMaker.Source(VideoMaker.SORA, "OpenAI Sora", "https://api.openai.com/v1", "k", "sora-2");
        Fake net = new Fake().answer("{\"id\":\"video_1\",\"status\":\"queued\"}").answer("{\"id\":\"video_1\",\"status\":\"in_progress\"}")
                .answer("{\"id\":\"video_1\",\"status\":\"completed\"}").answer(clip());
        File out = new File(tmp.getRoot(), "c.mp4");
        VideoMaker.Result r = VideoMaker.animate(Arrays.asList(s), new byte[] {1, 2, 3}, "a plot at dawn", 5, true, out, net, 60_000);
        assertEquals(out, r.file);
        assertEquals(4096, out.length());
        assertEquals("POST https://api.openai.com/v1/videos", net.asked.get(0));
        assertEquals("GET https://api.openai.com/v1/videos/video_1/content", net.asked.get(3));
        assertTrue(net.lastBody.contains("name=\"size\"\r\n\r\n720x1280"));
        assertTrue(net.lastBody.contains("name=\"seconds\"\r\n\r\n8"));
        assertTrue(net.lastBody.contains("name=\"input_reference\"; filename=\"scene.jpg\""));
        assertEquals("Bearer k", net.headers.get(0)[1]);
    }

    @Test
    public void veoRunsALongJobAndAFailedOneFallsToTheNextSource() throws Exception {
        VideoMaker.Source sora = new VideoMaker.Source(VideoMaker.SORA, "OpenAI Sora", "https://api.openai.com/v1", "k", "sora-2");
        VideoMaker.Source veo = new VideoMaker.Source(VideoMaker.VEO, "Google Veo", VideoMaker.GEMINI_BASE, "g", "veo-3.0-fast-generate-001");
        Fake net = new Fake().answer("{\"error\":{\"message\":\"billing not active\"}}")
                .answer("{\"name\":\"models/veo/operations/7\"}").answer("{\"name\":\"models/veo/operations/7\",\"done\":false}")
                .answer("{\"done\":true,\"response\":{\"generateVideoResponse\":{\"generatedSamples\":[{\"video\":{\"uri\":\"https://x.test/v?alt=media\"}}]}}}")
                .answer(clip());
        File out = new File(tmp.getRoot(), "v.mp4");
        VideoMaker.Result r = VideoMaker.animate(Arrays.asList(sora, veo), new byte[] {1}, "p", 5, false, out, net, 60_000);
        assertEquals(out, r.file);
        assertEquals("Google Veo (veo-3.0-fast-generate-001)", r.made);
        assertEquals("POST " + VideoMaker.GEMINI_BASE + "/models/veo-3.0-fast-generate-001:predictLongRunning", net.asked.get(1));
        assertEquals("GET " + VideoMaker.GEMINI_BASE + "/models/veo/operations/7", net.asked.get(2));
        assertEquals("GET https://x.test/v?alt=media", net.asked.get(4));
        assertEquals("x-goog-api-key", net.headers.get(4)[0]);
        assertTrue(VideoMaker.veoBody("p", new byte[] {1}, false).contains("\"aspectRatio\":\"16:9\""));
    }

    @Test
    public void whyItFailedIsSaid() {
        VideoMaker.Source veo = new VideoMaker.Source(VideoMaker.VEO, "Google Veo", VideoMaker.GEMINI_BASE, "g", "veo");
        Fake net = new Fake().answer("{\"name\":\"op\"}").answer("{\"done\":true,\"response\":{\"generateVideoResponse\":{}}}");
        VideoMaker.Result r = VideoMaker.animate(Arrays.asList(veo), null, "p", 5, true, new File(tmp.getRoot(), "x.mp4"), net, 60_000);
        assertNull(r.file);
        assertTrue(r.error, r.error.contains("safety"));
        assertTrue(VideoMaker.animate(new ArrayList<VideoMaker.Source>(), null, "p", 5, true, null, net, 1).error.contains("AI providers"));
        assertTrue(VideoMaker.prompt("a road", "pan-left", "golden hour").contains("slow pan to the left"));
    }
}
