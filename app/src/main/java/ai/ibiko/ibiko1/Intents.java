package ai.ibiko.ibiko1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.ibiko.ibiko1.neural.SentenceEncoder;

/**
 * Understanding by meaning: a short message no rule recognised ("what's up?", "what day is it today?", "much
 * appreciated") is compared, with the trained sentence encoder, against examples of things Ibiko v1 already answers
 * well, and is answered as that plain form ("how are you", "what time is it", "thank you"). Only short messages with no
 * numbers, and only when the meaning is very close (cut-off measured in SentenceEncoderTest), so a real question is
 * never taken for small talk or a command. Without the encoder it does nothing. Pure Java.
 */
public final class Intents {
    private Intents() {
    }

    /** The plain form Ibiko v1 answers, and other ways people say it. */
    static final String[][] FORMS = {
        {"how are you", "what's up", "how's it going", "how are things", "how have you been", "you good", "how's life",
            "how are you doing today", "how do you do", "how's everything", "are you okay"},
        {"hello", "hey there", "good day", "greetings", "hiya", "hello there friend"},
        {"thank you", "thanks a lot", "much appreciated", "cheers", "i appreciate your help", "thanks so much", "that was helpful, thanks"},
        {"bye", "see you later", "catch you later", "i'm leaving now", "talk soon", "i'm heading out", "gotta run"},
        {"tell me a joke", "make me laugh", "say something funny", "do you know any jokes", "got a joke for me", "cheer me up with a joke"},
        {"what time is it", "what's the time", "what day is it today", "what's today's date", "what is the date", "which day is today",
            "what's the date today", "do you know the time"},
        {"start a new chat", "new conversation please", "open a fresh chat", "let's start a new conversation"},
        {"open settings", "take me to settings", "show me the settings", "go to the settings page"},
        {"try again", "retry that", "do that again", "please try once more"},
        {"i'm sad", "i feel low", "i'm unhappy", "i'm feeling blue", "i feel down", "i'm not in a good mood"},
        {"i'm tired", "i'm exhausted", "i'm worn out", "i'm so sleepy", "i'm drained"},
        {"i'm bored", "i have nothing to do", "this is boring", "i'm so bored right now"},
        {"good night", "i'm going to bed", "time to sleep", "nighty night"},
        {"tell me something interesting", "teach me something new", "tell me a fun fact", "share an interesting fact"},
        {"motivate me", "i need some encouragement", "give me some motivation", "inspire me please"},
        {"can you help me", "i need your help", "help me out please", "could you give me a hand"},
    };

    /**
     * How close (cosine) a message must be to an example. Measured (SentenceEncoderTest.intents): real questions reached
     * at most 0.527 ("what time does the bank open" 0.511 against "what time is it"); paraphrases mostly 0.67–0.98.
     */
    static final double CLOSE = 0.65;
    /** Only messages this short are read this way: a longer one is a real request. */
    static final int MOST_WORDS = 8;

    private static List<float[]> vectors;
    private static List<String> canonical;

    /**
     * The plain form this message means, or null: no encoder, too long, numbers in it, already the plain form, or not
     * close enough to any example.
     */
    public static String canonical(String message) {
        SentenceEncoder e = SentenceEncoder.get();
        String t = SmallTalk.plain(message);
        if (e == null || t.isEmpty() || t.split(" ").length > MOST_WORDS || t.matches(".*\\d.*")) {
            return null;
        }
        Object[] best = nearest(e, t);
        if (best == null || (Double) best[1] < CLOSE) {
            return null;
        }
        String canon = (String) best[0];
        return canon.equals(t) ? null : canon;
    }

    /** The nearest plain form and its closeness, for tuning; null without the encoder. */
    static synchronized Object[] nearest(SentenceEncoder e, String text) {
        if (vectors == null) {
            List<float[]> v = new ArrayList<float[]>();
            List<String> c = new ArrayList<String>();
            for (String[] form : FORMS) {
                for (String say : form) {
                    float[] x = e.encode(say);
                    if (x != null) {
                        v.add(x);
                        c.add(form[0]);
                    }
                }
            }
            vectors = v;
            canonical = c;
        }
        float[] q = e.encode(text);
        if (q == null) {
            return null;
        }
        double top = -1;
        String best = null;
        for (int i = 0; i < vectors.size(); i++) {
            double s = SentenceEncoder.cosine(q, vectors.get(i));
            if (s > top) {
                top = s;
                best = canonical.get(i);
            }
        }
        return best == null ? null : new Object[]{best, top};
    }

    /** Makes the examples' vectors ahead of the first message (off the main thread). */
    public static void warm() {
        SentenceEncoder e = SentenceEncoder.get();
        if (e != null) {
            nearest(e, "hello");
        }
    }

    /** Forgets the examples' vectors (tests that change the encoder). */
    static synchronized void reset() {
        vectors = null;
        canonical = null;
    }

    /** For a report: every plain form and how many ways of saying it are known. */
    static Map<String, Integer> forms() {
        Map<String, Integer> m = new LinkedHashMap<String, Integer>();
        for (String[] f : FORMS) {
            m.put(f[0].toLowerCase(Locale.ROOT), f.length);
        }
        return m;
    }
}
