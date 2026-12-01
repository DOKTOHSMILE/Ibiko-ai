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
 * runs the app by its own rules. When the words differ, the meaning decides: each question has a vector from the trained
 * sentence encoder (neural/SentenceEncoder, all-MiniLM-L6-v2), made once in the background, and a question means the same as a taught one when
 * their vectors are close enough and the numbers, names and kind of question match. Kept in brain/taught.ibk (IBK1T,
 * TextCode) and brain/taught.vec. Pure Java.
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
        /** The question's meaning vector (the sentence encoder's, 8 bits a dimension), or null until it is made. */
        byte[] vector;
        float scale;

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
        File f = new File(brainDir, "taught.ibk");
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
        final String k = new File(brainDir, "taught.ibk").getAbsolutePath();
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
            of(brainDir).makeVectors();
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
        if (top >= CLOSE) {
            return best;
        }
        return byMeaning(question, k, nums);
    }

    /** How close in meaning (cosine of the encoder's vectors) a question must be to a taught one, found by meaning alone. */
    static final double MEANING = 0.75; // measured: every unrelated question below 0.71, half the reworded ones above

    /**
     * Whether answers are found by meaning at all. Only with the trained sentence encoder (all-MiniLM-L6-v2): measured on
     * the real training file, Ibiko's averaged word vectors put "I'm feeling really down" closest to "I'm so happy today"
     * (0.889) and unrelated questions as close as reworded ones, so they are never used for this.
     */
    public static volatile boolean byMeaningOn = true;

    /** The trained sentence encoder (neural/SentenceEncoder), or null: without it nothing is found by meaning. */
    private static ai.ibiko.ibiko1.neural.SentenceEncoder encoder() {
        return byMeaningOn ? ai.ibiko.ibiko1.neural.SentenceEncoder.get() : null;
    }

    /**
     * The taught answer whose question means the same as this one though the words differ ("How can I stop scammers
     * stealing my password?" → the phishing answer): the closest meaning vector, with the same numbers, names and kind of
     * question; null when nothing is close enough or the vectors aren't made yet.
     */
    private Answer byMeaning(String question, Knowledge.Kind k, String nums) {
        ai.ibiko.ibiko1.neural.SentenceEncoder n = encoder();
        if (n == null || !vectorsReady) {
            return null;
        }
        float[] q = n.encode(question);
        if (q == null) {
            return null;
        }
        List<String> names = names(question);
        Answer best = null;
        double top = 0;
        for (Answer a : all.values()) {
            if (a.vector == null || !a.numbers.equals(nums) || !Knowledge.compatible(k, a.kind)) {
                continue;
            }
            double dot = 0;
            byte[] v = a.vector;
            for (int i = 0; i < v.length && i < q.length; i++) {
                dot += q[i] * v[i];
            }
            dot *= a.scale;
            if (dot > top) {
                String lq = a.question.toLowerCase(java.util.Locale.ROOT);
                if (names.stream().allMatch(lq::contains)) {
                    top = dot;
                    best = a;
                }
            }
        }
        return top >= MEANING ? best : null;
    }

    /** The closest taught question by meaning and how close it is, for tuning ({@link #MEANING}); null when none. */
    synchronized Object[] closestByMeaning(String question) {
        ai.ibiko.ibiko1.neural.SentenceEncoder n = ai.ibiko.ibiko1.neural.SentenceEncoder.get();
        float[] q = n == null ? null : n.encode(question);
        if (q == null) {
            return null;
        }
        Answer best = null;
        double top = -2;
        for (Answer a : all.values()) {
            if (a.vector == null) {
                continue;
            }
            double dot = 0;
            for (int i = 0; i < a.vector.length && i < q.length; i++) {
                dot += q[i] * a.vector[i];
            }
            dot *= a.scale;
            if (dot > top) {
                top = dot;
                best = a;
            }
        }
        return best == null ? null : new Object[]{best, top};
    }

    // ---- meaning vectors: made once in the background, kept beside the answers

    private volatile boolean vectorsReady;

    /** Makes the meaning vectors the answers don't have yet, then keeps them. Run off the main thread. */
    public void makeVectors() {
        makeVectors(false, null);
    }

    /** The same, telling {@code done} how many of how many are made (for a progress bar). */
    public void makeVectors(java.util.function.BiConsumer<Integer, Integer> done) {
        makeVectors(false, done);
    }

    void makeVectors(boolean always) {
        makeVectors(always, null);
    }

    /** {@code always}: made even while finding by meaning is off (to measure it). */
    void makeVectors(boolean always, java.util.function.BiConsumer<Integer, Integer> done) {
        ai.ibiko.ibiko1.neural.SentenceEncoder n = always ? ai.ibiko.ibiko1.neural.SentenceEncoder.get() : encoder();
        if (n == null) {
            return; // no encoder: nothing would use them, so no time or battery spent
        }
        List<Answer> todo;
        synchronized (this) {
            todo = new ArrayList<Answer>();
            for (Answer a : all.values()) {
                if (a.vector == null) {
                    todo.add(a);
                }
            }
        }
        int made = 0;
        for (Answer a : todo) {
            if (done != null && (made++ % 50 == 0)) {
                done.accept(made - 1, todo.size());
            }
            float[] v = n.encode(a.question);
            if (v == null) {
                continue;
            }
            float most = 1e-9f;
            for (float x : v) {
                most = Math.max(most, Math.abs(x));
            }
            byte[] b = new byte[v.length];
            for (int i = 0; i < v.length; i++) {
                b[i] = (byte) Math.round(v[i] / most * 127);
            }
            synchronized (this) {
                a.vector = b;
                a.scale = most / 127;
            }
        }
        synchronized (this) {
            vectorsReady = true;
            if (!todo.isEmpty()) {
                try {
                    saveVectors();
                } catch (IOException ignored) {
                    // made again next time
                }
            }
        }
    }

    private File vectorFile() {
        return new File(file.getPath().replaceAll("\\.ibk$", "") + ".vec");
    }

    /** "IBKV", 1, count, dims, then each answer in order: its scale and its bytes. */
    private void saveVectors() throws IOException {
        File tmp = new File(vectorFile().getPath() + ".tmp");
        try (java.io.DataOutputStream d = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(tmp)))) {
            d.writeBytes("IBKV");
            d.writeByte(2); // 2: all-MiniLM-L6-v2 vectors (1 was the averaged word vectors, never used)
            int dims = 0;
            for (Answer a : all.values()) {
                if (a.vector != null) {
                    dims = a.vector.length;
                    break;
                }
            }
            d.writeInt(all.size());
            d.writeInt(dims);
            for (Answer a : all.values()) {
                d.writeFloat(a.vector == null ? 0f : a.scale);
                d.write(a.vector == null ? new byte[dims] : a.vector);
            }
        }
        if (!tmp.renameTo(vectorFile())) {
            vectorFile().delete();
            tmp.renameTo(vectorFile());
        }
    }

    /** The kept vectors, when they belong to these answers (same count); otherwise they're made again. */
    private void loadVectors() {
        File f = vectorFile();
        if (!f.isFile()) {
            return;
        }
        try (java.io.DataInputStream d = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.io.FileInputStream(f)))) {
            byte[] magic = new byte[4];
            d.readFully(magic);
            if (!"IBKV".equals(new String(magic, StandardCharsets.US_ASCII)) || d.readByte() != 2) {
                return;
            }
            int count = d.readInt(), dims = d.readInt();
            if (count != all.size() || dims <= 0 || dims > 4096) {
                return;
            }
            for (Answer a : all.values()) {
                float sc = d.readFloat();
                byte[] b = new byte[dims];
                d.readFully(b);
                if (sc != 0f) {
                    a.vector = b;
                    a.scale = sc;
                }
            }
        } catch (IOException e) {
            for (Answer a : all.values()) {
                a.vector = null;
            }
        }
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
        vectorsReady = false;
        return r;
    }

    /** Forgets everything taught (what the pilot confirmed stays). */
    public synchronized void clear() {
        all.clear();
        index.clear();
        if (file.isFile()) {
            file.delete();
        }
        vectorFile().delete();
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
        File plain = new File(file.getPath().replaceAll("\\.ibk$", "") + ".tsv"); // an older plain file is read once
        java.io.InputStream in = null;
        try {
            if (file.isFile()) {
                ByteArrayOutputStreamBuffer buf = new ByteArrayOutputStreamBuffer();
                try (java.io.InputStream raw = new java.io.FileInputStream(file)) {
                    TextCode.decode(raw, buf);
                }
                in = new java.io.ByteArrayInputStream(buf.bytes());
            } else if (plain.isFile()) {
                in = new java.io.FileInputStream(plain);
            } else {
                return;
            }
            try (BufferedReader b = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = b.readLine()) != null) {
                    int tab = line.indexOf('\t');
                    if (tab > 0) {
                        add(new Answer(unescape(line.substring(0, tab)), unescape(line.substring(tab + 1))));
                    }
                }
            }
            loadVectors();
        } catch (IOException e) {
            // what was read so far is kept
        }
    }

    /** A byte buffer whose bytes can be taken without a copy. */
    private static final class ByteArrayOutputStreamBuffer extends java.io.ByteArrayOutputStream {
        byte[] bytes() {
            return buf.length == count ? buf : java.util.Arrays.copyOf(buf, count);
        }
    }

    /** Kept as IBK1T (TextCode): about half the size of the plain table, and decoded back exactly. */
    private void save() throws IOException {
        if (file.getParentFile() != null) {
            file.getParentFile().mkdirs();
        }
        StringBuilder b = new StringBuilder();
        for (Answer a : all.values()) {
            b.append(escape(a.question)).append('\t').append(escape(a.answer)).append('\n');
        }
        byte[] coded = TextCode.encode(b.toString());
        File tmp = new File(file.getPath() + ".tmp");
        try (java.io.OutputStream o = new java.io.FileOutputStream(tmp)) {
            o.write(coded);
        }
        if (!tmp.renameTo(file)) {
            file.delete();
            if (!tmp.renameTo(file)) {
                throw new IOException("couldn't save what was taught");
            }
        }
        new File(file.getPath().replaceAll("\\.ibk$", "") + ".tsv").delete(); // the older plain file, now coded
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
