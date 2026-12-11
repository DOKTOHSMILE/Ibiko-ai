package ai.ibiko.ibiko1;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Ibiko v1 counts its tokens with its own tokenizer: each message and reply in the Process steps, memory in the gauge. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TokenCountTest {
    private static final class Chat implements Ibiko1.Host {
        final List<String> said = Collections.synchronizedList(new ArrayList<String>());
        final List<String> steps = Collections.synchronizedList(new ArrayList<String>());
        @Override public String persona() { return "talk"; }
        @Override public void step(String step) { steps.add(step); }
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



    @Test(timeout = 300000)
    public void messagesAndRepliesAreCountedInTokens() throws Exception {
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
            File files = Files.createTempDirectory("tokens").toFile();
            Ibiko1.warm(files);
            long t0 = System.currentTimeMillis();
            ai.ibiko.ibiko1.neural.IbikoTokenizer tok = ai.ibiko.ibiko1.neural.IbikoTokenizer.shared();
            long built = System.currentTimeMillis() - t0;
            t0 = System.nanoTime();
            int n = tok.count("What is the capital of Nigeria and how many people live in Lagos today?");
            double ms = (System.nanoTime() - t0) / 1e6;
            System.out.println("TOKENIZER: built in " + built + " ms; " + n + " tokens counted in " + String.format("%.2f", ms) + " ms; "
                    + tok.shown("Let's drive to Abuja tomorrow", 16));
            Chat chat = new Chat();
            Ibiko1 brain = new Ibiko1(chat, files);
            ask(brain, chat, "What is the capital of Nigeria?");
            String msg = null, reply = null;
            for (String s : chat.steps) {
                if (s.startsWith("Your message as")) msg = s;
                if (s.startsWith("Reply:")) reply = s;
            }
            System.out.println("STEPS: " + msg + " || " + reply + " || gauge " + brain.workload());
            assertTrue(chat.steps.toString(), msg != null && msg.matches("Your message as \\d+ tokens: .*capital.*"));
            assertTrue(chat.steps.toString(), reply != null && reply.matches("Reply: \\d+ tokens · memory \\d+ of 1,536 tokens · today \\d+ tokens"));
            assertTrue(brain.workload() > 0 && brain.workload() <= 1);
        } finally {
            Plug.asset = was;
            Store.reset();
        }
    }
}
