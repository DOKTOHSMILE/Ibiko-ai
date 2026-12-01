package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ai.ibiko.ibiko1.formulas.Truth;

/**
 * The training set made from Ibiko's own checked knowledge. Also the way to build it on a computer:
 * {@code IBIKO_TRAINING_OUT=/some/dir ./gradlew :app:testDebugUnitTest --tests '*TrainingSetTest*'} writes
 * train.jsonl, test.jsonl and report.txt there.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TrainingSetTest {
    /** The Settings export (0.99.736 ran out of memory there): it finishes, and its progress only goes forward to 100%. */
    @Test(timeout = 600000)
    public void settingsExportShowsItsProgressAndFinishes() throws Exception {
        java.util.function.Function<String, java.io.InputStream> was = Plug.asset;
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        try {
            Store.reset();
            File files = Files.createTempDirectory("export").toFile();
            Ibiko1.warm(files);
            File brain = new File(files, "brain");
            brain.mkdirs();
            final java.util.List<Integer> percents = new java.util.ArrayList<Integer>();
            final java.util.List<String> parts = new java.util.ArrayList<String>();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            long start = System.currentTimeMillis();
            TrainingSet set = TrainingSet.write(brain, out, (part, percent, written) -> {
                percents.add(percent);
                parts.add(part);
            });
            System.out.println("export: " + set.total() + " examples in " + (System.currentTimeMillis() - start) + " ms");
            assertTrue(set.total() > 1000);
            for (int i = 1; i < percents.size(); i++) {
                assertTrue("went back at " + parts.get(i), percents.get(i) >= percents.get(i - 1));
            }
            assertEquals(Integer.valueOf(100), percents.get(percents.size() - 1));
            assertTrue(parts.contains("Built-in facts"));
        } finally {
            Plug.asset = was;
            Store.reset();
        }
    }

    @Test(timeout = 600000)
    public void everySourceGivesCheckedExamplesWithATestSetHeldBack() throws Exception {
        java.util.function.Function<String, java.io.InputStream> was = Plug.asset;
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        try {
            Store.reset();
            File files = Files.createTempDirectory("training").toFile();
            Ibiko1.warm(files);
            String outDir = System.getenv("IBIKO_TRAINING_OUT");
            ByteArrayOutputStream train = new ByteArrayOutputStream(), test = new ByteArrayOutputStream();
            List<Truth.Witness> w = new java.util.ArrayList<Truth.Witness>();
            w.add(Ibiko1.builtIn()::check);
            TrainingSet set = new TrainingSet(train, test, w);
            set.builtIn(Ibiko1.builtIn());
            java.io.InputStream sayings = TextCode.open(Plug.asset, "knowledge/language/expressions.tsv");
            set.sayings(new ai.ibiko.ibiko1.formulas.Expressions(sayings).all());
            set.phrasalVerbs();
            set.figures(TextCode.open(Plug.asset, "knowledge/language/figures.tsv"));
            set.percentages();
            set.corrections(Ibiko1.builtIn());
            System.out.println(set.summary());

            for (String source : new String[]{"built-in facts", "sayings", "phrasal verbs", "figures of speech", "percentages", "truth corrections"}) {
                TrainingSet.Count c = set.report.get(source);
                assertTrue(source + ": " + c, c != null && c.kept > 20);
            }
            String all = train.toString("UTF-8"), held = test.toString("UTF-8");
            assertTrue(held.length() > 0);
            // every line is one chat; no question twice, and none both trained on and held back
            Set<String> questions = new HashSet<String>();
            int lines = 0;
            for (String l : (all + held).split("\n")) {
                assertTrue(l, l.startsWith("{\"messages\":[{\"role\":\"user\",\"content\":\"") && l.endsWith("\"}]}"));
                assertTrue("repeated: " + l, questions.add(l.substring(0, l.indexOf("\"},{\"role\":\"assistant\""))));
                lines++;
            }
            assertEquals(set.total(), lines);
            // the facts are the reader's own answers; corrections say the right capital; the maths is right
            assertTrue(all + held, (all + held).contains("What is the capital of Nigeria?\"},{\"role\":\"assistant\",\"content\":\"The capital of Nigeria is Abuja."));
            assertTrue((all + held).contains("15% of 840 is 126. Working: 15 ÷ 100 × 840 = 126."));
            assertTrue((all + held).contains("12.5% of 1,200 is 150."));
            assertTrue((all + held).matches("(?s).*Is it true that the capital of [^\"]+ is [^\"]+\\?\"\\},\\{\"role\":\"assistant\",\"content\":\"No\\. The capital of .*"));
            assertTrue((all + held).contains("“Give up” means to stop trying"));

            if (outDir != null && !outDir.isEmpty()) {
                File dir = new File(outDir);
                dir.mkdirs();
                write(new File(dir, "train.jsonl"), all);
                write(new File(dir, "test.jsonl"), held);
                write(new File(dir, "report.txt"), set.summary() + "\n");
            }
        } finally {
            Plug.asset = was;
            Store.reset();
        }
    }

    /**
     * The largest set Ibiko can make, only when asked ({@code IBIKO_TRAINING_FULL=/some/dir}): every built-in fact,
     * the whole dictionary, and the encyclopedia in a file of its own (CC BY-SA, share-alike).
     */
    @Test(timeout = 3600000)
    public void theFullSet() throws Exception {
        String outDir = System.getenv("IBIKO_TRAINING_FULL");
        org.junit.Assume.assumeTrue(outDir != null && !outDir.isEmpty());
        java.util.function.Function<String, java.io.InputStream> was = Plug.asset;
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        File dir = new File(outDir);
        dir.mkdirs();
        int perKind = TrainingSet.perKind;
        try (OutputStream train = new java.io.BufferedOutputStream(new FileOutputStream(new File(dir, "ibiko-training.jsonl")));
             OutputStream test = new java.io.BufferedOutputStream(new FileOutputStream(new File(dir, "ibiko-test.jsonl")));
             OutputStream wiki = new java.io.BufferedOutputStream(new FileOutputStream(new File(dir, "ibiko-training-encyclopedia-cc-by-sa.jsonl")));
             OutputStream wikiTest = new java.io.BufferedOutputStream(new FileOutputStream(new File(dir, "ibiko-test-encyclopedia-cc-by-sa.jsonl")))) {
            Store.reset();
            File files = Files.createTempDirectory("training").toFile();
            Ibiko1.warm(files);
            TrainingSet.perKind = Integer.MAX_VALUE;
            List<Truth.Witness> w = new java.util.ArrayList<Truth.Witness>();
            w.add(Ibiko1.builtIn()::check);
            TrainingSet set = new TrainingSet(train, test, w);
            set.builtIn(Ibiko1.builtIn());
            set.dictionary(ai.ibiko.ibiko1.words.MeaningIndex.of(ai.ibiko.PlainAsset.of("knowledge/lexicon.tsv")));
            set.sayings(new ai.ibiko.ibiko1.formulas.Expressions(TextCode.open(Plug.asset, "knowledge/language/expressions.tsv")).all());
            set.phrasalVerbs();
            set.figures(TextCode.open(Plug.asset, "knowledge/language/figures.tsv"));
            set.percentages();
            set.corrections(Ibiko1.builtIn());
            TrainingSet more = new TrainingSet(wiki, wikiTest, w);
            more.encyclopedia(new Encyclopedia());
            write(new File(dir, "report.txt"), set.summary() + "\n\nSeparate file (CC BY-SA 4.0, share-alike):\n" + more.summary() + "\n");
            System.out.println(set.summary() + "\n" + more.summary());
        } finally {
            TrainingSet.perKind = perKind;
            Plug.asset = was;
            Store.reset();
        }
    }

    private static void write(File f, String s) throws java.io.IOException {
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        }
    }
}
