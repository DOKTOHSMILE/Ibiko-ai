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

    /** The reader's sentence, spoken. A refusal is kept word for word. Otherwise the answering clause is written from that sentence alone. */
    public static String speak(String question, String chosen) {
        if (chosen == null || chosen.isEmpty()) {
            return null;
        }
        if (chosen.startsWith("The text does not say")) {
            return chosen;
        }
        String written = write(question, java.util.Collections.singletonList(chosen), WORDS);
        return written != null ? written : chosen;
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
            if (hit) {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(clause);
                answered = true;
            } else if (answered && nameAfter(w, clause.toString())) {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(clause); // "her husband, Tunde": the name is the answer
            } else if (answered) {
                break; // a later clause does not answer, so it is not said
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

    /** The next comma-piece is a name ("Tunde"), not a new fact ("and the road was long"). */
    private static boolean nameAfter(String word, String clause) {
        if (word == null) {
            return false;
        }
        if (!(word.endsWith(",") || word.endsWith(";") || word.endsWith("."))) {
            return false;
        }
        String bare = clause.replaceAll("^[^A-Za-z0-9]+|[^A-Za-z0-9]+$", "");
        if (bare.isEmpty() || bare.length() > 40 || bare.split("\\s+").length > 3) {
            return false;
        }
        String low = bare.toLowerCase(Locale.ROOT);
        return !low.startsWith("and ") && !low.startsWith("or ") && !low.startsWith("but ");
    }

    /**
     * A frame of function words only, and only on a fragment that is not already a sentence. No new fact is added.
     * "because the farm had failed" becomes "Because the farm had failed." A year becomes "In 2014."
     */
    private static String lead(String question, String said) {
        if (said.isEmpty() || Character.isUpperCase(said.charAt(0))) {
            return said;
        }
        said = said.replaceAll("[,;]+$", "");
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT).trim();
        String first = said.split("\\s+", 2)[0].toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        String body;
        if (q.startsWith("why") && "because".equals(first)) {
            body = "Because" + said.substring(first.length());
        } else if (q.startsWith("when") && first.matches("\\d{3,4}")) {
            body = "In " + said;
        } else if (q.startsWith("where") && ("the".equals(first) || "a".equals(first))) {
            body = "At " + said;
        } else {
            body = Character.toUpperCase(said.charAt(0)) + said.substring(1);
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
