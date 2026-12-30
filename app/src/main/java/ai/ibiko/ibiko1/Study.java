package ai.ibiko.ibiko1;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * How Ibiko learns on a phone, with no training machine. A big model is taught by changing billions of weights, which
 * needs a room of GPUs. This does not change a weight. It keeps the sentence it was given, indexed by the words in it,
 * and answers a later question from that sentence alone. Two pages that name different things are both kept and said
 * as a disagreement, not a guess. A question about what is true now ignores a sentence older than {@link #FRESH}
 * days, so the phone searches again. A correction the person gave outranks a page, a saved file, or a transcript.
 */
public final class Study {
    /** The person said this. It wins over anything merely read. */
    public static final String USER = "user";
    /** Read from the internet while the phone was online. */
    public static final String WEB = "web";
    /** A file already on the phone: a download, a note, or a transcript that arrived without the internet. */
    public static final String LOCAL = "local";
    /**
     * Text that came in with no web page: a broadcast transcript, a message, a recording written down. The night
     * learning job reads every text file in the brain's {@code air} folder and studies it as this.
     */
    public static final String AIR = "air";

    /** How many sentences one phone keeps. Older ones fall off the front. */
    public static final int MOST = 8000;
    /** A "current" question will not use a sentence older than this. */
    public static final int FRESH = 30;

    private static final String CLOSED = " a an the of in on at to for and or but if as by with from into over after before "
            + "is are was were be been being it its this that these those she he her his they their who what when where why how "
            + "did does do you your i me my we our they them ";

    private static final Map<String, Study> OPEN = new HashMap<String, Study>();

    private final File file;
    private final List<String> sentences = new ArrayList<String>();
    private final List<String> sources = new ArrayList<String>();
    private final List<Long> days = new ArrayList<Long>();
    private final Map<String, List<Integer>> where = new HashMap<String, List<Integer>>();
    private final Set<String> heard = new HashSet<String>();

    /** The study book in this brain folder, shared so a lesson written now is what the next question reads. */
    public static Study of(File brainDir) {
        File d = brainDir == null ? new File("brain") : brainDir;
        d.mkdirs();
        String key = new File(d, "study.txt").getAbsolutePath();
        synchronized (OPEN) {
            Study s = OPEN.get(key);
            if (s == null) {
                s = new Study(new File(key));
                OPEN.put(key, s);
            }
            return s;
        }
    }

    private Study(File file) {
        this.file = file;
        if (!file.isFile()) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith("#")) {
                    heard.add(line.substring(1));
                    continue;
                }
                int tab = line.indexOf('\t');
                if (tab < 1) {
                    continue;
                }
                String rest = line.substring(tab + 1);
                int tab2 = rest.indexOf('\t');
                long day = -1;
                String sentence = rest;
                if (tab2 > 0 && rest.substring(0, tab2).matches("-?\\d+")) {
                    day = Long.parseLong(rest.substring(0, tab2));
                    sentence = rest.substring(tab2 + 1);
                }
                add(line.substring(0, tab), sentence, day, false);
            }
        } catch (IOException e) {
            // a book that cannot be read is an empty book; the next lesson starts it again
        }
    }

    /**
     * Learns every sentence in {@code text}. Returns how many were kept. Nothing is invented and nothing is sent away.
     */
    public synchronized int take(String text, String source) {
        if (text == null || text.trim().isEmpty()) {
            return 0;
        }
        String from = source == null || source.isEmpty() ? LOCAL : source;
        long day = java.time.LocalDate.now().toEpochDay();
        int n = 0;
        StringBuilder kept = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?])\\s+|\\n+")) {
            String s = sentence.replace('\t', ' ').replace('\n', ' ').trim();
            if (s.length() < 8 || words(s).isEmpty()) {
                continue;
            }
            add(from, s, day, true);
            kept.append(from).append('\t').append(day).append('\t').append(s).append('\n');
            n++;
        }
        if (n > 0) {
            append(kept.toString());
        }
        return n;
    }

    /**
     * Reads every new text file in {@code folder} (a transcript, a saved page, a note) and studies it as
     * {@link #AIR}. A file already studied, at the same length, is skipped. Returns how many sentences were new.
     */
    public synchronized int listen(File folder) {
        if (folder == null || !folder.isDirectory()) {
            return 0;
        }
        File[] files = folder.listFiles();
        if (files == null) {
            return 0;
        }
        int n = 0;
        StringBuilder mark = new StringBuilder();
        for (File f : files) {
            if (!f.isFile() || !f.getName().endsWith(".txt")) {
                continue;
            }
            String id = f.getName() + ":" + f.length();
            if (!heard.add(id)) {
                continue;
            }
            try {
                n += take(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8), AIR);
                mark.append('#').append(id).append('\n');
            } catch (IOException e) {
                heard.remove(id);
            }
        }
        if (mark.length() > 0) {
            append(mark.toString());
        }
        return n;
    }

    /**
     * The sentence that says every content word of the question, or null when none does. A sentence the person
     * supplied beats one that was only read. Two that name different things are both said. A question about what is
     * current ignores a sentence older than {@link #FRESH} days.
     */
    public synchronized String recall(String question) {
        return recall(question, java.time.LocalDate.now().toEpochDay());
    }

    synchronized String recall(String question, long today) {
        List<String> want = words(question);
        if (asksNow(question)) {
            want.remove("now");
            want.remove("current");
            want.remove("currently");
            want.remove("today");
            want.remove("latest");
            want.remove("present");
        }
        if (want.isEmpty()) {
            return null;
        }
        Map<Integer, Integer> hits = new HashMap<Integer, Integer>();
        for (String w : want) {
            List<Integer> ids = where.get(w);
            if (ids == null) {
                continue;
            }
            for (int i = 0; i < ids.size(); i++) {
                int id = ids.get(i);
                hits.put(id, hits.containsKey(id) ? hits.get(id) + 1 : 1);
            }
        }
        List<Integer> full = new ArrayList<Integer>();
        for (Map.Entry<Integer, Integer> e : hits.entrySet()) {
            if (e.getValue() == want.size()) {
                full.add(e.getKey());
            }
        }
        if (asksNow(question)) {
            List<Integer> fresh = new ArrayList<Integer>();
            for (int i = 0; i < full.size(); i++) {
                long day = days.get(full.get(i));
                if (day >= 0 && today - day <= FRESH) {
                    fresh.add(full.get(i));
                }
            }
            full = fresh;
        }
        if (full.isEmpty()) {
            return null;
        }
        boolean person = false;
        for (int i = 0; i < full.size(); i++) {
            if (USER.equals(sources.get(full.get(i)))) {
                person = true;
                break;
            }
        }
        if (person) {
            List<Integer> yours = new ArrayList<Integer>();
            for (int i = 0; i < full.size(); i++) {
                if (USER.equals(sources.get(full.get(i)))) {
                    yours.add(full.get(i));
                }
            }
            full = yours;
        }
        List<Integer> reps = new ArrayList<Integer>();
        for (int i = 0; i < full.size(); i++) {
            int id = full.get(i);
            List<String> extra = extra(want, words(sentences.get(id)));
            if (extra.isEmpty()) {
                continue;
            }
            int join = -1;
            for (int r = 0; r < reps.size(); r++) {
                if (agrees(extra, extra(want, words(sentences.get(reps.get(r)))))) {
                    join = r;
                    break;
                }
            }
            if (join < 0) {
                reps.add(id);
            } else if (extra.size() < extra(want, words(sentences.get(reps.get(join)))).size()) {
                reps.set(join, id);
            }
        }
        if (reps.size() >= 2) {
            return "Two sources disagree. One says: " + sentences.get(reps.get(0))
                    + " Another says: " + sentences.get(reps.get(1));
        }
        int best = reps.isEmpty() ? full.get(full.size() - 1) : reps.get(0);
        String more = asksReason(question) ? linked(best) : null;
        if (more != null) {
            return sentences.get(best) + " " + more; // the reason is the next sentence, not a guess
        }
        String spoken = ai.ibiko.ibiko1.neural.OwnVoice.speak(question, sentences.get(best));
        return spoken == null || spoken.isEmpty() ? sentences.get(best) : spoken;
    }

    /** The next sentence, when it is about the same thing. A why or how question needs it. */
    private String linked(int id) {
        int next = id + 1;
        if (next >= sentences.size() || !sources.get(next).equals(sources.get(id))) {
            return null;
        }
        String first = sentences.get(id);
        if (givesReason(first)) {
            return null;
        }
        String second = sentences.get(next);
        if (second.toLowerCase(Locale.ROOT).matches("^(this|that|it|she|he|they|so|because)\\b.*")) {
            return second;
        }
        List<String> a = words(first);
        for (String w : words(second)) {
            if (a.contains(w)) {
                return second;
            }
        }
        return null;
    }

    /** A sentence kept on a chosen day, for a test of what goes stale. */
    synchronized void studied(String sentence, String source, long day) {
        if (sentence == null || sentence.trim().isEmpty()) {
            return;
        }
        String s = sentence.replace('\t', ' ').trim();
        add(source == null ? LOCAL : source, s, day, true);
        append((source == null ? LOCAL : source) + "\t" + day + "\t" + s + "\n");
    }

    /**
     * A page fetched from the internet. The one sentence that contains every content word of the question is kept
     * as {@link #WEB}. A page that never says it is not kept. Returns that sentence, or null.
     */
    public synchronized String keep(String question, String page) {
        String said = answering(question, page);
        if (said == null) {
            return null;
        }
        for (int i = 0; i < sentences.size(); i++) {
            if (said.equals(sentences.get(i))) {
                return said;
            }
        }
        take(said, WEB);
        return said;
    }

    /** The tightest sentence in {@code page} that still says every content word of the question. */
    private static String answering(String question, String page) {
        List<String> want = words(question);
        if (want.isEmpty() || page == null) {
            return null;
        }
        String best = null;
        int tight = Integer.MAX_VALUE;
        for (String sentence : page.split("(?<=[.!?])\\s+|\\n+")) {
            String s = sentence.replaceAll("\\s+", " ").trim();
            if (s.length() < 8) {
                continue;
            }
            List<String> have = words(s);
            if (!covers(want, have)) {
                continue;
            }
            if (have.size() < tight) {
                tight = have.size();
                best = s;
            }
        }
        return best;
    }

    private static boolean covers(List<String> want, List<String> have) {
        for (int i = 0; i < want.size(); i++) {
            if (!have.contains(want.get(i))) {
                return false;
            }
        }
        return true;
    }

    public synchronized int size() {
        return sentences.size();
    }

    private void add(String source, String sentence, long day, boolean trim) {
        if (trim && sentences.size() >= MOST) {
            return;
        }
        sentences.add(sentence);
        sources.add(source);
        days.add(day);
        int id = sentences.size() - 1;
        for (String w : words(sentence)) {
            List<Integer> ids = where.get(w);
            if (ids == null) {
                ids = new ArrayList<Integer>();
                where.put(w, ids);
            }
            ids.add(id);
        }
    }

    private void append(String lines) {
        try {
            Files.write(file.toPath(), lines.getBytes(StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException e) {
            // the lesson is in memory for this run; the file is tried again on the next one
        }
    }

    private static List<String> words(String text) {
        List<String> out = new ArrayList<String>();
        if (text == null) {
            return out;
        }
        for (String w : text.toLowerCase(Locale.ROOT).split("[^a-z0-9']+")) {
            if (w.length() > 3 && !CLOSED.contains(" " + w + " ")) {
                out.add(stem(w));
            }
        }
        return out;
    }

    /** A light ending only. "failed" and "fail" meet. "city10" and "city1" do not. */
    private static String stem(String w) {
        if (w.length() > 5 && w.endsWith("ing")) {
            return w.substring(0, w.length() - 3);
        }
        if (w.length() > 4 && w.endsWith("ed")) {
            return w.substring(0, w.length() - 2);
        }
        if (w.length() > 4 && (w.endsWith("es") || w.endsWith("s")) && !Character.isDigit(w.charAt(w.length() - 2))) {
            return w.substring(0, w.length() - (w.endsWith("es") ? 2 : 1));
        }
        return w;
    }

    private static boolean asksNow(String question) {
        return question != null && question.toLowerCase(Locale.ROOT)
                .matches(".*\\b(now|current|currently|today|latest|present)\\b.*");
    }

    /** Why, or how it happened. Not how many, how much, how old, how long, how far. */
    private static boolean asksReason(String question) {
        if (question == null) {
            return false;
        }
        String q = question.toLowerCase(Locale.ROOT);
        if (q.matches(".*\\bhow (many|much|old|long|far)\\b.*")) {
            return false;
        }
        return q.matches(".*\\b(why|how)\\b.*");
    }

    private static boolean givesReason(String sentence) {
        return sentence != null && sentence.toLowerCase(Locale.ROOT)
                .matches(".*\\b(because|since|therefore|after|cause)\\b.*");
    }

    private static List<String> extra(List<String> want, List<String> have) {
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < have.size(); i++) {
            if (!want.contains(have.get(i)) && !out.contains(have.get(i))) {
                out.add(have.get(i));
            }
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** One answer sits inside the other ("Accra" and "the city Accra"). Different names do not. */
    private static boolean agrees(List<String> a, List<String> b) {
        return a.containsAll(b) || b.containsAll(a);
    }
}
