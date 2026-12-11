package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Ibiko v1 taught from a training file: kept, found in other words, never across different numbers, and answered. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TaughtTest {
    private static final class Chat implements Ibiko1.Host {
        final List<String> said = Collections.synchronizedList(new ArrayList<String>());
        @Override public String persona() { return "talk"; }
        @Override public void step(String step) { }
        @Override public void stepsDone() { }
        @Override public void say(String persona, String text) { said.add(text); }
        @Override public void askRating(String question, String answer) { }
        @Override public void noRating(String text) { }
        @Override public boolean ratingWaiting() { return false; }
        @Override public void clearRating() { }
        @Override public boolean online() { return false; }
        @Override public String sum(String message) { return null; }
        @Override public String recallTalk(String question) { return null; }
        @Override public void learnTalk(String question, String answer) { }
        @Override public void forgetTalk(String question) { }
        @Override public int talkSize() { return 0; }
        @Override public int shapes() { return 0; }
        @Override public List<String> aboutPilot() { return new ArrayList<String>(); }
        @Override public void answered(Ibiko1.How how) { }
        @Override public void note(String text) { }
        @Override public void later(Runnable r, long ms) { r.run(); }
        @Override public void onScreen(Runnable r) { r.run(); }
        @Override public android.content.Context context() { return RuntimeEnvironment.getApplication(); }
    }

    private static String ask(Ibiko1 brain, Chat chat, String q) throws InterruptedException {
        int n = chat.said.size();
        brain.answer(q);
        for (int i = 0; i < 600 && chat.said.size() == n; i++) {
            Thread.sleep(10);
        }
        return chat.said.size() > n ? chat.said.get(n) : null;
    }



    static String line(String q, String a) {
        return "{\"messages\":[{\"role\":\"user\",\"content\":" + org.json.JSONObject.quote(q) + "},{\"role\":\"assistant\",\"content\":"
                + org.json.JSONObject.quote(a) + "}]}\n";
    }

    @Test
    public void taughtFromAFileAndFoundAgain() throws Exception {
        File dir = Files.createTempDirectory("taught").toFile();
        String file = line("What is the Zorblax festival?", "The Zorblax festival is a made-up harvest celebration used in this test.")
                + line("What is 4385 times 27?", "4385 × 27 = 118,395.")
                + line("Search for the weather in Lagos", "\u00A7SR weather in Lagos\nI'll look that up.")
                + "{\"messages\":[{\"role\":\"user\",\"content\":\"a\"},{\"role\":\"assistant\",\"content\":\"b\"},{\"role\":\"user\",\"content\":\"c\"},{\"role\":\"assistant\",\"content\":\"d\"}]}\n"
                + "not json\n";
        Taught t = new Taught(new File(dir, "taught.ibk"));
        Taught.Report r = t.teach(new ByteArrayInputStream(file.getBytes(StandardCharsets.UTF_8)));
        assertEquals(2, r.taken);
        assertEquals(1, r.operatesApp);
        assertEquals(1, r.multiTurn);
        assertEquals(1, r.broken);
        assertNotNull(t.recall("what's the zorblax festival"));
        assertNotNull("other words", t.recall("Tell me about the Zorblax festival"));
        assertNotNull(t.recall("What is 4,385 times 27?"));
        assertNull("different numbers never match", t.recall("What is 4386 times 27?"));
        assertNull(t.recall("Search for the weather in Lagos"));
        assertNull("a name the taught question doesn't have", t.recall("What is the Bagida festival?"));
        // kept across a restart
        Taught again = new Taught(new File(dir, "taught.ibk"));
        assertEquals(2, again.size());
        assertTrue(again.recall("What is the Zorblax festival?").answer().contains("made-up harvest"));
    }

    @Test(timeout = 300000)
    public void ibikoV1AnswersFromWhatItWasTaught() throws Exception {
        java.util.function.Function<String, java.io.InputStream> was = Plug.asset;
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        Plug.web = Plug.NONE;
        try {
            Store.reset();
            File files = Files.createTempDirectory("taughtbrain").toFile();
            Ibiko1.warm(files);
            Taught.of(new File(files, "brain")).teach(new ByteArrayInputStream(
                    line("Who started the Kwaramba sum check?", "Teacher Kwaramba started the sum check, which says to check every sum twice: a made-up story for this test.")
                            .getBytes(StandardCharsets.UTF_8)));
            Chat chat = new Chat();
            Ibiko1 brain = new Ibiko1(chat, files);
            String r = ask(brain, chat, "Who started the Kwaramba sum check?");
            assertNotNull(r);
            assertTrue(r, r.contains("check every sum twice"));
        } finally {
            Plug.asset = was;
            Store.reset();
        }
    }

    @Test(timeout = 300000)
    public void aJokeDoesNotSpillIntoTheNextQuestion() throws Exception {
        java.util.function.Function<String, java.io.InputStream> was = Plug.asset;
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        Plug.web = Plug.NONE;
        try {
            Store.reset();
            File files = Files.createTempDirectory("jokebrain").toFile();
            Ibiko1.warm(files);
            Chat chat = new Chat();
            Ibiko1 brain = new Ibiko1(chat, files);
            brain.knowledge().confirm("Who looks after the school garden?", "Mr Okafor looks after the school garden on weekdays.");
            System.out.println("JOKE: " + ask(brain, chat, "Tell me a joke"));
            String r = ask(brain, chat, "Who looks after the school garden?");
            System.out.println("AFTER JOKE: " + r);
            assertTrue(r, r.contains("Mr Okafor"));
            // "the school" after a joke is still the school, not "Joke's garden"
            ask(brain, chat, "Tell me a joke");
            ask(brain, chat, "Who takes care of the school's garden?");
            java.lang.reflect.Field f = Ibiko1.class.getDeclaredField("asking");
            f.setAccessible(true);
            assertEquals("Who takes care of the school's garden?", f.get(brain));
        } finally {
            Plug.asset = was;
            Store.reset();
        }
    }

    @Test(timeout = 300000)
    public void letsDriveThenWhat() throws Exception {
        java.util.function.Function<String, java.io.InputStream> was = Plug.asset;
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        Plug.web = Plug.NONE;
        try {
            Store.reset();
            File files = Files.createTempDirectory("drivebrain").toFile();
            Ibiko1.warm(files);
            Chat chat = new Chat();
            Ibiko1 brain = new Ibiko1(chat, files);
            String drive = ask(brain, chat, "Let's drive");
            System.out.println("LET'S DRIVE: " + drive);
            assertTrue(drive, drive.startsWith("I can't drive") || drive.startsWith("Sounds good"));
            String what = ask(brain, chat, "What?");
            System.out.println("WHAT: " + what);
            assertTrue(what, !what.startsWith("Transport")); // said again, not a web search for "what transport"
            assertTrue(what, !what.contains("!.") && !what.contains("?."));
            String noted = ask(brain, chat, "Today is a good day");
            assertTrue(noted, noted.startsWith("Noted"));
            String unclear = ask(brain, chat, "What?");
            System.out.println("WHAT AFTER NOTED: " + unclear);
            assertTrue(unclear, unclear.startsWith("Sorry, I wasn't clear. About “Today is a good day”"));
            assertTrue(ask(brain, chat, "Let's talk").matches("(?s)^(Sure|I'm all ears).*"));
        } finally {
            Plug.asset = was;
            Store.reset();
        }
    }

    /** The real training file, when given (IBIKO_TAUGHT_FILE): how many are taught, and how fast a question is found. */
    @Test(timeout = 600000)
    public void theRealFile() throws Exception {
        String path = System.getenv("IBIKO_TAUGHT_FILE");
        org.junit.Assume.assumeTrue(path != null);
        java.util.function.Function<String, java.io.InputStream> was = Plug.asset;
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        ai.ibiko.ibiko1.neural.Neural.reset();
        File dir = Files.createTempDirectory("taughtreal").toFile();
        Taught t = new Taught(new File(dir, "taught.ibk"));
        long t0 = System.currentTimeMillis();
        Taught.Report r;
        try (java.io.InputStream in = new java.io.FileInputStream(path)) {
            r = t.teach(in);
        }
        long taught = System.currentTimeMillis() - t0;
        t0 = System.currentTimeMillis();
        t.makeVectors(true);
        long vectors = System.currentTimeMillis() - t0;
        t0 = System.currentTimeMillis();
        Taught loaded = new Taught(new File(dir, "taught.ibk"));
        loaded.makeVectors(true); // read back from taught.vec: nothing to make
        long load = System.currentTimeMillis() - t0;
        System.out.println("SIZES: taught.ibk " + new File(dir, "taught.ibk").length() + " bytes, taught.vec " + new File(dir, "taught.vec").length()
                + " bytes; vectors made in " + vectors + " ms");
        // calibration: reworded questions that should find their answer, and unrelated ones that shouldn't
        String[][] same = {{"How can I stop scammers stealing my password?", "phishing"}, {"Explain SWOT to me", "SWOT"},
                {"What's the meaning of giving up?", "give up"}, {"How do hackers get into databases through forms?", "SQL"},
                {"Ways to keep my Linux server safe", "Linux"}, {"I'm feeling really down today", "sad"}};
        String[] other = {"What colour is a banana?", "Who painted the Mona Lisa?", "How do I bake bread?", "What is the speed of light?"};
        for (String[] p : same) {
            Object[] c = loaded.closestByMeaning(p[0]);
            System.out.printf("  SAME  %.3f %s -> %s%n", c == null ? 0 : (Double) c[1], p[0], c == null ? "-" : ((Taught.Answer) c[0]).question());
        }
        for (String q : other) {
            Object[] c = loaded.closestByMeaning(q);
            System.out.printf("  OTHER %.3f %s -> %s%n", c == null ? 0 : (Double) c[1], q, c == null ? "-" : ((Taught.Answer) c[0]).question());
        }
        String[] qs = {"Which state is Bagida in?", "What does the phrasal verb “give up” mean?", "How do I protect against phishing?",
                "What is a SWOT analysis?", "Write a Python function to check whether a number is prime.", "What is the capital of Nigeria?"};
        t0 = System.currentTimeMillis();
        int found = 0;
        for (int i = 0; i < 20; i++) {
            for (String q : qs) {
                found += loaded.recall(q) != null ? 1 : 0;
            }
        }
        long each = (System.currentTimeMillis() - t0) / (20 * qs.length);
        System.out.println("TAUGHT: " + r.said() + " in " + taught + " ms; loaded " + loaded.size() + " in " + load + " ms; " + each
                + " ms a question; found " + found / 20 + "/" + qs.length);
        for (String q : qs) {
            Taught.Answer a = loaded.recall(q);
            System.out.println("  " + q + " -> " + (a == null ? "(none)" : a.answer().substring(0, Math.min(100, a.answer().length()))));
        }
        assertTrue(each < 50);
        Plug.asset = was;
    }

    /**
     * A big training file (IBIKO_BIG_TRAINING=path, such as ibiko-training-ALL.jsonl, 125 MB) is taught within the
     * phone's memory: the answers stay on disk (0.99.742 ran out of its 512 MB).
     */
    @Test(timeout = 1800000)
    public void aBigFileFitsInMemory() throws Exception {
        String path = System.getenv("IBIKO_BIG_TRAINING");
        org.junit.Assume.assumeTrue(path != null && new File(path).isFile());
        File dir = java.nio.file.Files.createTempDirectory("big").toFile();
        Runtime rt = Runtime.getRuntime();
        System.gc();
        long before = rt.totalMemory() - rt.freeMemory();
        long start = System.currentTimeMillis();
        Taught t = new Taught(new File(dir, "taught.ibk"));
        Taught.Report r;
        try (java.io.InputStream in = new java.io.FileInputStream(path)) {
            r = t.teach(in);
        }
        long taught = System.currentTimeMillis() - start;
        System.gc();
        long used = rt.totalMemory() - rt.freeMemory() - before;
        System.out.println("BIG: " + r.said() + " in " + taught + " ms; memory " + used / 1_000_000 + " MB; file "
                + new File(dir, "taught.ibk").length() / 1_000_000 + " MB");
        start = System.currentTimeMillis();
        Taught again = new Taught(new File(dir, "taught.ibk"));
        System.out.println("BIG: loaded " + again.size() + " in " + (System.currentTimeMillis() - start) + " ms");
        assertEquals(t.size(), again.size());
        assertTrue("memory " + used, used < 250_000_000L);
    }

    /** A store kept the older way (IBK1T, one coded table) is read and kept as records: nothing taught is lost. */
    @Test
    public void anOlderStoreIsReadAndKept() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("older").toFile();
        File f = new File(dir, "taught.ibk");
        java.nio.file.Files.write(f.toPath(), TextCode.encode("What is the Zorblax festival?\tA made-up harvest feast.\n"
                + "Who is Quillon?\tA made-up\\nname.\n"));
        Taught t = new Taught(f);
        assertEquals(2, t.size());
        assertEquals("A made-up harvest feast.", t.recall("What is the Zorblax festival?").answer());
        assertEquals("A made-up\nname.", t.recall("Who is Quillon?").answer());
        Taught again = new Taught(f);
        assertEquals(2, again.size());
        assertEquals("What is the Zorblax festival?", again.recall("what is the zorblax festival").question());
    }

    /** Low memory between stages: it pauses with what it has saved, and the same file again continues after it. */
    @Test
    public void aBigImportPausesAndContinuesStageByStage() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("stages").toFile();
        StringBuilder file = new StringBuilder();
        int n = Taught.BATCH * 2 + 300;
        for (int i = 0; i < n; i++) {
            file.append("{\"messages\":[{\"role\":\"user\",\"content\":\"What is made-up thing number ").append(i)
                    .append("?\"},{\"role\":\"assistant\",\"content\":\"Thing ").append(i).append(" is made up.\"}]}\n");
        }
        byte[] bytes = file.toString().getBytes(StandardCharsets.UTF_8);
        long was = Taught.lowMemory;
        Taught t = new Taught(new File(dir, "taught.ibk"));
        Taught.Report first;
        try {
            Taught.lowMemory = Long.MAX_VALUE; // memory always "low": pauses after the first stage
            first = t.teach(new ByteArrayInputStream(bytes), "test.jsonl 1");
        } finally {
            Taught.lowMemory = was;
        }
        assertTrue(first.said(), first.paused);
        assertEquals(Taught.BATCH, t.size());
        assertEquals(Taught.BATCH, first.resumedAfter);
        Taught.Report rest = new Taught(new File(dir, "taught.ibk")).teach(new ByteArrayInputStream(bytes), "test.jsonl 1");
        assertTrue(rest.said(), !rest.paused && rest.said().startsWith("Continued from line"));
        Taught all = new Taught(new File(dir, "taught.ibk"));
        assertEquals(n, all.size());
        assertEquals("Thing 7 is made up.", all.recall("What is made-up thing number 7?").answer());
        assertEquals("Thing " + (n - 1) + " is made up.", all.recall("What is made-up thing number " + (n - 1) + "?").answer());
        assertTrue(!new File(dir, "taught.resume").exists());
    }

    /** A record cut off by a stop (the app closed mid-stage) is dropped, and what is taught next lines up. */
    @Test
    public void aCutOffRecordIsDropped() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("cut").toFile();
        File f = new File(dir, "taught.ibk");
        new Taught(f).teach(new ByteArrayInputStream(("{\"messages\":[{\"role\":\"user\",\"content\":\"What is Zorblax?\"},"
                + "{\"role\":\"assistant\",\"content\":\"A made-up feast.\"}]}\n").getBytes(StandardCharsets.UTF_8)));
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f, true)) {
            o.write(new byte[]{0, 0, 0, 40, 'H', 'a'}); // half a record
        }
        Taught t = new Taught(f);
        assertEquals(1, t.size());
        t.teach(new ByteArrayInputStream(("{\"messages\":[{\"role\":\"user\",\"content\":\"Who is Quillon?\"},"
                + "{\"role\":\"assistant\",\"content\":\"A made-up name.\"}]}\n").getBytes(StandardCharsets.UTF_8)));
        Taught again = new Taught(f);
        assertEquals(2, again.size());
        assertEquals("A made-up name.", again.recall("Who is Quillon?").answer());
    }

    /**
     * A question asked while a big store is still being read goes on at once (0.99.764: "what planet are we on?" waited
     * minutes behind the reading of 471k taught answers, which held the lock every question needs).
     */
    @Test(timeout = 120000)
    public void aQuestionDoesNotWaitWhileABigStoreIsRead() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("loading").toFile();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 150_000; i++) {
            b.append("{\"messages\":[{\"role\":\"user\",\"content\":\"What is made-up thing number ").append(i)
                    .append("?\"},{\"role\":\"assistant\",\"content\":\"Thing ").append(i).append(" is made up.\"}]}\n");
        }
        new Taught(new File(dir, "taught.ibk")).teach(new ByteArrayInputStream(b.toString().getBytes(StandardCharsets.UTF_8)));
        Thread reading = new Thread(() -> Taught.of(dir));
        reading.start();
        Thread.sleep(150); // the store is being read now
        long start = System.currentTimeMillis();
        Taught.ready(dir);
        long waited = System.currentTimeMillis() - start;
        assertTrue("a question waited " + waited + " ms for the store", waited < 500);
        reading.join();
        assertEquals(150_000, Taught.of(dir).size());
    }
}
