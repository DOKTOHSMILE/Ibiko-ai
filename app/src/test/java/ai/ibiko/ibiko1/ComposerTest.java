package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.FileInputStream;

import org.junit.Test;

/** Answers put together from facts: ages at events, who came first, the years between, comparisons, the most in a place. */
public class ComposerTest {
    private static Composer composer;

    static synchronized Composer c() throws Exception {
        if (composer == null) {
            BuiltIn b = new BuiltIn(new FileInputStream(ai.ibiko.PlainAsset.of("knowledge/world_facts.tsv")),
                    new FileInputStream(ai.ibiko.PlainAsset.of("knowledge/country_more.tsv")),
                    new FileInputStream(ai.ibiko.PlainAsset.of("knowledge/wikidata_facts.tsv")));
            final Encyclopedia e = new Encyclopedia(p -> {
                try {
                    return ai.ibiko.TestAssets.open(p);
                } catch (java.io.IOException x) {
                    return null;
                }
            });
            new ai.ibiko.ibiko1.words.Meanings(ai.ibiko.ibiko1.words.MeaningIndex.of(ai.ibiko.PlainAsset.of("knowledge/lexicon.tsv")));
            composer = new Composer(b, e::find); // events are read from the encyclopedia, not listed
        }
        return composer;
    }

    private static String a(String q) throws Exception {
        Reasoner.Result r = c().answer(q);
        System.out.println("Q " + q + "\n  -> " + (r == null ? null : r.text) + (r == null ? "" : "\n     " + r.steps));
        return r == null ? null : r.text;
    }

    @Test
    public void thingsAreComparedAndRanked() throws Exception {
        assertTrue(a("Which is longer, the Niger or the Nile?").startsWith("Nile is longer: Nile 6,650 km, Niger River 4,180 km"));
        assertTrue(a("Which is higher, Mount Kilimanjaro or Mount Kenya?").startsWith("Mount Kilimanjaro is higher"));
        assertTrue(a("Which is bigger, Lagos or Kano?").startsWith("Lagos is bigger"));
        assertTrue(a("What is the longest river in Nigeria?").contains("is Niger River (4,180 km)"));
        assertTrue(a("What is the highest mountain in Tanzania?").contains("is Mount Kilimanjaro (5,895 m)"));
        assertTrue(a("What is the biggest city in Nigeria?").contains("is Lagos"));
    }

    @Test
    public void aChainReadsThePersonFirst() throws Exception {
        assertTrue(a("When was the inventor of the telephone born?").contains("Alexander Graham Bell was born on 3 March 1847"));
        assertTrue(a("How old was the inventor of the telephone when he invented it?").contains("was about 29 when the telephone was invented"));
    }

    @Test
    public void whatItCantPutTogetherIsLeftToTheRest() throws Exception {
        assertNull(a("What is the capital of Ghana?"));
        assertNull(a("How old is the universe?"));
        assertNull("two countries: the reasoner over countries", a("Which is bigger, Nigeria or Ghana?"));
        assertNull("no date for the radio: nothing made up", a("Which came first, the telephone or the radio?"));
        assertNull(a("How long is the Niger River?"));
        assertEquals(1930, Composer.date("16 November 1930").y);
        assertEquals(11, Composer.date("16 November 1930").m);
        assertEquals(-3000, Composer.date("3000 BC").y);
        assertNull(Composer.date("12"));
    }
}
