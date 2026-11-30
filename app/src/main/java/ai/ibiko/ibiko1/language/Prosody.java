package ai.ibiko.ibiko1.language;

import java.util.List;
import java.util.Locale;

/**
 * How a spoken message was said, from the microphone's loudness while the person spoke (the speech recognizer gives
 * loudness, not pitch): flat (little rise and fall), slow (drawn out), loud. Sarcastic praise is often said flat and
 * drawn out ("oh… great"), so a praising phrase said that way leans sarcastic even when nothing bad was mentioned. It
 * is a weak cue: it adds to what the words say and never overrides them. Pure Java.
 */
public final class Prosody {
    private Prosody() {
    }

    /** How it was said. */
    public static final class Delivery {
        public final boolean flat, slow, loud;
        public final double wordsPerSecond, spread;

        Delivery(boolean flat, boolean slow, boolean loud, double wordsPerSecond, double spread) {
            this.flat = flat;
            this.slow = slow;
            this.loud = loud;
            this.wordsPerSecond = wordsPerSecond;
            this.spread = spread;
        }

        /** Said flat and drawn out: the way sarcastic praise often sounds. */
        public boolean deadpan() {
            return flat && slow;
        }
    }

    /**
     * The delivery from the loudness levels heard (0 to 1, about ten a second), how long the speech lasted and how
     * many words it was; null when too little was heard to tell.
     */
    public static Delivery of(List<Float> levels, long speechMs, int words) {
        if (levels == null || words < 1 || speechMs < 300) {
            return null;
        }
        double sum = 0, n = 0;
        for (float l : levels) {
            if (l > 0.12f) { // speech, not the pauses between words
                sum += l;
                n++;
            }
        }
        if (n < 4) {
            return null;
        }
        double mean = sum / n, var = 0;
        for (float l : levels) {
            if (l > 0.12f) {
                var += (l - mean) * (l - mean);
            }
        }
        double spread = Math.sqrt(var / n);
        double wps = words / (speechMs / 1000.0);
        return new Delivery(spread < 0.09, wps < 1.8, mean > 0.7, wps, spread);
    }

    private static volatile String lastText;
    private static volatile Delivery last;

    /** What was just heard and how it was said (the listener calls this with each spoken message). */
    public static void heard(String text, Delivery d) {
        lastText = text == null ? null : key(text);
        last = d;
    }

    /** How a message was said, when it was the one just spoken; null when it was typed or not heard. */
    public static Delivery forText(String text) {
        String k = text == null ? null : key(text);
        return k != null && k.equals(lastText) ? last : null;
    }

    private static String key(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
