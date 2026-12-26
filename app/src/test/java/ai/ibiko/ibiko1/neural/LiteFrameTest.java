package ai.ibiko.ibiko1.neural;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import ai.ibiko.ibiko1.Plug;
import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The lightweight on-device model: frozen match until it is taught, then a clipped head, kept on disk. */
public class LiteFrameTest {
    private java.util.function.Function<String, java.io.InputStream> was;

    @Before
    public void load() {
        was = Plug.asset;
        Plug.asset = path -> {
            try {
                return new FileInputStream(new File("src/main/assets/" + path));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        Neural.reset();
    }

    @After
    public void restore() {
        Plug.asset = was;
        Neural.reset();
    }

    @Test
    public void untrainedScoreIsTheFrozenMatch() {
        Neural n = Neural.get();
        assertNotNull(n);
        LiteFrame frame = new LiteFrame(n, null);
        String q = "how much did the firm earn";
        String a = "the firm earned two million dollars";
        assertTrue(frame.untrained());
        assertEquals(n.attention.match(q, a), frame.score(q, a), 1e-9);
        assertEquals(a, frame.best(q, Arrays.asList("the river flooded the bank", a), -2));
    }

    @Test
    public void aRightAnswerRaisesThatScoreAndIsReloaded() throws Exception {
        Neural n = Neural.get();
        File dir = Files.createTempDirectory("lite").toFile();
        LiteFrame frame = new LiteFrame(n, dir);
        String q = "how much did the firm earn";
        String good = "the firm earned two million dollars";
        double before = frame.score(q, good);
        frame.learn(q, good, true);
        assertTrue(frame.score(q, good) > before);
        assertTrue(!frame.untrained());
        LiteFrame again = new LiteFrame(n, dir);
        assertEquals(frame.score(q, good), again.score(q, good), 1e-6);
    }

    @Test
    public void aWrongAnswerLowersThatScore() {
        Neural n = Neural.get();
        LiteFrame frame = new LiteFrame(n, null);
        String q = "where is the river";
        String bad = "the bank holds the money";
        double before = frame.score(q, bad);
        frame.learn(q, bad, false);
        assertTrue(frame.score(q, bad) < before);
    }

    @Test
    public void contextStaysShortAndFollowsTheLastTurn() {
        Neural n = Neural.get();
        LiteFrame frame = new LiteFrame(n, null);
        frame.hear("user", "Nelson Mandela was born in 1918");
        frame.hear("ibiko", "He was born in Mvezo.");
        float[] v = frame.encode("when was he born");
        assertNotNull(v);
        assertEquals(n.embeddings.dims, v.length);
        assertEquals(2, frame.context().size());
        for (int i = 0; i < 20; i++) {
            frame.hear("user", "turn " + i + " about lagos");
        }
        assertEquals(LiteFrame.CONTEXT, frame.context().size());
    }

    @Test
    public void nearestIsTheSameFromSeveralThreads() throws Exception {
        Neural n = Neural.get();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            java.util.List<Future<String>> all = new java.util.ArrayList<Future<String>>();
            for (int i = 0; i < 4; i++) {
                all.add(pool.submit(() -> n.embeddings.nearest("doctor", 1).get(0)));
            }
            String first = all.get(0).get();
            assertNotNull(first);
            for (Future<String> f : all) {
                assertEquals(first, f.get());
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
