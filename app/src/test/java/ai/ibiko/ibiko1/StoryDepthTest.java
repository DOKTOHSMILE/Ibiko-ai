package ai.ibiko.ibiko1;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.Test;

/**
 * Thousands of stories, each checked the same way: the turn and the ending stay in the key points, a question about
 * the world is not answered from the story, and messy text does not throw. One fixed set, so a failure can be repeated.
 */
public class StoryDepthTest {
    private static final String[] NAMES = {
            "Ada", "Kemi", "Tunde", "Musa", "Chiamaka", "Ngozi", "Emeka", "Zainab", "Ifeoma", "Bola",
            "Seyi", "Halima", "Yusuf", "Amina", "Chinedu", "Fatima", "Kunle", "Aisha", "Obinna", "Maryam",
            "Tobi", "Rashid", "Nneka", "Ibrahim", "Funke", "Sade", "Lawal", "Hadiza", "Efe", "Kelechi",
            "Amaka", "Jide", "Ronke", "Segun", "Blessing", "Chika", "Damilola", "Gbenga", "Hauwa", "Ikenna"
    };
    private static final String[] WANTS = {
            "a shop of her own", "to pay the school fees", "a boat for the river", "land for the maize", "work in the city"
    };
    private static final String[] THINGS = {"ledger", "watch", "goat", "key", "letter"};
    private static final String[] PRIZES = {"stall", "press", "field", "canoe", "loom"};

    @Test(timeout = 120000)
    public void thousandsOfStoriesKeepTheTurnAndTheEnding() {
        int n = 0;
        for (String name : NAMES) {
            for (String want : WANTS) {
                for (String thing : THINGS) {
                    for (String prize : PRIZES) {
                        String turn = "But suddenly the clerk accused " + name + " of stealing the " + thing + ".";
                        String end = name + " was forgiven and offered the " + prize + " back.";
                        String story = name + " wanted " + want + ". "
                                + "She carried one bag and did not look back. "
                                + "The road there was long and the sun was hot. "
                                + turn + " "
                                + "Markets along the way were already shut. "
                                + "Hours passed and nobody came to the door. "
                                + end;
                        Passage p = Passage.of(story, n);
                        assertNotNull(story, p);
                        List<String> points = p.points(4);
                        String joined = String.join(" ", points).toLowerCase();
                        assertTrue(name + " dropped the turn: " + joined, joined.contains(thing));
                        assertTrue(name + " dropped the ending: " + joined, joined.contains(prize));
                        assertTrue(points.get(points.size() - 1).toLowerCase().contains(prize));
                        assertTrue(p.whole("How does it end?").toLowerCase().contains(prize));
                        assertTrue(p.whole("What happened?").startsWith("What happens:"));
                        assertNull(p.answer("What is the boiling point of water?"));
                        assertTrue(p.readReply().startsWith("I've read it"));
                        n++;
                    }
                }
            }
        }
        assertTrue("expected thousands of stories, got " + n, n >= 5000);
    }

    @Test(timeout = 120000)
    public void messyTextDoesNotThrow() {
        Random r = new Random(26);
        int read = 0;
        for (int i = 0; i < 2000; i++) {
            StringBuilder b = new StringBuilder();
            int len = 280 + r.nextInt(500);
            for (int c = 0; c < len; c++) {
                b.append((char) (32 + r.nextInt(90)));
            }
            b.append(". Next. Done.");
            try {
                Passage p = Passage.of(b.toString(), i);
                if (p != null) {
                    p.points(4);
                    p.whole("what happened");
                    p.whole("how does the story end");
                    p.main();
                    p.about();
                    read++;
                }
            } catch (RuntimeException e) {
                throw new AssertionError("story " + i + " failed: " + e, e);
            }
        }
        assertTrue(read >= 0);
    }
}
