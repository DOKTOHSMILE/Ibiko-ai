package ai.ibiko.ibiko1.formulas;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Idioms and sayings ("me, myself and I", "break a leg", "no wahala"): their words don't add up to what they mean, so
 * each is kept whole with its meaning (knowledge/language/expressions.tsv, tools/build_expressions.py), and a note on
 * what it implies when it's played with. A saying is explained when the message asks what it means ("What does this
 * imply?"), when it's all that was said, or when the last message held it and this one asks "what does that mean?".
 * Pure Java.
 */
public final class Expressions {
    static final class Saying {
        final String phrase, words, meaning, note;

        Saying(String phrase, String meaning, String note) {
            this.phrase = phrase;
            this.words = plain(phrase);
            this.meaning = meaning;
            this.note = note;
        }
    }

    private final List<Saying> sayings = new ArrayList<Saying>();

    /** Pidgin sayings: not read, taught or explained. Ibiko speaks standard English only. */
    static final java.util.Set<String> PIDGIN = new java.util.HashSet<String>(java.util.Arrays.asList(
            "no wahala", "no be small thing", "e go better", "god dey", "how far", "wetin dey happen", "i no send you", "shine your eye", "e choke", "na so", "abeg no vex", "e don do", "as e dey hot", "sharp sharp", "small small", "e be like say", "make we go", "i dey", "na wa", "o ga o", "abeg", "wahala", "chop", "pikin", "wetin", "sabi", "una", "abi", "sef", "jare", "oya", "kpatakpata", "yawa", "take light"));

    /** Asking what something means or implies. */
    private static final Pattern ASKS = Pattern.compile("(?i)\\b(?:what (?:does|do|did|is|'s) (?:this|that|it|the (?:saying|phrase|expression|idiom))"
            + "(?:\\s+\\w+)?\\s+(?:mean|means|imply|implies|implicate|implicates|signify|suggest|indicate|say about)|what does .{1,60} mean|"
            + "meaning of|what is meant by|explain (?:this|that|the saying|the phrase|the idiom)|what(?:'s| is) the meaning|"
            + "what(?:'s| is) (?:this|that) (?:saying|phrase|idiom|expression)|implication|what are you implying)\\b");

    public Expressions(InputStream tsv) {
        if (tsv == null) {
            return;
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(tsv, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.split("\t", -1);
                if (!line.startsWith("#") && f.length >= 2 && !f[0].trim().isEmpty()
                        && !PIDGIN.contains(f[0].trim().toLowerCase(Locale.ROOT)) && !f[f.length - 1].contains("Pidgin")) {
                    sayings.add(new Saying(f[0].trim(), f[1].trim(), f.length > 2 ? f[2].trim() : ""));
                }
            }
        } catch (IOException ignored) {
            // none: sayings are read word by word
        }
    }

    public int size() {
        return sayings.size();
    }

    /** Every saying known: phrase, meaning, note (for the training file). */
    public synchronized List<String[]> all() {
        List<String[]> out = new ArrayList<String[]>();
        for (Saying s : sayings) {
            out.add(new String[]{s.phrase, s.meaning, s.note});
        }
        return out;
    }

    /** Lower case, "&" as "and", marks gone, one space: "Me, myself & I!" is "me myself and i". */
    static String plain(String s) {
        return " " + s.toLowerCase(Locale.ROOT).replace('’', '\'').replace("&", " and ").replaceAll("[^\\p{L}\\p{N}' -]", " ")
                .replaceAll("\\s+", " ").trim() + " ";
    }

    /**
     * A saying learned in the conversation ("“chop life” means enjoy life to the full"): kept with the rest, so it is read
     * whole from now on. A saying already known is given its new meaning. False when it is not a saying (one word).
     */
    public synchronized boolean learn(String phrase, String meaning) {
        if (phrase == null || meaning == null || plain(phrase).trim().split(" ").length < 2 || meaning.trim().isEmpty()) {
            return false;
        }
        String words = plain(phrase);
        sayings.removeIf(x -> x.words.equals(words));
        sayings.add(new Saying(phrase.trim().toLowerCase(Locale.ROOT), meaning.trim(), ""));
        return true;
    }

