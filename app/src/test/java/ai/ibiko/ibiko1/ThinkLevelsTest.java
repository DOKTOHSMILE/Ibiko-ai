package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Swift, Deep and Council for Ibiko v1: from memory at once, the whole process, or reviewed by another model. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ThinkLevelsTest {
    private static final class Chat implements Ibiko1.Host {
        final List<String> said = Collections.synchronizedList(new ArrayList<String>());
        final List<String> steps = Collections.synchronizedList(new ArrayList<String>());
        final AtomicInteger asked = new AtomicInteger();
        volatile String lastQuestion;
        String teacherSays = "The national bird of Zorbania is the blue heron. It was chosen in 1952.";
        int level = 1;
        @Override public int thinkLevel() { return level; }

        @Override public String persona() { return "talk"; }
        @Override public void step(String step) { steps.add(step); }
        @Override public void stepsDone() { }
        @Override public void say(String persona, String text) { said.add(text); }
        @Override public void askRating(String question, String answer) { }
        @Override public void noRating(String text) { }
        @Override public boolean ratingWaiting() { return false; }
        @Override public void clearRating() { }
        @Override public boolean online() { return true; }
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
        @Override public boolean teacherReady() { return true; }
        @Override public String teacherName() { return "Claude"; }

        @Override
        public String askTeacher(String system, String question) {
            asked.incrementAndGet();
            lastQuestion = question;
            return teacherSays;
        }

        String next(int index) throws InterruptedException {
            for (int i = 0; i < 400 && said.size() <= index; i++) {
                Thread.sleep(25);
            }
            return said.size() > index ? said.get(index) : null;
        }
    }

    @Test(timeout = 60000)
    public void swiftAnswersFromMemoryAndAsksNoOne() throws Exception {
        Plug.web = Plug.NONE;
        Store.reset();
        Chat chat = new Chat();
        chat.level = 0;
        Ibiko1 brain = new Ibiko1(chat, Files.createTempDirectory("swift").toFile());
        brain.answer("What is the national bird of Zorbania?");
        String a = chat.next(0);
        assertNotNull(a);
        assertTrue(a, a.contains("I'm on Swift"));
        assertEquals("no model asked on Swift", 0, chat.asked.get());
    }

    @Test(timeout = 60000)
    public void deepCatchesStatementsThatCantBothBeTrue() throws Exception {
        Plug.web = Plug.NONE;
        Store.reset();
        Chat chat = new Chat();
        Ibiko1 brain = new Ibiko1(chat, Files.createTempDirectory("deep").toFile());
        brain.answer("If today is Monday, and tomorrow is Sunday, what day is 3 days ago?");
        String a = chat.next(0);
        assertNotNull(a);
        assertTrue(a, a.contains("can't both be true"));
    }

    @Test(timeout = 60000)
    public void councilHasTheAnswerReviewed() throws Exception {
        Plug.web = Plug.NONE;
        Store.reset();
        Chat chat = new Chat();
        chat.level = 2;
        chat.teacherSays = "OK";
        Ibiko1 brain = new Ibiko1(chat, Files.createTempDirectory("council").toFile());
        brain.answer("What is the capital of France?");
        String a = chat.next(0);
        assertNotNull(a);
        assertTrue(a, a.contains("Paris"));
        assertTrue("the reviewer was asked", chat.asked.get() >= 1);
        assertTrue(chat.lastQuestion, chat.lastQuestion.contains("Answer:"));
        // a correction from the reviewer replaces the answer
        chat.teacherSays = "The capital of France is Paris, on the Seine.";
        brain.answer("What is the capital of France?");
        String b = chat.next(1);
        assertNotNull(b);
        assertTrue(b, b.contains("on the Seine") && b.contains("corrected in Council by Claude"));
    }

    /** A web search that takes too long is given up on (one took 23 minutes while the question waited). */
    @Test(timeout = 10000)
    public void aSlowSearchIsGivenUpOn() {
        long start = System.currentTimeMillis();
        String r = Ibiko1.within(300, () -> {
            Thread.sleep(8000);
            return "late";
        });
        assertEquals(null, r);
        assertTrue(System.currentTimeMillis() - start < 2000);
        assertEquals("soon", Ibiko1.within(2000, () -> "soon"));
    }
}
