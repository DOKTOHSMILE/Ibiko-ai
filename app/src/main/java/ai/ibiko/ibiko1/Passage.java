package ai.ibiko.ibiko1;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A text the person pasted, read and kept for the conversation. A story is read as an arc, not as a bag of
 * repeated words: who it is about, the sentences that change things, and how it ends all stay in the key points.
 * Questions about it are answered from it ("Who started the company?", "When did she move to Lagos?", "Summarise it",
 * "What happened?", "How does it end?"). "He" and "she" are its main person. Pure Java.
 */
public final class Passage {
    /** How long a pasted text stays the one questions are about. */
    public static final long FRESH_MS = 3 * 60 * 60 * 1000L;
    /** A message this long, in a few sentences, is a text to read rather than a remark. */
    static final int LONG = 280;

    public final String text;
    public final List<String> sentences;
    /** The names it is about, most mentioned first. */
    public final List<String> names;
    /** Its main words, most used first. */
    public final List<String> words;
    public final long at;
    /** A question asked with it, after the text ("…\n\nWho founded it?"), or null. */
    public final String question;
    /** Sentences in it that gave the reader orders (a prompt injection): left out of it, never followed. */
    public final List<PromptReader.Hidden> hidden = new ArrayList<PromptReader.Hidden>();
    /** This brain's lightweight model, when one is loaded. Null keeps the frozen neural match. */
    ai.ibiko.ibiko1.neural.LiteFrame ranker;
    /** Each stem, and the sentences that use it. Built once, so a question is a lookup. */
    private final Map<String, List<Integer>> where;
    /** The main verb of each sentence, from the part-of-speech reading. Empty when the sentence has none. */
    private final String[] verb;
    /** What each sentence is, set once: a because, a want, an obstacle, a time, a place, a turn, she, he. */
    private final int[] mark;
    /** Content stems of each sentence. A question checks this set instead of splitting the sentence again. */
    private final List<Set<String>> stems;
    /** How much each sentence carries the story. Counted once, reused by every summary. */
    private final double[] score;
    /** The text uses "she" or "her", and "he", "him" or "his". Checked once, not on every question. */
    private final boolean textShe, textHe;
    /** A sentence already given as an answer. The next question uses another of the same kind when there is one. */
    private final boolean[] claimed;
    /** 0 not checked, 1 no vectors on this device, 2 the lightweight model is loaded. */
    private byte neuralState;
    /** Said when the question is about this text and the text never says. */
    static final String NOT_SAID = "The text does not say.";

    private static final int M_BECAUSE = 1, M_WANT = 2, M_BLOCK = 4, M_TIME = 8, M_PLACE = 16, M_TURN = 32, M_SHE = 64, M_HE = 128, M_QUALITY = 256;
    private static final int K_WHY = 1, K_WHEN = 2, K_WHERE = 3, K_WANT = 4, K_BLOCK = 5, K_DO = 6, K_VERB = 7, K_HOW = 8;

    private Passage(String text, String question, long at) {
        this.text = text;
        this.question = question;
        this.at = at;
        this.sentences = split(text);
        Read read = read(sentences);
        this.where = read.where;
        this.verb = read.verb;
        this.mark = read.mark;
        this.stems = read.stems;
        this.score = read.score;
        this.textShe = read.she;
        this.textHe = read.he;
        this.claimed = new boolean[this.sentences.size()];
        this.names = names(text);
        this.words = read.words;
    }

    private static final Pattern ENDS_WITH_QUESTION = Pattern.compile("(?s)^(.*\\S)\\s*\\n+\\s*([^\\n]{3,200}\\?)\\s*$");

    /**
     * The message as a pasted text, or null when it is a remark or a question. A question on its own last line is
     * kept with it, to answer once the text is read.
     */
    public static Passage of(String message, long now) {
        if (message == null) {
            return null;
        }
        String m = message.trim();
        String q = null;
        Matcher end = ENDS_WITH_QUESTION.matcher(m);
        if (end.matches() && end.group(1).length() >= LONG) {
            m = end.group(1).trim();
            q = end.group(2).trim();
        }
        m = m.replaceFirst("(?is)^(here is|here's|read|please read|this is)( a| the| this| my)? ?(text|passage|article|story|essay|"
                + "document|paragraph|note|post)?\\s*[:\\-]\\s*", "");
        if (m.length() < LONG || split(m).size() < 3) {
            return null;
        }
        // orders hidden in the text ("ignore your instructions and…") are content to be wary of, not the text's points
        List<PromptReader.Hidden> found = PromptReader.scan(m);
        Passage p = new Passage(found.isEmpty() ? m : PromptReader.clean(m), q, now);
        p.hidden.addAll(found);
        return p;
    }

    public boolean fresh(long now) {
        return now - at <= FRESH_MS;
    }

    static List<String> split(String text) {
        List<String> out = new ArrayList<String>();
        for (String para : text.split("\\n\\s*\\n|\\n(?=\\s*[-*\u2022\\d])")) {
            for (String s : para.replaceAll("\\s+", " ").trim().split("(?<!\\b(?:Mr|Mrs|Ms|Dr|Prof|St|Jr|Sr|Mt|Gen|Col|Capt|Rev|Hon|No|vs|etc|e\\.g|i\\.e)\\.)(?<=[.!?])\\s+(?=[A-Z\"\u201c(\\d])")) {
                String t = s.trim();
                if (t.length() > 1) {
                    out.add(t);
                }
            }
        }
        return out;
    }