    /** The longest saying in a text as {phrase, meaning, note}; null when none. */
    public String[] sayingIn(String text) {
        Saying s = text == null ? null : find(text);
        return s == null ? null : new String[]{s.phrase, s.meaning, s.note};
    }

    /** The longest saying in a text, as whole words; null when none. */
    Saying find(String text) {
        String t = plain(text);
        Saying best = null;
        for (Saying s : sayings) {
            if (s.words.trim().contains(" ") && t.contains(s.words) && (best == null || s.words.length() > best.words.length())) {
                best = s;
            }
        }
        return best;
    }

    /**
     * The explanation of a saying in the message (or in the last one, when this asks "what does that mean?"); null when
     * there's none, or nothing asks about it.
     */
    public String explain(String message, String previous) {
        if (message == null || sayings.isEmpty()) {
            return null;
        }
        boolean asks = ASKS.matcher(message).find();
        Saying s = find(message);
        if (s != null) {
            int extra = plain(message).trim().split(" ").length - s.words.trim().split(" ").length;
            if (!asks && extra > 1) {
                return null; // a saying used in a sentence ("how far is Lagos"): not asked about
            }
        } else if (asks && previous != null && plain(message).trim().split(" ").length <= 8
                && message.matches("(?is).*\\b(?:this|that|it|the saying|the phrase|the expression|the idiom)\\b.*")) {
            s = find(previous); // "what does that mean?" after the saying
        }
        if (s == null) {
            return null;
        }
        String shown = (Character.toUpperCase(s.phrase.charAt(0)) + s.phrase.substring(1)).replaceAll("\\bi\\b", "I");
        String meaning = s.meaning.replaceAll("\\.$", "");
        meaning = Character.toLowerCase(meaning.charAt(0)) + meaning.substring(1);
        return "“" + shown + "” is a saying: it means " + meaning + "." + (s.note.isEmpty() ? "" : "\n\n" + s.note);
    }

    /**
     * A quoted phrase read piece by piece, when its words are sayings of their own ("Abeg, fire up the gen": "abeg" is
     * please, "fire up the gen" is start the generator): what it says in plain words, and what each piece means. Null when
     * fewer than two of its pieces are known, or one whole saying covers it (that is {@link #explain}'s).
     */
    public String gloss(String phrase) {
        if (phrase == null || sayings.isEmpty()) {
            return null;
        }
        String t = plain(phrase);
        // the longest known piece at each place, left to right
        String[] words = t.trim().split(" ");
        List<Saying> found = new ArrayList<Saying>();
        for (int i = 0; i < words.length; ) {
            Saying best = null;
            int span = 0;
            for (Saying s : sayings) {
                String[] w = s.words.trim().split(" ");
                if (w.length > span && i + w.length <= words.length) {
                    boolean same = true;
                    for (int j = 0; j < w.length && same; j++) {
                        same = w[j].equals(words[i + j]);
                    }
                    if (same) {
                        best = s;
                        span = w.length;
                    }
                }
            }
            if (best != null) {
                found.add(best);
                i += span;
            } else {
                i++;
            }
        }
        if (found.size() < 2) {
            return null;
        }
        // the phrase said plainly: each piece put in its own short meaning
        String said = phrase.trim().replaceAll("[.!?]+$", "");
        List<String> parts = new ArrayList<String>();
        for (Saying s : found) {
            String plainly = s.meaning.split("[;.]")[0].trim();
            String low = Character.toLowerCase(plainly.charAt(0)) + plainly.substring(1);
            java.util.regex.Matcher m = Pattern.compile("(?i)(?<![\\p{L}])" + Pattern.quote(s.phrase).replace(" ", "\\E\\s+\\Q") + "(?![\\p{L}])").matcher(said);
            if (m.find()) {
                said = said.substring(0, m.start()) + "\u0000" + low + "\u0000" + said.substring(m.end());
            }
            parts.add("“" + s.phrase + "” means " + low + (s.note.isEmpty() ? "" : " (" + Character.toLowerCase(s.note.charAt(0)) + s.note.substring(1).replaceAll("\\.$", "") + ")"));
        }
        said = said.replace("\u0000", "");
        said = Character.toUpperCase(said.charAt(0)) + said.substring(1);
        return "“" + phrase.trim() + "” means “" + said + ".” " + String.join("; ", parts) + ".";
    }
}
