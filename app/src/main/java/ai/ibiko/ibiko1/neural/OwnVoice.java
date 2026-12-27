package ai.ibiko.ibiko1.neural;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Ibiko's own generative model. It writes a reply one word at a time from sentences it already knows, and from nothing
 * else: a content word that is not in those sentences is never said. No downloaded weights. The next word is the one
 * that follows in the sentence and still answers the question; a clause that does not is left off.
 */
public final class OwnVoice {
    /** How many words a reply may run to when the caller does not say. */
    public static final int WORDS = 48;

    private static final String CLOSED = " a an the of in on at to for and or but if as by with from into over after before "
            + "is are was were be been being it its this that these those she he her his they their who what when where why how ";

    private OwnVoice() {
    }

    /** A reply, or null when nothing it knows answers the question. */
    public static String write(String question, List<String> known) {
        return write(question, known, WORDS);
    }

    /**
     * Writes at most {@code maxWords} words. The words come from one known sentence, in order, and the walk stops
     * before a clause that shares nothing with the question once an answering clause has been said.
     */
    public static String write(String question, List<String> known, int maxWords) {
        if (question == null || known == null || known.isEmpty() || maxWords < 1) {
            return null;
        }
        List<String> want = content(question);
        if (want.isEmpty()) {
            return null;
        }
        String best = null;
        int bestHits = 0;
        for (String block : known) {
            if (block == null) {
                continue;
            }
            for (String sentence : block.split("(?<=[.!?])\\s+")) {
                String s = sentence.trim();
                if (s.isEmpty()) {
                    continue;
                }
                int hits = covers(want, s);
                if (hits > bestHits) {
                    bestHits = hits;
                    best = s;
                }
            }
        }
        if (best == null) {
            return null;
        }
        String[] words = best.split("\\s+");
        StringBuilder out = new StringBuilder();
        StringBuilder clause = new StringBuilder();
        boolean answered = false;
        int n = 0;
        for (String w : words) {
            if (n == maxWords) {
                break;
            }
            if (clause.length() > 0) {
                clause.append(' ');
            }
            clause.append(w);
            n++;
            boolean end = w.endsWith(".") || w.endsWith("!") || w.endsWith("?") || w.endsWith(",") || w.endsWith(";");
            if (!end && n < words.length && n < maxWords) {
                continue;
            }
            boolean hit = covers(want, clause.toString()) > 0;
            if (hit || !answered) {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(clause);
                answered |= hit;
            } else {
                break; // the rest of the sentence does not answer, so it is not said
            }
            clause.setLength(0);
            if (w.endsWith(".") || w.endsWith("!") || w.endsWith("?")) {
                break;
            }
        }
        if (!answered || out.length() == 0) {
            return null;
        }
        return lead(question, out.toString());
    }

    /**
     * A short frame of function words only, and only when the clause is not already a sentence. No new fact is added.
     * "because the farm had failed" becomes "Because the farm had failed."
     */
    private static String lead(String question, String said) {
        if (said.isEmpty() || Character.isUpperCase(said.charAt(0))) {
            return said;
        }
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        String frame = q.startsWith("why") ? "Because " : q.startsWith("where") ? "In " : q.startsWith("when") ? "In " : "";
        String body = Character.toUpperCase(said.charAt(0)) + said.substring(1);
        if (!frame.isEmpty() && !body.toLowerCase(Locale.ROOT).startsWith(frame.trim().toLowerCase(Locale.ROOT))) {
            body = frame + said;
        }
        if (!body.endsWith(".") && !body.endsWith("!") && !body.endsWith("?")) {
            body = body + ".";
        }
        return body;
    }

    private static int covers(List<String> want, String text) {
        String[] tokens = text.toLowerCase(Locale.ROOT).split("[^a-z0-9']+");
        int n = 0;
        for (int i = 0; i < want.size(); i++) {
            String w = want.get(i);
            String stem = w.length() > 4 ? w.substring(0, 4) : w;
            for (String token : tokens) {
                if (token.equals(w) || token.length() > 3 && (token.startsWith(stem) || w.startsWith(token.substring(0, Math.min(4, token.length()))))) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    private static List<String> content(String text) {
        List<String> out = new ArrayList<String>();
        for (String w : text.toLowerCase(Locale.ROOT).split("[^a-z0-9']+")) {
            if (w.length() > 2 && !CLOSED.contains(" " + w + " ")) {
                out.add(w);
            }
        }
        return out;
    }
}
