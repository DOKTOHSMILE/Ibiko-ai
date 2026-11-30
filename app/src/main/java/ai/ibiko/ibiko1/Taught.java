package ai.ibiko.ibiko1;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What Ibiko v1 was taught from a training file (Settings › Ibiko v1 and learning › Teach from a training file): the
 * question-and-answer chats of a JSONL file ({"messages": [user, assistant]}), kept apart from the answers the pilot
 * confirmed (Knowledge), which always win. Found by meaning, as Knowledge does, through a word index, so tens of
 * thousands stay fast; a question with numbers only matches one with the very same numbers ("4,385 × 27" never gets the
 * answer to "1,234 × 56"). Lines that operate the app (a function code) and multi-turn chats are not taken: Ibiko v1
 * runs the app by its own rules. Kept in brain/taught.tsv. Pure Java.
 */
public final class Taught {
    /** At most this many answers are kept. */
    public static final int MOST = 200_000;
    /** The longest answer kept. */
    static final int LONGEST = 2000;

    public static final class Answer {
        public final String question, answer;
        final Knowledge.Kind kind;
        final List<String> meaning;
        final String numbers;

        Answer(String question, String answer) {
            this.question = question;
            this.answer = answer;
            this.kind = Knowledge.kind(question);
            this.meaning = Knowledge.meaning(plainNumbers(question));
            this.numbers = numbers(question);
        }
    }

    /** How many lines an import took, and why the others were left. */
    public static final class Report {
        public int taken, replaced, operatesApp, multiTurn, broken, tooLong;

        public String said() {
            return String.format(java.util.Locale.US, "Taught %,d answers%s.", taken + replaced,
                    (replaced > 0 ? String.format(java.util.Locale.US, " (%,d replaced older ones)", replaced) : "")
                            + (operatesApp + multiTurn + broken + tooLong > 0 ? String.format(java.util.Locale.US,
                            ". Left out: %,d that operate the app, %,d longer conversations, %,d unreadable, %,d too long",
                            operatesApp, multiTurn, broken, tooLong) : ""));
        }
    }

    private static final Map<String, Taught> OPEN = new HashMap<String, Taught>();

    /** The store in a brain folder, read once and shared (the chat sees an import from Settings at once). */
    public static synchronized Taught of(File brainDir) {
        File f = new File(brainDir, "taught.tsv");
        Taught t = OPEN.get(f.getAbsolutePath());
        if (t == null) {
            t = new Taught(f);
            OPEN.put(f.getAbsolutePath(), t);
        }
        return t;
    }

    private static final java.util.Set<String> LOADING = new java.util.HashSet<String>();

    /**
     * The store if it is already read, else null, and it starts being read in the background: a question asked while it
     * loads goes on through the other readers instead of waiting.
     */
    public static Taught ready(final File brainDir) {
        final String k = new File(brainDir, "taught.tsv").getAbsolutePath();
        synchronized (Taught.class) {
            Taught t = OPEN.get(k);
            if (t != null) {
                return t;
            }
            if (!new File(k).isFile() || !LOADING.add(k)) {
                return null; // nothing taught, or already being read
            }
        }
        Thread load = new Thread(() -> {
            of(brainDir);
            synchronized (Taught.class) {
                LOADING.remove(k);
            }
        }, "ibiko-taught");
        load.setDaemon(true);
        load.start();
        return null;
    }

    private final File file;
    /** question (lower case) → its answer, in the order taught. */
    private final LinkedHashMap<String, Answer> all = new LinkedHashMap<String, Answer>();
    /** meaning word → the answers whose question has it. */
    private final Map<String, List<Answer>> index = new HashMap<String, List<Answer>>();

    Taught(File file) {
        this.file = file;
        load();
    }

    public synchronized int size() {
        return all.size();
    }

    /** The taught answer to a question asked in these or close words, or null. */
    public synchronized Answer recall(String question) {
        if (all.isEmpty() || question == null) {
            return null;
        }
        Answer exact = all.get(key(question));
        if (exact != null) {
            return exact;
        }
        List<String> m = Knowledge.meaning(plainNumbers(question));
        if (m.isEmpty()) {
            return null;
        }
        Knowledge.Kind k = Knowledge.kind(question);
        String nums = numbers(question);
        Answer best = null;
        double top = 0;
        java.util.Set<Answer> seen = new java.util.HashSet<Answer>();
        for (String w : m) {
            List<Answer> near = index.get(w);
            if (near == null || near.size() > 5000) {
                continue; // a word in thousands of questions picks out nothing
            }
            for (Answer a : near) {
                if (!seen.add(a) || !a.numbers.equals(nums) || !Knowledge.compatible(k, a.kind)) {
                    continue;
                }
                double s = overlap(m, a.meaning);
                if (s > top && names(question).stream().allMatch(n -> a.question.toLowerCase(java.util.Locale.ROOT).contains(n))) {
                    top = s;
                    best = a;
                }
            }
        }
        return top >= CLOSE ? best : null;
    }

    /** How much of both questions' meaning is shared: the shared words over all the words of either (Jaccard). */
    static final double CLOSE = 0.6;