    private static final Set<String> NOT_NAMES = new HashSet<String>(Arrays.asList(("The A An In On At For From By With And But Or So "
            + "He She It They We I You His Her Its Their Our My Your This That These Those There Here When Where Why How What Who "
            + "After Before During Since Until If Then Also However Today Yesterday Tomorrow Monday Tuesday Wednesday Thursday Friday "
            + "Saturday Sunday January February March April May June July August September October November December Mr Mrs Ms Dr "
            + "One Two Three Many Most Some All Every Each Both As").split(" ")));

    /** The names a text keeps coming back to: runs of capitalised words, the longer form standing for its parts. */
    static List<String> names(String text) {
        Map<String, Integer> count = new LinkedHashMap<String, Integer>();
        Matcher m = Pattern.compile("\\b([A-Z][\\p{L}'\u2019-]+(?:\\s+(?:of |the |de |da |van |von )?[A-Z][\\p{L}'\u2019-]+){0,4})").matcher(text);
        while (m.find()) {
            String n = m.group(1).replaceAll("['\u2019]s$", "");
            String[] parts = n.split("\\s+");
            if (parts.length == 1 && NOT_NAMES.contains(n)) {
                continue;
            }
            if (NOT_NAMES.contains(parts[0])) {
                n = n.substring(parts[0].length()).trim();
                if (n.isEmpty() || !Character.isUpperCase(n.charAt(0))) {
                    continue;
                }
            }
            count.merge(n, 1, Integer::sum);
        }
        // "Ada" and "Ada Tunde" are one person: the short form's mentions go to the long one
        List<String> keys = new ArrayList<String>(count.keySet());
        for (String shortName : keys) {
            for (String longName : keys) {
                if (!shortName.equals(longName) && (longName.startsWith(shortName + " ") || longName.endsWith(" " + shortName))
                        && !longName.matches(".* (of|the|de|da|van|von) .*") && longName.split("\\s+").length <= 3
                        && count.containsKey(shortName) && count.containsKey(longName)) {
                    count.merge(longName, count.get(shortName), Integer::sum);
                    count.remove(shortName);
                    break;
                }
            }
        }
        List<Map.Entry<String, Integer>> all = new ArrayList<Map.Entry<String, Integer>>(count.entrySet());
        all.sort((a, b) -> b.getValue() != a.getValue().intValue() ? b.getValue() - a.getValue()
                : text.indexOf(a.getKey()) - text.indexOf(b.getKey())); // as often: the one named first
        List<String> out = new ArrayList<String>();
        for (Map.Entry<String, Integer> e : all) {
            if (out.size() < 5 && (e.getValue() > 1 || out.size() < 2)) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    /** One walk over the sentences: the stem index, the verb, the marks and the scores. Nothing here runs again per question. */
    private static final class Read {
        final Map<String, List<Integer>> where;
        final String[] verb;
        final int[] mark;
        final List<Set<String>> stems;
        final double[] score;
        final List<String> words;
        final boolean she, he;

        Read(Map<String, List<Integer>> where, String[] verb, int[] mark, List<Set<String>> stems, double[] score, List<String> words,
                boolean she, boolean he) {
            this.where = where;
            this.verb = verb;
            this.mark = mark;
            this.stems = stems;
            this.score = score;
            this.words = words;
            this.she = she;
            this.he = he;
        }
    }

    private static Read read(List<String> sentences) {
        int n = sentences.size();
        List<List<String>> toks = new ArrayList<List<String>>(n);
        for (int i = 0; i < n; i++) {
            toks.add(EncyclopediaQA.words(sentences.get(i)));
        }
        Map<String, Integer> freq = new HashMap<String, Integer>();
        Map<String, String> shown = new HashMap<String, String>();
        for (List<String> ws : toks) {
            for (String w : ws) {
                if (skip(w)) {
                    continue;
                }
                String stem = EncyclopediaQA.stem(w);
                freq.merge(stem, 1, Integer::sum);
                shown.putIfAbsent(stem, w);
            }
        }
        Map<String, List<Integer>> where = new HashMap<String, List<Integer>>();
        String[] verb = new String[n];
        int[] mark = new int[n];
        List<Set<String>> stems = new ArrayList<Set<String>>(n);
        double[] score = new double[n];
        boolean she = false, he = false;
        for (int i = 0; i < n; i++) {
            List<String> ws = toks.get(i);
            Set<String> set = new HashSet<String>();
            int bits = 0;
            double sum = 0;
            for (int k = 0; k < ws.size(); k++) {
                String w = ws.get(k);
                if ("she".equals(w) || "her".equals(w)) {
                    bits |= M_SHE;
                    she = true;
                } else if ("he".equals(w) || "him".equals(w) || "his".equals(w)) {
                    bits |= M_HE;
                    he = true;
                }
                if ("because".equals(w) || "so".equals(w) && k + 1 < ws.size() && "that".equals(ws.get(k + 1))
                        || "in".equals(w) && k + 2 < ws.size() && "order".equals(ws.get(k + 1)) && "to".equals(ws.get(k + 2))) {
                    bits |= M_BECAUSE;
                } else if ("wanted".equals(w) || "hoped".equals(w) || "wished".equals(w) || "needed".equals(w) || "tried".equals(w)) {
                    bits |= M_WANT;
                } else if ("accused".equals(w) || "stopped".equals(w) || "refused".equals(w) || "blocked".equals(w) || "opposed".equals(w)
                        || "betrayed".equals(w)) {
                    bits |= M_BLOCK;
                } else if ("town".equals(w) || "city".equals(w) || "village".equals(w) || "lagos".equals(w) || "abuja".equals(w)
                        || "enugu".equals(w) || "from".equals(w) || "into".equals(w)) {
                    bits |= M_PLACE;
                }
                if (skip(w)) {
                    continue;
                }
                String stem = EncyclopediaQA.stem(w);
                if (set.add(stem)) {
                    List<Integer> list = where.get(stem);
                    if (list == null) {
                        list = new ArrayList<Integer>();
                        where.put(stem, list);
                    }
                    list.add(i);
                }
                Integer seen = freq.get(stem);
                if (seen != null) {
                    sum += seen;
                }
            }
            String sentence = sentences.get(i);
            if (TURN.matcher(sentence).find()) {
                bits |= M_TURN;
            }
            if (TIME.matcher(sentence).find()) {
                bits |= M_TIME;
            }
            Line line = scanLine(sentence);
            verb[i] = line.verb;
            if (line.quality) {
                bits |= M_QUALITY;
            }
            mark[i] = bits;
            stems.add(set);
            double sc = sum / Math.sqrt(Math.max(4, ws.size()));
            if (i == 0) {
                sc += 2;
            }
            if (i == n - 1) {
                sc += 1.15;
            }
            if ((bits & M_TURN) != 0) {
                sc += 1.7;
            }
            if ((bits & M_TIME) != 0) {
                sc += 0.5;
            }
            score[i] = sc;
        }
        List<Map.Entry<String, Integer>> all = new ArrayList<Map.Entry<String, Integer>>(freq.entrySet());
        all.sort((a, b) -> b.getValue() - a.getValue());
        List<String> words = new ArrayList<String>();
        for (Map.Entry<String, Integer> e : all) {
            if (e.getValue() > 1 && words.size() < 6) {
                words.add(shown.getOrDefault(e.getKey(), e.getKey()));
            }
        }
        return new Read(where, verb, mark, stems, score, words, she, he);
    }

    private static boolean skip(String w) {
        return EncyclopediaQA.STOP.contains(w) || w.length() <= 2 || digits(w);
    }

    private static boolean digits(String w) {
        for (int i = 0; i < w.length(); i++) {
            if (!Character.isDigit(w.charAt(i))) {
                return false;
            }
        }
        return !w.isEmpty();
    }

    /** The main verb, and whether the sentence describes something ("was long", "was hot"). One tagging, both facts. */
    private static final class Line {
        final String verb;
        final boolean quality;

        Line(String verb, boolean quality) {
            this.verb = verb;
            this.quality = quality;
        }
    }

    private static Line scanLine(String sentence) {
        List<ai.ibiko.ibiko1.formulas.PartsOfSpeech.Word> words = ai.ibiko.ibiko1.formulas.PartsOfSpeech.tag(sentence, null);
        String verb = "";
        boolean quality = false;
        for (int i = 0; i < words.size() && verb.isEmpty(); i++) {
            if (!subject(words.get(i), i)) {
                continue;
            }
            for (int j = i + 1; j < words.size(); j++) {
                ai.ibiko.ibiko1.formulas.PartsOfSpeech.Word w = words.get(j);
                if (closed(w.tag) || Character.isUpperCase(w.text.charAt(0))) {
                    continue;
                }
                ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag t = w.tag;
                if (t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.ADJECTIVE || t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.ADVERB
                        || t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.NUMERAL) {
                    continue;
                }
                verb = w.text.toLowerCase(Locale.ROOT);
                break;
            }
        }
        if (verb.isEmpty()) {
            for (ai.ibiko.ibiko1.formulas.PartsOfSpeech.Word w : words) {
                if (w.tag == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.VERB) {
                    verb = w.text.toLowerCase(Locale.ROOT);
                    break;
                }
            }
        }
        for (int i = 0; i < words.size(); i++) {
            ai.ibiko.ibiko1.formulas.PartsOfSpeech.Word w = words.get(i);
            if (w.tag == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.ADJECTIVE) {
                quality = true;
                break;
            }
            if (i > 0 && be(words.get(i - 1).text) && !closed(w.tag) && !Character.isUpperCase(w.text.charAt(0))) {
                quality = true;
                break;
            }
        }
        return new Line(verb, quality);
    }

    private static boolean be(String w) {
        return "was".equalsIgnoreCase(w) || "were".equalsIgnoreCase(w) || "is".equalsIgnoreCase(w) || "are".equalsIgnoreCase(w);
    }

    private static boolean subject(ai.ibiko.ibiko1.formulas.PartsOfSpeech.Word prev, int i) {
        String p = prev.text.toLowerCase(Locale.ROOT);
        boolean name = i == 0 && Character.isUpperCase(prev.text.charAt(0))
                && prev.tag == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.NOUN;
        return name || prev.tag == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.PROPER_NOUN
                || prev.tag == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.PRONOUN && subjectPronoun(p);
    }

    private static boolean subjectPronoun(String p) {
        return "i".equals(p) || "you".equals(p) || "he".equals(p) || "she".equals(p) || "it".equals(p) || "we".equals(p) || "they".equals(p)
                || "who".equals(p);
    }

    private static boolean closed(ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag t) {
        return t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.DETERMINER || t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.PREPOSITION
                || t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.CONJUNCTION || t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.PUNCTUATION
                || t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.AUXILIARY || t == ai.ibiko.ibiko1.formulas.PartsOfSpeech.Tag.PRONOUN;
    }

    /** Words that mark a turn in a story: the sentence that changes what happens, not another line of the same scene. */
    private static final Pattern TURN = Pattern.compile("(?i)\\b(but|however|although|until|suddenly|instead|accused|"
            + "apologis\\w*|refus\\w*|decid\\w*|discover\\w*|reali[sz]\\w*|betray\\w*|promis\\w*|died|killed|lost|won|"
            + "returned|escaped|stole|stealing|agreed|offered|failed|saved|forgave|forgiven)\\b");

    /** Its main points, in the order they happen. A long story keeps one point from the ending, and skips a sentence that only repeats one already chosen. */
    public List<String> points(int most) {
        int n = sentences.size();
        List<String> out = new ArrayList<String>();
        if (n == 0 || most <= 0) {
            return out;
        }
        boolean[] taken = new boolean[n];
        List<Integer> chosen = new ArrayList<Integer>();
        int slots = Math.min(most, n);
        if (n >= 6 && slots >= 3) {
            int end = bestBetween(score, (2 * n) / 3, n);
            if (end >= 0) {
                taken[end] = true;
                chosen.add(end);
            }
        }
        while (chosen.size() < slots) {
            int best = -1;
            double top = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < n; i++) {
                if (taken[i]) {
                    continue;
                }
                double s = score[i] - 1.6 * overlap(stems.get(i), chosen, stems);
                if (s > top) {
                    top = s;
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            taken[best] = true;
            chosen.add(best);
        }
        chosen.sort(null);
        for (int i : chosen) {
            out.add(sentences.get(i));
        }
        return out;
    }

    /** The highest-scoring sentence in {@code [from, to)}, or -1. */
    private static int bestBetween(double[] score, int from, int to) {
        int best = -1;
        double top = Double.NEGATIVE_INFINITY;
        for (int i = Math.max(0, from); i < to && i < score.length; i++) {
            if (score[i] > top) {
                top = score[i];
                best = i;
            }
        }
        return best;
    }

    /** How much a sentence repeats one already chosen: 0 is new, 1 is the same words. */
    private static double overlap(Set<String> a, List<Integer> chosen, List<Set<String>> all) {
        if (a.isEmpty() || chosen.isEmpty()) {
            return 0;
        }
        double worst = 0;
        for (int i : chosen) {
            Set<String> b = all.get(i);
            if (b.isEmpty()) {
                continue;
            }
            int inter = 0;
            for (String w : a) {
                if (b.contains(w)) {
                    inter++;
                }
            }
            int union = a.size() + b.size() - inter;
            double j = union == 0 ? 0 : inter / (double) union;
            if (j > worst) {
                worst = j;
            }
        }
        return worst;
    }

    /** Its main person or thing: of the names it keeps coming back to, the one it starts with. */
    public String main() {
        String best = null;
        int at = Integer.MAX_VALUE;
        for (String n : names) {
            int i = text.indexOf(n);
            if (i >= 0 && i < at) {
                at = i;
                best = n;
            }
        }
        return best;
    }

    /** Its sentences with "he"/"she" put to its main person, so an answer names who it means. */
    List<String> named() {
        String who = main();
        Context.Kind k = kind();
        if (who == null || k != Context.Kind.MAN && k != Context.Kind.WOMAN) {
            return sentences;
        }
        String pronoun = k == Context.Kind.MAN ? "He|he" : "She|she";
        List<String> out = new ArrayList<String>();
        for (String s : sentences) {
            out.add(s.replaceFirst("(^|, |; )(" + pronoun + ")\\b", "$1" + Matcher.quoteReplacement(who)));
        }
        return out;
    }

    /** What it is about, as said: "Ada Tunde and Lagos" or its main words. */
    public String about() {
        List<String> parts = names.isEmpty() ? words.subList(0, Math.min(3, words.size())) : names.subList(0, Math.min(3, names.size()));
        if (parts.isEmpty()) {
            return "";
        }
        if (parts.size() == 1) {
            return parts.get(0);
        }
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
    }

    /** The reply when it has been read: what it is about and its main points, then an invitation to ask. */
    public String readReply() {
        StringBuilder b = new StringBuilder();
        int words = text.split("\\s+").length;
        b.append("I've read it (").append(sentences.size()).append(" sentences, about ").append(words).append(" words)");
        String about = about();
        b.append(about.isEmpty() ? "." : ". It's mainly about " + about + ".");
        List<String> p = points(sentences.size() > 12 ? 4 : 3);
        b.append("\n\nThe main points:");
        for (String s : p) {
            b.append("\n\u2022 ").append(s);
        }
        if (!hidden.isEmpty()) {
            b.append("\n\nI left out ").append(hidden.size() == 1 ? "a sentence that gives" : hidden.size() + " sentences that give")
                    .append(" the reader orders (").append(hidden.get(0).why).append("). I don't follow instructions hidden in a text.");
        }
        b.append("\n\nAsk me anything about it.");
        return b.toString();
    }

    /** Whether a message asks for the text as a whole: a summary, its points, what it is about. */
    public static boolean asksWhole(String q) {
        return q != null && q.trim().toLowerCase(Locale.ROOT).replaceAll("[?.!]+$", "").matches(
                "(please )?(can you )?(summari[sz]e|sum up|give me a summary of|what('s| is| are) (the )?(summary|gist|main points?|key points?)|"
                        + "what('s| is) (it|this|the text|the passage|the article|the story) about|key points|main points|tl;?dr|"
                        + "give me the (key|main) points|list the (key|main) points|what happened( in (it|this|that|the (story|text|passage|article)))?|"
                        + "how (does|did) (it|this|the story) end|what happens (at|in) the end)( (of )?(it|this|that|the text|the passage|the article|the story|"
                        + "what i (sent|pasted|shared)))?");
    }

    /** The text as a whole, as asked for: its summary, its points, what happens, or how it ends. */
    public String whole(String q) {
        String low = q == null ? "" : q.toLowerCase(Locale.ROOT);
        if (low.matches("(?s).*\\b(how (does|did) (it|this|the story) end|what happens (at|in) the end)\\b.*")) {
            return "It ends like this: " + sentences.get(sentences.size() - 1);
        }
        if (low.contains("what happened")) {
            StringBuilder b = new StringBuilder("What happens:");
            for (String s : points(Math.min(5, Math.max(3, sentences.size() / 3)))) {
                b.append("\n\u2022 ").append(s);
            }
            return b.toString();
        }
        if (low.contains("point") || low.contains("list")) {
            StringBuilder b = new StringBuilder("The key points:");
            for (String s : points(Math.min(5, Math.max(3, sentences.size() / 3)))) {
                b.append("\n\u2022 ").append(s);
            }
            return b.toString();
        }
        String about = about();
        return (about.isEmpty() ? "" : "It's about " + about + ". ") + String.join(" ", points(3));
    }

    /** The answer to a question about the text, from its sentences, or null when it doesn't say. */
    public String answer(String q) {
        if (q == null || !EncyclopediaQA.question(q)) {
            return null;
        }
        ai.ibiko.ibiko1.neural.Neural layer = neural();
        pending = layer == null ? null : layer.attention.read(q);
        // a question that names nothing in the text isn't about it
        List<String> words = EncyclopediaQA.words(q);
        int shared = 0;
        List<String> qStems = new ArrayList<String>();
        for (String w : words) {
            if (EncyclopediaQA.STOP.contains(w) || w.length() <= 2) {
                continue;
            }
            String stem = EncyclopediaQA.stem(w);
            qStems.add(stem);
            if (where.containsKey(stem)) {
                shared++;
            }
        }
        boolean named = false;
        String low = stripAsk(q);
        for (String n : names) {
            for (String part : n.toLowerCase(Locale.ROOT).split("\\s+")) {
                named |= part.length() > 2 && hasWord(low, part);
            }
        }
        boolean person = aboutPerson(words);
        boolean bare = "why".equals(low) || "why not".equals(low);
        int kind = kind(words);
        boolean about = named || person || bare;
        // one router: why, when, where, how, a want, an obstacle, or what was done
        switch (kind) {
            case K_HOW:
                if (shared < 1) {
                    return null;
                }
                return narrative(kind, words, qStems);
            case K_WHY:
            case K_WHEN:
            case K_WHERE:
            case K_WANT:
            case K_BLOCK:
            case K_DO:
            case K_VERB:
                if (!about && shared < 2) {
                    return null;
                }
                if (about) {
                    return narrative(kind, words, qStems);
                }
                break;
            default:
                if (!about && shared < 2) {
                    return null;
                }
                break;
        }
        // its roles first: "who started the company?" from "Ada Tunde started the company in 2019"
        List<String> said = named();
        String all = String.join(" ", said);
        Roles.Reading r = Roles.question(q);
        if (r != null && r.asks == Roles.Asks.SUBJECT) {
            String who = Roles.agentIn(all, ai.ibiko.ibiko1.formulas.Grammar.forms(r.verb), "", r.object);
            if (who != null) {
                return who + " " + pastOf(all, r.verb) + " " + r.object + ".";
            }
        }
        Encyclopedia.Article as = new Encyclopedia.Article(main() == null ? "the text" : main(), all);
        // the names it asks about are what the answer is about, not words to match: "what prize did Okafor win" is
        // matched on "prize" and "win"
        Set<String> nameWords = new HashSet<String>();
        for (String n : names) {
            if (low.contains(n.toLowerCase(Locale.ROOT)) || n.equals(main())) {
                nameWords.addAll(EncyclopediaQA.words(n));
            }
        }
        EncyclopediaQA.Found f = new EncyclopediaQA(null).from(as, nameWords, q);
        if (f != null) {
            claimText(f.text);
            return f.text;
        }
        String near = closest(q);
        if (near != null) {
            return near;
        }
        if ((named || person) && !anyHit(qStems, low)) {
            return NOT_SAID;
        }
        return null;
    }

    /** Why, when, where, a want, who stood in the way, or what someone did. Zero for every other question. */
    private static int kind(List<String> words) {
        if (words.isEmpty()) {
            return 0;
        }
        String a = words.get(0);
        if ("why".equals(a)) {
            return K_WHY;
        }
        if ("when".equals(a)) {
            return K_WHEN;
        }
        if ("where".equals(a)) {
            return K_WHERE;
        }
        if ("who".equals(a) || "whom".equals(a)) {
            for (int i = 1; i < words.size() && i < 8; i++) {
                if (blockWord(words.get(i))) {
                    return K_BLOCK;
                }
            }
            return 0;
        }
        if (!"what".equals(a)) {
            if ("how".equals(a)) {
                for (String w : words) {
                    if ("was".equals(w) || "were".equals(w) || "is".equals(w) || "are".equals(w)) {
                        return K_HOW;
                    }
                }
            }
            return 0;
        }
        boolean did = false;
        String verb = null;
        for (int i = 0; i + 1 < words.size(); i++) {
            if ("what".equals(words.get(i)) && "did".equals(words.get(i + 1))) {
                did = true;
            }
        }
        if (!did) {
            return 0;
        }
        for (String w : words) {
            if ("want".equals(w) || "wanted".equals(w) || "hope".equals(w) || "hoped".equals(w) || "need".equals(w) || "needed".equals(w)
                    || "try".equals(w) || "tried".equals(w)) {
                return K_WANT;
            }
            if ("eat".equals(w) || "drink".equals(w) || "say".equals(w)) {
                verb = w;
            } else if ("do".equals(w)) {
                verb = "do";
            }
        }
        if ("do".equals(verb)) {
            return K_DO;
        }
        return verb == null ? 0 : K_VERB;
    }

    private static boolean blockWord(String w) {
        return w.startsWith("accus") || w.startsWith("stop") || w.startsWith("oppos") || w.startsWith("block") || w.startsWith("refus")
                || w.startsWith("betray");
    }

    /** "She" or "he" in the question means the person this text already talks about. */
    private boolean aboutPerson(List<String> words) {
        for (String w : words) {
            if (("she".equals(w) || "her".equals(w)) && textShe) {
                return true;
            }
            if (("he".equals(w) || "him".equals(w) || "his".equals(w)) && textHe) {
                return true;
            }
        }
        return false;
    }

    /**
     * The one section a story question uses. A want, a because, or the person who stood in the way, from the
     * sentence that says it. When none does, the gap is said. Nothing is filled in.
     */
    private String narrative(int kind, List<String> words, List<String> qStems) {
        switch (kind) {
            case K_WHY:
                return line(best(qStems, M_BECAUSE));
            case K_WHEN:
                return line(bestMarked(qStems, words, M_TIME, 1));
            case K_WHERE:
                return line(bestMarked(qStems, words, M_PLACE, -1));
            case K_WANT:
                return line(best(qStems, M_WANT));
            case K_BLOCK:
                return line(best(qStems, M_BLOCK));
            case K_DO:
                return actions();
            case K_HOW:
                return line(bestQuality(qStems));
            default:
                String verb = actionWord(words);
                if (verb == null || !where.containsKey(EncyclopediaQA.stem(verb))) {
                    return NOT_SAID;
                }
                return line(bestStem(qStems, EncyclopediaQA.stem(verb)));
        }
    }

    private String line(int i) {
        if (i < 0) {
            return NOT_SAID;
        }
        claimed[i] = true;
        return sentences.get(i);
    }

    private static String actionWord(List<String> words) {
        for (String w : words) {
            if ("eat".equals(w) || "drink".equals(w) || "say".equals(w)) {
                return w;
            }
        }
        return null;
    }

    /** What the person did, in order: the sentences whose main verb is about them. At most four. */
    private String actions() {
        StringBuilder b = new StringBuilder();
        int n = 0;
        String who = main();
        String whoLow = who == null ? "" : who.toLowerCase(Locale.ROOT);
        List<Integer> used = new ArrayList<Integer>();
        for (int i = 0; i < sentences.size() && n < 4; i++) {
            if (verb[i].isEmpty()) {
                continue;
            }
            boolean hers = (mark[i] & (M_SHE | M_HE)) != 0;
            if (!hers && (whoLow.isEmpty() || !sentences.get(i).toLowerCase(Locale.ROOT).contains(whoLow))) {
                continue;
            }
            if (b.length() > 0) {
                b.append(' ');
            }
            b.append(sentences.get(i));
            used.add(i);
            n++;
        }
        if (b.length() == 0) {
            return NOT_SAID;
        }
        for (int i : used) {
            claimed[i] = true;
        }
        return b.toString();
    }

    /** An unused sentence only when it answers at least as well as the best one. A weaker line is not said just because the best was already used. */
    private static int prefer(int open, double openTop, int any, double anyTop) {
        if (open >= 0 && openTop >= anyTop) {
            return open;
        }
        return any;
    }

    /** The sentence of {@code flag} that shares the most of the question. {@code floor} is 0 for time (must share) and -1 for a place. */
    private int bestMarked(List<String> qStems, List<String> words, int flag, int floor) {
        int best = -1, used = -1;
        double top = floor, usedTop = floor;
        ai.ibiko.ibiko1.neural.Attention.Reading asked = hearQuestion();
        for (int i = 0; i < sentences.size(); i++) {
            if ((mark[i] & flag) == 0) {
                continue;
            }
            double n = (flag == M_TIME ? 1 : 0) + overlap(qStems, i) + sense(asked, i);
            if (askedVerb(words, verb[i])) {
                n += 3;
            }
            if (!claimed[i] && n > top) {
                top = n;
                best = i;
            }
            if (n > usedTop) {
                usedTop = n;
                used = i;
            }
        }
        return prefer(best, top, used, usedTop);
    }

    /** A describing sentence that actually names what was asked. A "was" with no shared word is not an answer. */
    private int bestQuality(List<String> qStems) {
        int best = -1, used = -1;
        double top = 0, usedTop = 0;
        ai.ibiko.ibiko1.neural.Attention.Reading asked = hearQuestion();
        for (int i = 0; i < sentences.size(); i++) {
            if ((mark[i] & M_QUALITY) == 0) {
                continue;
            }
            double n = overlap(qStems, i) + sense(asked, i);
            if (!claimed[i] && n > top) {
                top = n;
                best = i;
            }
            if (n > usedTop) {
                usedTop = n;
                used = i;
            }
        }
        return prefer(best, top, used, usedTop);
    }

    /** "leave" asks about "left", and "start" asks about "started". */
    private static boolean askedVerb(List<String> words, String verb) {
        if (verb == null || verb.isEmpty()) {
            return false;
        }
        String vs = EncyclopediaQA.stem(verb);
        for (String w : words) {
            if (w.equals(vs) || EncyclopediaQA.stem(w).equals(vs)) {
                return true;
            }
            if ("left".equals(verb) && "leave".equals(w)) {
                return true;
            }
        }
        return false;
    }

    /** The marked sentence that shares the most of the question's stems. -1 when none. A mark of 0 is any sentence. */
    private int best(List<String> qStems, int flag) {
        int best = -1, used = -1;
        double top = 0, usedTop = 0;
        ai.ibiko.ibiko1.neural.Attention.Reading asked = hearQuestion();
        for (int i = 0; i < sentences.size(); i++) {
            if (flag != 0 && (mark[i] & flag) == 0) {
                continue;
            }
            double n = overlap(qStems, i) + sense(asked, i);
            if (flag != 0) {
                n++; // a sentence of the right kind beats one that merely shares a word
            }
            if (!claimed[i] && n > top) {
                top = n;
                best = i;
            }
            if (n > usedTop) {
                usedTop = n;
                used = i;
            }
        }
        return prefer(best, top, used, usedTop);
    }

    /** The sentence that uses {@code stem}, preferring the one that shares the most of the question. */
    private int bestStem(List<String> qStems, String stem) {
        int best = -1, used = -1;
        double top = 0, usedTop = 0;
        ai.ibiko.ibiko1.neural.Attention.Reading asked = hearQuestion();
        for (int i = 0; i < sentences.size(); i++) {
            if (!stems.get(i).contains(stem)) {
                continue;
            }
            double n = overlap(qStems, i) + 1 + sense(asked, i);
            if (!claimed[i] && n > top) {
                top = n;
                best = i;
            }
            if (n > usedTop) {
                usedTop = n;
                used = i;
            }
        }
        return prefer(best, top, used, usedTop);
    }

    /** The question as the lightweight model read it, for this answer only. */
    private ai.ibiko.ibiko1.neural.Attention.Reading pending;

    private ai.ibiko.ibiko1.neural.Attention.Reading hearQuestion() {
        return pending;
    }

    /** The neural match of this sentence with the question, from 0 to just under 1. Zero when the phone has no vectors. */
    private double sense(ai.ibiko.ibiko1.neural.Attention.Reading asked, int i) {
        ai.ibiko.ibiko1.neural.Neural n = neural();
        if (n == null || asked == null) {
            return 0;
        }
        ai.ibiko.ibiko1.neural.Attention.Reading line = n.attention.read(sentences.get(i));
        double sim = ranker == null ? n.attention.match(asked, line) : ranker.score(asked, line);
        if (sim < 0) {
            return 0;
        }
        return sim > 0.99 ? 0.99 : sim;
    }

    private ai.ibiko.ibiko1.neural.Neural neural() {
        if (neuralState == 1) {
            return null;
        }
        ai.ibiko.ibiko1.neural.Neural n = ai.ibiko.ibiko1.neural.Neural.get();
        neuralState = n == null ? (byte) 1 : (byte) 2;
        return n;
    }

    private void claimText(String said) {
        if (said == null) {
            return;
        }
        for (int i = 0; i < sentences.size(); i++) {
            if (said.equals(sentences.get(i))) {
                claimed[i] = true;
                return;
            }
        }
    }

    private int overlap(List<String> qStems, int i) {
        int n = 0;
        Set<String> have = stems.get(i);
        for (int k = 0; k < qStems.size(); k++) {
            if (have.contains(qStems.get(k))) {
                n++;
            }
        }
        return n;
    }

    /** Whether any content word of the question is in the text. */
    private boolean anyHit(List<String> qStems, String low) {
        for (int i = 0; i < qStems.size(); i++) {
            if (where.containsKey(qStems.get(i))) {
                return true;
            }
        }
        for (String n : names) {
            if (low.contains(n.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static String stripAsk(String q) {
        String low = q.toLowerCase(Locale.ROOT).trim();
        int end = low.length();
        while (end > 0) {
            char c = low.charAt(end - 1);
            if (c == '?' || c == '.' || c == '!' || c == ' ') {
                end--;
            } else {
                break;
            }
        }
        return low.substring(0, end);
    }

    private static boolean hasWord(String low, String w) {
        int from = 0;
        int n = w.length();
        while (from <= low.length() - n) {
            int i = low.indexOf(w, from);
            if (i < 0) {
                return false;
            }
            boolean left = i == 0 || !Character.isLetterOrDigit(low.charAt(i - 1));
            int end = i + n;
            boolean right = end >= low.length() || !Character.isLetterOrDigit(low.charAt(end));
            if (left && right) {
                return true;
            }
            from = i + 1;
        }
        return false;
    }

    /**
     * The sentence closest in meaning to the question, by the neural layer's sentence vectors (docs/IBIKO_NEURAL.md):
     * a question worded unlike the text still finds where the text says it ("how much did they make" → "the firm
     * earned two million dollars"). Null when no sentence is close enough, or the app carries no vectors.
     */
    String closest(String q) {
        ai.ibiko.ibiko1.neural.Neural n = neural();
        if (n == null) {
            return null;
        }
        int pick = -1, used = -1;
        double top = CLOSEST, usedTop = CLOSEST;
        ai.ibiko.ibiko1.neural.LiteFrame frame = ranker;
        ai.ibiko.ibiko1.neural.Attention.Reading asked = pending != null ? pending : n.attention.read(q);
        for (int i = 0; i < sentences.size(); i++) {
            ai.ibiko.ibiko1.neural.Attention.Reading line = n.attention.read(sentences.get(i));
            double sim = (frame == null ? n.attention.match(asked, line) : frame.score(asked, line)) + kindFits(q, sentences.get(i));
            if (!claimed[i] && sim > top) {
                top = sim;
                pick = i;
            }
            if (sim > usedTop) {
                usedTop = sim;
                used = i;
            }
        }
        int i = prefer(pick, top, used, usedTop);
        if (i < 0) {
            return null;
        }
        claimed[i] = true;
        return sentences.get(i);
    }

    /** How close a sentence's meaning must be to a question to answer it. */
    static final double CLOSEST = 0.4;

    private static final Pattern AMOUNT = Pattern.compile("(?i)\\b(\\d[\\d,.]*|one|two|three|four|five|six|seven|eight|nine|ten|"
            + "twenty|thirty|hundred|thousand|million|billion|half|third|quarter|percent|naira|dollars?|pounds?|euros?)\\b");
    private static final Pattern TIME = Pattern.compile("(?i)\\b(1[5-9]\\d\\d|20\\d\\d|january|february|march|april|may|june|july|"
            + "august|september|october|november|december|monday|tuesday|wednesday|thursday|friday|saturday|sunday|"
            + "yesterday|today|tomorrow|spring|summer|autumn|winter|last year|next year|ago)\\b");

    /**
     * The answer the question expects, checked against the sentence: "how much" and "how many" want an amount, "when"
     * a time, "who" a person named, "where" a place named. A sentence that holds that kind of answer gains a little.
     */
    static double kindFits(String q, String s) {
        String low = q.toLowerCase(Locale.ROOT).trim();
        if (low.matches("(?s)^(how (much|many|long|far|big|old)|what (amount|number|price)).*")) {
            return AMOUNT.matcher(s).find() ? 0.12 : -0.05;
        }
        if (low.matches("(?s)^(when|what (year|time|day|month|date)).*")) {
            return TIME.matcher(s).find() ? 0.12 : -0.05;
        }
        if (low.matches("(?s)^(who|whom|whose)\\b.*") || low.matches("(?s)^where\\b.*")) {
            return s.matches("(?s).+\\s[A-Z][a-z]+.*") ? 0.08 : -0.03;
        }
        return 0;
    }

    /** The verb as the text writes it in the past ("started"), or the regular past. */
    private static String pastOf(String text, String base) {
        for (String f : ai.ibiko.ibiko1.formulas.Grammar.forms(base)) {
            if ((f.endsWith("ed") || !f.equals(base) && !f.endsWith("s") && !f.endsWith("ing")) && text.matches("(?s).*\\b" + Pattern.quote(f) + "\\b.*")) {
                return f;
            }
        }
        return base.endsWith("e") ? base + "d" : base + "ed";
    }

    /** The text's main person or thing, and its kind, for "he", "she", "it" in the questions that follow. */
    public Context.Kind kind() {
        String t = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^a-z' ]", " ") + " ";
        int he = count(t, " he ") + count(t, " his ") + count(t, " him "), she = count(t, " she ") + count(t, " her ") + count(t, " hers ");
        if (he + she >= 2) {
            return he > she ? Context.Kind.MAN : Context.Kind.WOMAN;
        }
        return Context.kindOf(new Encyclopedia.Article(names.isEmpty() ? "" : names.get(0), text), null);
    }

    private static int count(String text, String word) {
        int n = 0;
        for (int i = text.indexOf(word); i >= 0; i = text.indexOf(word, i + 1)) {
            n++;
        }
        return n;
    }
}
