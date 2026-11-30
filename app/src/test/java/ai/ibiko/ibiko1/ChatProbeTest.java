package ai.ibiko.ibiko1;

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

/** Everyday messages, one conversation, offline on Ibiko v1: prints each reply (IBIKO_PROBE=1). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ChatProbeTest {
    private static final class Chat implements Ibiko1.Host {
        final List<String> said = Collections.synchronizedList(new ArrayList<String>());
        @Override public String persona() { return "obi"; }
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


    static final String[] MESSAGES = {
            "Hi",
            "Hello there",
            "Good morning",
            "How are you?",
            "I'm good thanks,",
            "What are you up to?",
            "What's your name?",
            "Nice to meet you",
            "Who made you?",
            "Are you a robot?",
            "Do you have feelings?",
            "What do you like?",
            "What's your favourite food?",
            "Do you sleep?",
            "I'm bored",
            "Tell me a joke",
            "That's funny",
            "lol",
            "haha",
            "Really?",
            "Why?",
            "Are you sure?",
            "I don't believe you",
            "Ok",
            "Okay cool",
            "Nice",
            "Wow",
            "Interesting",
            "Hmm",
            "I see",
            "Got it",
            "Yes",
            "No",
            "Maybe",
            "I'm tired",
            "I'm sad",
            "I feel lonely",
            "I'm happy today",
            "I passed my exam!",
            "I got a new job",
            "My phone is slow",
            "It's raining here",
            "The weather is hot today",
            "I'm hungry",
            "What should I eat?",
            "I can't sleep",
            "Good night",
            "Thank you",
            "Thanks a lot",
            "You're helpful",
            "You're stupid",
            "That's wrong",
            "Sorry",
            "My bad",
            "Can you help me?",
            "I need advice",
            "What do you think about football?",
            "Do you like music?",
            "What time is it?",
            "What day is it today?",
            "How old are you?",
            "Where are you from?",
            "Where do you live?",
            "Are you married?",
            "Do you love me?",
            "I love you",
            "You're my friend",
            "Can we be friends?",
            "What's up?",
            "How far?",
            "How you dey?",
            "Wetin dey happen?",
            "I dey o",
            "Na wa o",
            "Abeg help me",
            "E don do",
            "Chai",
            "Oya",
            "How was your day?",
            "My day was long",
            "I went to the market today",
            "I'm going to church",
            "Happy Sunday",
            "Happy new year",
            "It's my birthday today",
            "Congratulations",
            "What's new?",
            "Tell me something interesting",
            "Teach me something",
            "I'm learning to code",
            "I want to start a business",
            "Motivate me",
            "I feel like giving up",
            "I'm stressed about work",
            "Talk to you later",
            "Bye",
            "See you tomorrow"
    };

    @Test(timeout = 900000)
    public void everydayTalk() throws Exception {
        org.junit.Assume.assumeTrue(System.getenv("IBIKO_PROBE") != null);
        Plug.asset = p -> {
            try {
                return new java.io.FileInputStream(new File("src/main/assets/" + p));
            } catch (java.io.IOException e) {
                return null;
            }
        };
        Plug.web = Plug.NONE;
        Store.reset();
        File files = Files.createTempDirectory("probe").toFile();
        Ibiko1.warm(files);
        Chat chat = new Chat();
        Ibiko1 brain = new Ibiko1(chat, new File(files, "brain"));
        StringBuilder out = new StringBuilder();
        for (String m : MESSAGES) {
            String r = ask(brain, chat, m);
            out.append("> ").append(m).append("\n< ").append(r == null ? "(nothing)" : r.replace("\n", " / ")).append("\n");
        }
        Files.write(new File(System.getenv("IBIKO_PROBE")).toPath(), out.toString().getBytes("UTF-8"));
    }
}