    static double overlap(List<String> a, List<String> b) {
        java.util.Set<String> x = new java.util.HashSet<String>(a), y = new java.util.HashSet<String>(b), both = new java.util.HashSet<String>(a);
        both.retainAll(y);
        x.addAll(y);
        return x.isEmpty() ? 0 : (double) both.size() / x.size();
    }

    private static final Pattern NAME = Pattern.compile("(?<=\\S\\s)\\p{Lu}[\\p{L}'-]+");

    /** The names in a question (capitalised words not at its start), lower case: each must be in the taught question. */
    static List<String> names(String q) {
        List<String> out = new ArrayList<String>();
        Matcher m = NAME.matcher(q);
        while (m.find()) {
            out.add(m.group().toLowerCase(java.util.Locale.ROOT));
        }
        return out;
    }

    /** Reads a JSONL training file and keeps its question-and-answer chats. */
    public synchronized Report teach(InputStream in) throws IOException {
        Report r = new Report();
        try (BufferedReader b = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = b.readLine()) != null && all.size() < MOST) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] qa = chat(line, r);
                if (qa == null) {
                    continue;
                }
                Answer old = all.remove(key(qa[0]));
                if (old != null) {
                    unindex(old);
                    r.replaced++;
                } else {
                    r.taken++;
                }
                add(new Answer(qa[0], qa[1]));
            }
        }
        save();
        return r;
    }

    /** Forgets everything taught (what the pilot confirmed stays). */
    public synchronized void clear() {
        all.clear();
        index.clear();
        if (file.isFile()) {
            file.delete();
        }
    }

    // ---- reading a line

    private static final Pattern CODE_LINE = Pattern.compile("(?m)^\\s*(\u00A7[A-Z]{2}|\\[\\[[A-Z]{2}]]|\u27E6[A-Z]{2}\u27E7)");

    /** {question, answer} of one JSONL line, or null (and why, in the report). */
    static String[] chat(String line, Report r) {
        try {
            org.json.JSONArray m = new org.json.JSONObject(line).getJSONArray("messages");
            List<org.json.JSONObject> turns = new ArrayList<org.json.JSONObject>();
            for (int i = 0; i < m.length(); i++) {
                org.json.JSONObject t = m.getJSONObject(i);
                if (!"system".equals(t.optString("role"))) {
                    turns.add(t);
                }
            }
            if (turns.size() != 2) {
                r.multiTurn++;
                return null;
            }
            if (!"user".equals(turns.get(0).optString("role")) || !"assistant".equals(turns.get(1).optString("role"))) {
                r.broken++;
                return null;
            }
            String q = turns.get(0).optString("content", "").trim(), a = turns.get(1).optString("content", "").trim();
            if (q.isEmpty() || a.isEmpty()) {
                r.broken++;
                return null;
            }
            if (CODE_LINE.matcher(a).find()) {
                r.operatesApp++;
                return null;
            }
            if (a.length() > LONGEST || q.length() > LONGEST) {
                r.tooLong++;
                return null;
            }
            return new String[]{q, a};
        } catch (org.json.JSONException e) {
            r.broken++;
            return null;
        }
    }

    // ---- the index and the file

    private void add(Answer a) {
        all.put(key(a.question), a);
        for (String w : new java.util.HashSet<String>(a.meaning)) {
            index.computeIfAbsent(w, x -> new ArrayList<Answer>()).add(a);
        }
    }

    private void unindex(Answer a) {
        for (String w : new java.util.HashSet<String>(a.meaning)) {
            List<Answer> l = index.get(w);
            if (l != null) {
                l.remove(a);
            }
        }
    }

    /** "4,385" as "4385", so the same number written two ways is the same. */
    static String plainNumbers(String q) {
        return q.replaceAll("(?<=\\d),(?=\\d{3})", "");
    }

    static String key(String q) {
        return plainNumbers(q).trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s?!.]+$", "").replaceAll("\\s+", " ");
    }

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?");

    /** The numbers in a question, in order ("4,385 × 27" → "4385 27"). */
    static String numbers(String q) {
        StringBuilder b = new StringBuilder();
        Matcher m = NUMBER.matcher(q == null ? "" : q);
        while (m.find()) {
            b.append(m.group().replace(",", "")).append(' ');
        }
        return b.toString().trim();
    }

    private void load() {
        if (!file.isFile()) {
            return;
        }
        try (BufferedReader b = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = b.readLine()) != null) {
                int tab = line.indexOf('\t');
                if (tab > 0) {
                    add(new Answer(unescape(line.substring(0, tab)), unescape(line.substring(tab + 1))));
                }
            }
        } catch (IOException e) {
            // what was read so far is kept
        }
    }

    private void save() throws IOException {
        if (file.getParentFile() != null) {
            file.getParentFile().mkdirs();
        }
        File tmp = new File(file.getPath() + ".tmp");
        try (java.io.Writer w = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(tmp), StandardCharsets.UTF_8))) {
            for (Answer a : all.values()) {
                w.write(escape(a.question));
                w.write('\t');
                w.write(escape(a.answer));
                w.write('\n');
            }
        }
        if (!tmp.renameTo(file)) {
            file.delete();
            if (!tmp.renameTo(file)) {
                throw new IOException("couldn't save what was taught");
            }
        }
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    private static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }
}
