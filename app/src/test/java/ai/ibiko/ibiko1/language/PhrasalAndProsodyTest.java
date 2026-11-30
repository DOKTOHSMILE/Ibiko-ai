package ai.ibiko.ibiko1.language;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import ai.ibiko.ibiko1.formulas.Expressions;

/** Phrasal verbs read as units, sayings taught in the chat, and sarcasm heard in a flat, slow voice. */
public class PhrasalAndProsodyTest {
    private static String phrases(String s) {
        List<String> out = new ArrayList<String>();
        for (PhrasalVerbs.Found f : PhrasalVerbs.in(s)) {
            out.add(f.phrase);
        }
        return String.join(", ", out);
    }

    @Test
    public void phrasalVerbsAreOneUnitInAnyForm() {
        assertEquals("give up", phrases("She gave up smoking last year."));
        assertEquals("give up", phrases("Don't give up!"));
        assertEquals("turn off", phrases("Please turn it off."));
        assertEquals("pick up", phrases("I picked the kids up at noon."));
        assertEquals("look forward to", phrases("I'm looking forward to the trip."));
        assertEquals("look after", phrases("Who looks after the baby?"));
        assertEquals("run out of, put up with", phrases("We ran out of fuel, and I can't put up with this."));
        assertEquals("", phrases("He looked at the sky."));
        assertTrue(PhrasalVerbs.in("They called off the match.").get(0).meaning.contains("cancel"));
        Language l = new Language(null, null, null, null);
        assertTrue(l.reply("What does the phrasal verb \"call off\" mean?", null).contains("cancel"));
        assertTrue(l.read("She gave up.", null).steps().toString().contains("stop trying"));
    }

    @Test
    public void aSayingTaughtIsReadWholeFromThenOn() {
        Expressions e = new Expressions(null);
        assertNull(e.sayingIn("Make we chop life this weekend"));
        assertTrue(e.learn("chop life", "enjoy life to the full"));
        assertEquals("enjoy life to the full", e.sayingIn("Make we chop life this weekend")[1]);
        assertFalse("one word isn't a saying", e.learn("wahala", "trouble"));
        Figures f = new Figures(null, e, null);
        assertEquals(Figures.Kind.IDIOM, f.find("Make we chop life this weekend", null).get(0).kind);
    }

    @Test
    public void flatSlowPraiseLeansSarcastic() {
        List<Float> flat = new ArrayList<Float>(), lively = new ArrayList<Float>();
        for (int i = 0; i < 20; i++) {
            flat.add(0.40f + (i % 2) * 0.02f);
            lively.add(i % 2 == 0 ? 0.2f : 0.9f);
        }
        Prosody.Delivery deadpan = Prosody.of(flat, 2500, 2), glad = Prosody.of(lively, 800, 2);
        assertTrue(deadpan.deadpan());
        assertFalse(glad.deadpan());
        assertNull("too little heard", Prosody.of(Arrays.asList(0.5f), 100, 1));
        Figures figures = new Figures(null, null, null);
        Prosody.heard("Oh great", deadpan);
        assertTrue("said flat and slow: sarcastic, with nothing bad mentioned", figures.find("Oh great.", null).toString().contains("SARCASM"));
        Prosody.heard("Oh great", glad);
        assertFalse("said brightly: glad", figures.find("Oh great.", null).toString().contains("SARCASM"));
        Prosody.heard("something else", deadpan);
        assertFalse("typed, not heard: the words alone decide", figures.find("Oh great.", null).toString().contains("SARCASM"));
    }
}
