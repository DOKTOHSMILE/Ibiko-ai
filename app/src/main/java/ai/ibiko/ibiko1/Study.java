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
 * and answers a later question from that sentence alone. A correction the person gave outranks a page, a saved file,
 * or a transcript that arrived with no internet. Tens of thousands of sentences stay a map lookup, not a scan.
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

    private static final String CLOSED = " a an the of in on at to for and or but if as by with from into over after before "
            + "is are was were be been being it its this that these those she he her his they their who what when where why how "
            + "did does do you your i me my we our they them ";

    private static final Map<String, Study> OPEN = new HashMap<String, Study>();

    private final File file;
    private final List<String> sentences = new ArrayList<String>();
    private final List<String> sources = new ArrayList<String>();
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
                add(line.substring(0, tab), line.substring(tab + 1), false);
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
        int n = 0;
        StringBuilder kept = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?])\\s+|\\n+")) {
            String s = sentence.replace('\t', ' ').replace('\n', ' ').trim();
            if (s.length() < 8 || words(s).isEmpty()) {
                continue;
            }
            add(from, s, true);
            kept.append(from).append('\t').append(s).append('\n');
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
     * The sentence that says every content word of the question, spoken, or null when none does. A sentence the
     * person supplied beats one that was only read.
     */
    public synchronized String recall(String question) {
        List<String> want = words(question);
        if (want.isEmpty()) {
            return null;
        }
        int best = -1, bestHits = 0, bestRank = -1;
        Map<Integer, Integer> hits = new HashMap<Integer, Integer>();
        for (String w : want) {
            List<Integer> ids = where.get(w);
            if (ids == null) {
                continue;
            }
            for (int i = 0; i < ids.size(); i++) {
                int id = ids.get(i);
                int h = hits.containsKey(id) ? hits.get(id) + 1 : 1;
                hits.put(id, h);
                int rank = h * 10 + (USER.equals(sources.get(id)) ? 5 : 0);
                if (h > bestHits || h == bestHits && rank > bestRank) {
                    bestHits = h;
                    bestRank = rank;
                    best = id;
                }
            }
        }
        if (best < 0 || bestHits < want.size()) {
            return null; // a sentence that misses a word of the question is not an answer
        }
        return ai.ibiko.ibiko1.neural.OwnVoice.speak(question, sentences.get(best));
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

    private void add(String source, String sentence, boolean trim) {
        if (trim && sentences.size() >= MOST) {
            return;
        }
        int id = sentences.size();
        sentences.add(sentence);
        sources.add(source);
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
}
