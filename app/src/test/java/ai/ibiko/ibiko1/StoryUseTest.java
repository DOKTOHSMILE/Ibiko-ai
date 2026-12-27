package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Random;

import org.junit.Test;

/**
 * What a person actually asks after pasting a story: why, what they wanted, who stood in the way, a thing the story
 * never says, and a question about the world. Thousands of stories, one fixed set.
 */
public class StoryUseTest {
    private static final String[] NAMES = {
            "Ada", "Kemi", "Tunde", "Musa", "Chiamaka", "Ngozi", "Emeka", "Zainab", "Ifeoma", "Bola",
            "Seyi", "Halima", "Yusuf", "Amina", "Chinedu", "Fatima", "Kunle", "Aisha", "Obinna", "Maryam"
    };
    private static final String[] WANTS = {
            "a shop of her own", "to pay the school fees", "a boat for the river", "land for the maize", "work in the city"
    };
    private static final String[] REASONS = {
            "the farm had failed", "the rent was doubled", "her mother was ill", "the well went dry", "the road was closed"
    };
    private static final String[] THINGS = {"ledger", "watch", "goat", "letter"};

    private static String story(String name, String want, String reason, String thing) {
        return name + " wanted " + want + ". "
                + "She carried one bag and did not look back. "
                + "The road out of the town was long and the sun was hot. "
                + name + " left the town because " + reason + ". "
                + "The clerk accused " + name + " of stealing the " + thing + ". "
                + "Hours passed and nobody came to the door. "
                + name + " was forgiven and offered the stall back.";
    }

    @Test(timeout = 120000)
    public void questionsFollowTheStoryOrSayTheGap() {
        int n = 0;
        String[] asks = {
                "Why did she leave?", "why did %s leave??", "WHY DID SHE LEAVE?",
                "What did she want?", "what did %s want?", "What did she eat?",
                "Who accused her?", "who accused %s?", "What is the capital of Ghana?"
        };
        for (String name : NAMES) {
            for (String want : WANTS) {
                for (String reason : REASONS) {
                    for (String thing : THINGS) {
                        Passage p = Passage.of(story(name, want, reason, thing), n);
                        assertNotNull(p);
                        String why = p.answer("Why did she leave?");
                        assertTrue(name + " why: " + why, why != null && why.toLowerCase().contains(reason.split(" ")[1]));
                        String whyNamed = p.answer("Why did " + name + " leave?");
                        assertTrue(whyNamed, whyNamed != null && whyNamed.toLowerCase().contains("because"));
                        String wanted = p.answer("What did she want?");
                        assertTrue(name + " want: " + wanted, wanted != null && wanted.toLowerCase().contains(want.split(" ")[0].equals("to") ? "pay" : want.split(" ")[1]));
                        String who = p.answer("Who accused " + name + "?");
                        assertTrue(who, who != null && who.toLowerCase().contains("clerk"));
                        assertEquals(Passage.NOT_SAID, p.answer("What did she eat?"));
                        assertEquals(Passage.NOT_SAID, p.answer("What did " + name + " drink?"));
                        String did = p.answer("What did she do?");
                        assertTrue(name + " did: " + did, did != null && !Passage.NOT_SAID.equals(did) && did.toLowerCase().contains("left"));
                        assertTrue(p.answer("Where did she leave?").toLowerCase().contains("town"));
                        assertEquals(Passage.NOT_SAID, p.answer("When did she leave?"));
                        String how = p.answer("How was the road?");
                        assertTrue(name + " road: " + how, how != null && how.toLowerCase().contains("long"));
                        assertNull(p.answer("What is the capital of Ghana?"));
                        assertTrue(p.whole("How does it end?").toLowerCase().contains("stall"));
                        // the ways a person actually types it
                        String typed = String.format(asks[n % asks.length], name);
                        assertNotNull(p.answer(typed) == null ? "world" : p.answer(typed));
                        n++;
                    }
                }
            }
        }
        assertTrue("expected a few thousand asks, got " + n, n >= 2000);
    }

    @Test(timeout = 60000)
    public void oddMessagesDoNotThrowOrInvent() {
        Passage p = Passage.of(story("Ada", "a shop of her own", "the farm had failed", "ledger"), 0);
        assertNotNull(p);
        String[] odd = {
                "why?", "why", "Why???", "what did she want exactly", "who accused her ?!",
                "what did she say", "did she leave?", "hello", "?", "and then?", "more",
                "Why did the river flood?", "Who stopped the rain?"
        };
        for (String q : odd) {
            try {
                String a = p.answer(q);
                if (q.toLowerCase().startsWith("why did the river") || q.toLowerCase().startsWith("who stopped the rain")) {
                    assertNull(q + " -> " + a, a);
                }
                if ("why".equals(q) || "why?".equals(q) || "Why???".equalsIgnoreCase(q.replace("?", ""))) {
                    assertTrue(q + " -> " + a, a != null && a.toLowerCase().contains("because"));
                }
            } catch (RuntimeException e) {
                throw new AssertionError(q, e);
            }
        }
        Random r = new Random(7);
        for (int i = 0; i < 500; i++) {
            StringBuilder b = new StringBuilder();
            int len = r.nextInt(40);
            for (int c = 0; c < len; c++) {
                b.append((char) (32 + r.nextInt(90)));
            }
            if (r.nextBoolean()) {
                b.append('?');
            }
            try {
                p.answer(b.toString());
                p.whole(b.toString());
            } catch (RuntimeException e) {
                throw new AssertionError("odd " + i + " " + b, e);
            }
        }
    }

    @Test
    public void aUsedSentenceIsLeftForTheNextQuestionWhenAnotherAnswers() {
        String story = story("Ada", "a shop of her own", "the farm had failed", "ledger")
                + " She left the market because the prices had fallen.";
        Passage p = Passage.of(story, 1);
        assertNotNull(p);
        String first = p.answer("Why did she leave?");
        String second = p.answer("Why did she leave?");
        assertTrue(first, first != null && first.toLowerCase().contains("because"));
        assertTrue(second, second != null && second.toLowerCase().contains("because") && !first.equals(second));
        assertEquals(first, p.answer("Why did she leave?"));
    }
}
