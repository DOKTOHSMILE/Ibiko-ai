package ai.ibiko.ibiko1.neural;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.BeforeClass;
import org.junit.Test;

import ai.ibiko.ibiko1.TextCode;

/** Ibiko's own tokenizer (v2), measured against the current BPE on the same words: it only replaces it if it is better. */
public class IbikoTokenizerTest {
    private static Tokenizer bpe;
    private static IbikoTokenizer v2;

    private static InputStream asset(String path) {
        try {
            return new FileInputStream(new File("src/main/assets/" + path));
        } catch (java.io.IOException e) {
            return null;
        }
    }

    @BeforeClass
    public static void build() throws Exception {
        bpe = Tokenizer.read(asset("knowledge/neural/bpe.ibk"));
        Embeddings e = Embeddings.read(asset("knowledge/neural/vectors.ibk"), bpe);
        List<String> words = new ArrayList<String>(e.words());
        // the words the dictionary lacks (Nigerian English words among them): whole tokens too
        try (BufferedReader r = new BufferedReader(new InputStreamReader(TextCode.open(IbikoTokenizerTest::asset,
                "knowledge/lexicon_more.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String w = line.split("\t")[0].trim();
                if (!w.isEmpty() && !w.contains(" ")) {
                    words.add(w);
                }
            }
        }
        Set<String> units = new LinkedHashSet<String>(ai.ibiko.ibiko1.language.PhrasalVerbs.TABLE_KEYS());
        units.addAll(Arrays.asList("chinua achebe", "raining cats and dogs", "break the ice", "no wahala", "thank you"));
        v2 = new IbikoTokenizer(words, units, bpe);
    }

    @Test
    public void losslessOnAnyText() {
        String[] texts = {"The capital of Nigeria is Abuja.", "  two  spaces,\nnew lines\tand tabs  ", "No wahala! Please, how is it going? 😅",
            "iPhone 15 costs ₦1,250,000.50 (about $800).", "UNHAPPINESS and unhappiness and Unhappiness", "Ẹ jọ̀ọ́, ṣé o wà?",
            "e-mail, don't, rock'n'roll — “quotes”", "", "x", "1234567890", "running, making, happiest, carefully, rebuilt"};
        for (String t : texts) {
            assertEquals(t, v2.decode(v2.encode(t)));
        }
    }

    @Test
    public void caseAndSpaceAreFlagsNotNewWords() {
        List<IbikoTokenizer.Token> a = v2.encode("the"), b = v2.encode("The"), c = v2.encode(" THE x");
        assertEquals(a.get(0).id, b.get(0).id);
        assertEquals(a.get(0).id, c.get(0).id);
        assertEquals(IbikoTokenizer.CAPITAL, b.get(0).kase);
        assertTrue(c.get(0).space);
    }

    @Test
    public void unitsWholeWordsWordPartsAndDigits() {
        assertEquals(1, v2.encode("give up").size());
        assertEquals(1, v2.encode("Chinua Achebe").size());
        assertEquals(1, v2.encode("raining cats and dogs").size());
        for (String w : new String[]{"wahala", "japa"}) {
            assertEquals(w + " whole: " + v2.encode(w), 1, v2.encode(w).size());
        }
        assertEquals("a known word stays whole", 1, v2.encode("unhappiness").size());
        assertEquals("the longest known root: fewer tokens", "[un-, happiness]", String.valueOf(v2.parts("unhappiness")));
        for (String w : new String[]{"rebuilding", "carefully", "running", "making", "unfriendliness", "replayable", "overthinking"}) {
            System.out.println("PARTS " + w + " = " + v2.parts(w) + " encoded " + v2.encode(w));
        }
        assertEquals("[re-, building]", String.valueOf(v2.parts("rebuilding")));
        // a word outside the vocabulary: split at its parts, and put back exactly
        List<IbikoTokenizer.Token> made = v2.encode("Unfriendlinesses");
        assertEquals("Unfriendlinesses", v2.decode(made));
        assertEquals("1234 is four digits", 4, v2.encode("1234").size());
    }

    private static String pieces(String w) {
        List<String> p = new ArrayList<String>();
        for (IbikoTokenizer.Token t : v2.encode(w)) {
            p.add(t.piece);
        }
        return p.toString();
    }

    static final String ENGLISH = "The government announced that the unemployment rate had fallen sharply after the rebuilding programme "
            + "was carefully extended to rural communities where farmers were struggling with unpredictable harvests and rising prices";
    static final String NIGERIAN = "The oga at the market said there was no wahala with the delivery, but the danfo was late again, "
            + "so we bought jollof and suya, and the okada man promised to come back tomorrow";

    /** Tokens a tokenizer needs per word of a text (lower is better: less to compute, more context in the same window). */
    private static double bpePerWord(String text) {
        List<String> words = Tokenizer.words(text);
        return (double) bpe.tokens(text).size() / words.size();
    }

    private static double v2PerWord(String text) {
        List<String> words = Tokenizer.words(text);
        return (double) v2.encode(String.join(" ", words)).size() / words.size();
    }

    @Test
    public void fewerTokensPerWordThanBpe() {
        double be = bpePerWord(ENGLISH), ve = v2PerWord(ENGLISH), bp = bpePerWord(NIGERIAN), vp = v2PerWord(NIGERIAN);
        System.out.printf("tokens per word  English: BPE %.2f, v2 %.2f   Nigerian English: BPE %.2f, v2 %.2f%n", be, ve, bp, vp);
        assertTrue("English " + ve + " vs " + be, ve <= be);
        assertTrue("Nigerian English " + vp + " vs " + bp, vp <= bp);
    }

    /** Words with their real part boundaries (character positions). */
    static final String[][] GOLD = {{"unkind", "2"}, {"kindness", "4"}, {"rebuilding", "2,7"}, {"disagreement", "3,8"}, {"hopeless", "4"},
        {"careless", "4"}, {"misread", "3"}, {"overcook", "4"}, {"joyful", "3"}, {"darkness", "4"}, {"playful", "4"}, {"unclear", "2"},
        {"replay", "2"}, {"useless", "3"}, {"helpful", "4"}, {"slowly", "4"}, {"thankful", "5"}, {"unhappiness", "2,7"}, {"carefully", "4,7"},
        {"reconnecting", "2,9"}, {"unfriendly", "2,8"}, {"preheating", "3,7"}, {"unbreakable", "2,7"}, {"nonstop", "3"}};

    @Test
    public void splitsFallOnRealWordParts() {
        int bOk = 0, bAll = 0, vOk = 0, vAll = 0;
        for (String[] g : GOLD) {
            Set<Integer> gold = new LinkedHashSet<Integer>();
            for (String n : g[1].split(",")) {
                gold.add(Integer.parseInt(n));
            }
            int at = 0;
            List<String> bp = bpe.pieces(g[0]);
            for (int k = 0; k + 1 < bp.size(); k++) {
                at += bp.get(k).replace(Tokenizer.END, "").length();
                bAll++;
                bOk += gold.contains(at) ? 1 : 0;
            }
            List<IbikoTokenizer.Token> toks = v2.encode(g[0]);
            StringBuilder built = new StringBuilder();
            List<IbikoTokenizer.Token> sofar = new ArrayList<IbikoTokenizer.Token>();
            for (int k = 0; k + 1 < toks.size(); k++) {
                sofar.add(toks.get(k));
                built.setLength(0);
                built.append(v2.decode(sofar));
                // a boundary is where the next part starts in the finished word: the shared length so far
                String full = g[0];
                int b = 0;
                while (b < built.length() && b < full.length() && built.charAt(b) == full.charAt(b)) {
                    b++;
                }
                vAll++;
                vOk += gold.contains(b) ? 1 : 0;
            }
        }
        double bPrec = bAll == 0 ? 1 : (double) bOk / bAll, vPrec = vAll == 0 ? 1 : (double) vOk / vAll;
        System.out.printf("splits on real word parts: BPE %d/%d (%.0f%%), v2 %d/%d (%.0f%%)%n", bOk, bAll, bPrec * 100, vOk, vAll, vPrec * 100);
        assertTrue(vPrec + " vs " + bPrec, vPrec > bPrec);
    }
}
