package ai.ibiko.ibiko1;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.robolectric.RuntimeEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ai.ibiko.ibiko1.neural.SentenceEncoder;

/**
 * The trained sentence encoder (all-MiniLM-L6-v2 through libibiko_llm): reworded questions close, opposites and unrelated
 * questions apart; then, with the real training file, how often a reworded question finds its taught answer and how
 * often an unrelated one wrongly finds one. Runs with IBIKO_NATIVE_LIB (a desktop build) and IBIKO_ENCODER (the GGUF);
 * IBIKO_TAUGHT_FILE adds the real-file run.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SentenceEncoderTest {
    static SentenceEncoder encoder() {
        String lib = System.getenv("IBIKO_NATIVE_LIB"), gguf = System.getenv("IBIKO_ENCODER");
        org.junit.Assume.assumeTrue(lib != null && gguf != null);
        System.load(lib);
        SentenceEncoder e = SentenceEncoder.open(gguf);
        assertNotNull(e);
        SentenceEncoder.use(e);
        return e;
    }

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



    @Test(timeout = 600000)
    public void ibikoV1AnswersAQuestionAskedInOtherWords() throws Exception {
        encoder();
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
            File files = Files.createTempDirectory("encbrain").toFile();
            Ibiko1.warm(files);
            Taught taught = Taught.of(new File(files, "brain"));
            taught.teach(new java.io.ByteArrayInputStream(TaughtTest.line("How do I protect against ransomware?",
                    "Keep offline backups you have tested, patch quickly, and turn on multi-factor authentication for remote access.")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            taught.makeVectors();
            Chat chat = new Chat();
            Ibiko1 brain = new Ibiko1(chat, files);
            String r = ask(brain, chat, "How can I keep my laptop safe from ransomware attacks?"); // not the taught words
            assertNull("a far rewording is left to the other readers", Taught.of(new File(files, "brain")).recall("What should I do so hackers can't lock up all my files and demand money?"));
            System.out.println("BRAIN BY MEANING: " + r);
            assertNotNull(r);
            assertTrue(r, r.contains("offline backups"));
        } finally {
            Plug.asset = was;
            Store.reset();
        }
    }

    @Test(timeout = 900000)
    public void ibikoV1UnderstandsByMeaningAndNeverHijacksAQuestion() throws Exception {
        encoder();
        Intents.reset();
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
            File files = Files.createTempDirectory("intentbrain").toFile();
            Ibiko1.warm(files);
            Chat chat = new Chat();
            Ibiko1 brain = new Ibiko1(chat, files);
            brain.knowledge().confirm("Who looks after the school garden?", "Mr Okafor looks after the school garden on weekdays.");
            brain.knowledge().warmMeaning();
            String garden = ask(brain, chat, "Who takes care of the school's garden?");
            System.out.println("MEANT memory -> " + garden);
            assertTrue(garden, garden.contains("Mr Okafor"));
            String thanks = ask(brain, chat, "Much appreciated!");
            System.out.println("MEANT thanks -> " + thanks);
            assertTrue(thanks, thanks.toLowerCase().contains("welcome"));
            String joke = ask(brain, chat, "Know any good jokes?");
            System.out.println("MEANT joke -> " + joke);
            // real questions answered as before: never taken for small talk or a command
            for (String q : new String[]{"What time does the bank open?", "When is Christmas?", "What is the capital of Ghana?",
                    "Translate hello to French", "What day was Nnamdi Azikiwe born?"}) {
                String r = ask(brain, chat, q);
                System.out.println("REAL " + q + " -> " + (r == null ? null : r.substring(0, Math.min(90, r.length()))));
                assertTrue(q + " -> " + r, r == null || !(r.startsWith("You're welcome") || r.startsWith("Bye") || r.startsWith("Good night")
                        || r.matches("(?s)^It's \\d.*on this device's clock.*")));
            }
        } finally {
            Plug.asset = was;
            Store.reset();
        }
    }

    /** Where the cut-off for understanding by meaning belongs: paraphrases above it, real questions below. */
    @Test
    public void intents() {
        SentenceEncoder e = encoder();
        Intents.reset();
        String[] should = {"how you doing", "what's going on with you", "hey hey", "thanks heaps", "ta very much", "later, I'm off",
                "know any good jokes?", "what is today", "what's today", "what day is today", "what's the current time",
                "begin a new chat", "open the settings", "say that again", "i feel so low today", "i'm knackered", "nothing to do here",
                "i'm off to sleep", "teach me a fun fact", "give me motivation", "i need a hand", "how have things been"};
        String[] never = {"what is the capital of ghana", "who wrote things fall apart", "how do i make jollof rice", "what does serendipity mean",
                "explain photosynthesis", "how does a vpn work", "is the sun a star", "why is the sky blue", "what is inflation",
                "how far is lagos from abuja", "who is the president of nigeria", "what time does the bank open", "when is christmas",
                "what is a black hole", "translate hello to french", "how do i reset my password", "what is the date of independence day",
                "tell me about lagos", "what is love", "how are vaccines made", "can you write a poem", "search the web for news",
                "what day was i born", "open the pdf", "i love you", "you are wrong", "what's the weather like", "what happened today in history"};
        double minShould = 1, maxNever = -1;
        for (String q : should) {
            Object[] n = Intents.nearest(e, q);
            minShould = Math.min(minShould, (Double) n[1]);
            System.out.printf("  SHOULD %.3f %s -> %s%n", (Double) n[1], q, n[0]);
        }
        for (String q : never) {
            Object[] n = Intents.nearest(e, q);
            maxNever = Math.max(maxNever, (Double) n[1]);
            System.out.printf("  NEVER  %.3f %s -> %s%n", (Double) n[1], q, n[0]);
        }
        System.out.printf("INTENTS: lowest paraphrase %.3f, highest real question %.3f%n", minShould, maxNever);
    }

    @Test
    public void meaningsAreToldApart() {
        SentenceEncoder e = encoder();
        double same = SentenceEncoder.cosine(e.encode("How can I stop scammers stealing my password?"), e.encode("How do I protect against phishing?"));
        double opposite = SentenceEncoder.cosine(e.encode("I'm feeling really down today"), e.encode("I'm so happy today"));
        double sad = SentenceEncoder.cosine(e.encode("I'm feeling really down today"), e.encode("I'm sad today"));
        double unrelated = SentenceEncoder.cosine(e.encode("How do I bake bread?"), e.encode("What does 'best thing since sliced bread' mean?"));
        long t0 = System.nanoTime();
        for (int i = 0; i < 50; i++) {
            e.encode("What is the capital of Nigeria and how many people live there?");
        }
        System.out.printf("ENCODER: phishing %.3f, down/happy %.3f, down/sad %.3f, bread/idiom %.3f; %.1f ms a sentence%n",
                same, opposite, sad, unrelated, (System.nanoTime() - t0) / 50e6);
        assertTrue(sad > opposite);
    }

    @Test(timeout = 3_600_000)
    public void onTheRealTrainingFile() throws Exception {
        SentenceEncoder e = encoder();
        String path = System.getenv("IBIKO_TAUGHT_FILE");
        org.junit.Assume.assumeTrue(path != null);
        File dir = Files.createTempDirectory("enc").toFile();
        Taught t = new Taught(new File(dir, "taught.ibk"));
        try (java.io.InputStream in = new java.io.FileInputStream(path)) {
            t.teach(in);
        }
        long t0 = System.currentTimeMillis();
        t.makeVectors(true);
        System.out.println("VECTORS: " + t.size() + " in " + (System.currentTimeMillis() - t0) + " ms; taught.vec " + new File(dir, "taught.vec").length() + " bytes");
        String[][] same = {
                {"How can I stop scammers stealing my password?", "phishing"}, {"Explain SWOT to me", "SWOT"},
                {"What's the meaning of giving up?", "give up"}, {"How do hackers get into databases through web forms?", "SQL injection"},
                {"Ways to keep my Linux server safe", "Linux"}, {"I'm feeling really down today", "sad"},
                {"How should I make a monthly budget?", "budget"}, {"What's a good way to set goals?", "goal"},
                {"Explain what a VPN does", "VPN"}, {"How do I stay safe from ransomware attacks?", "ransomware"},
                {"What's the 80/20 rule?", "Pareto"}, {"Tell me how OKRs work", "OKR"},
                {"What does it mean to break the ice?", "break the ice"}, {"Can you explain zero trust security?", "zero trust"},
                {"How do I write a pentest report?", "report"}, {"Explain first principles thinking", "first-principles"}};
        String[] other = {"What colour is a banana?", "Who painted the Mona Lisa?", "How do I bake bread?", "What is the speed of light?",
                "How tall is Mount Everest?", "Who won the 2010 World Cup?", "What is photosynthesis?", "How do I tie a tie?",
                "When did the Berlin Wall fall?", "What's the best way to learn guitar?", "How many legs does a spider have?", "What is a black hole?"};
        double minSame = 1, maxOther = -1;
        int right = 0;
        for (String[] p : same) {
            Object[] c = t.closestByMeaning(p[0]);
            double s = (Double) c[1];
            Taught.Answer a = (Taught.Answer) c[0];
            boolean ok = (a.question() + " " + a.answer()).toLowerCase().contains(p[1].toLowerCase());
            right += ok ? 1 : 0;
            if (ok) {
                minSame = Math.min(minSame, s);
            }
            System.out.printf("  SAME  %.3f %s %s -> %s%n", s, ok ? "✓" : "✗", p[0], a.question());
        }
        for (String q : other) {
            Object[] c = t.closestByMeaning(q);
            double s = (Double) c[1];
            maxOther = Math.max(maxOther, s);
            System.out.printf("  OTHER %.3f %s -> %s%n", s, q, ((Taught.Answer) c[0]).question());
        }
        System.out.printf("RESULT: %d/%d reworded found the right answer; lowest right %.3f; highest unrelated %.3f%n", right, same.length, minSame, maxOther);
    }
}
