package ai.ibiko.ibiko1;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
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
 * their vectors are close enough and the numbers, names and kind of question match. Kept on disk, not in memory, so
 * a file of hundreds of thousands of chats fits: brain/taught.ibk holds each question and answer (IBK2 records), read
 * when an answer is given; brain/taught.vec the meaning vectors, mapped from the file. Only a small index of the questions
 * stays in memory. Pure Java.
 */
public final class Taught {
    /** At most this many answers are kept. */
    public static final int MOST = 1_000_000;
    /** The longest answer kept. */
    static final int LONGEST = 2000;

    /** One taught answer: in memory only what finding it needs; its words are read from the file when used. */
    public static final class Answer {
        /** The question's key (plain lower case), as a 64-bit hash: the words themselves stay on disk. */
        final long hash;
        final Knowledge.Kind kind;
        final String[] meaning;
        final String numbers;
        /** Where its record starts in taught.ibk. */
        long at;
        /** Its row in taught.vec, or -1. */
        int row = -1;
        private Taught store;

        Answer(Taught store, String question, long at) {
            this.store = store;
            this.hash = hash(key(question));
            this.kind = Knowledge.kind(question);
            List<String> m = Knowledge.meaning(plainNumbers(question));
            this.meaning = new String[m.size()];
            for (int i = 0; i < meaning.length; i++) {
                meaning[i] = store.pooled(m.get(i));
            }
            this.numbers = store.pooled(numbers(question));
            this.at = at;
        }

        /** The question as it was taught (read from the file). */
        public String question() {
            String[] qa = store.read(this);
            return qa == null ? "" : qa[0];
        }

        /** The answer (read from the file). */
        public String answer() {
            String[] qa = store.read(this);
            return qa == null ? "" : qa[1];
        }
    }

    /** How many lines an import took, and why the others were left. */
    public static final class Report {
        public int taken, replaced, operatesApp, multiTurn, broken, tooLong;
        /** How many batches it was saved in; lines skipped because an earlier import already took them. */
        public int stages, resumedAfter;
        /** Memory ran low: it stopped after saving what it had; picking the same file again continues. */
        public boolean paused;

        public String said() {
            if (paused) {
                return String.format(java.util.Locale.US, "Taught %,d answers in %,d stages, then paused because the phone's memory was low."
                        + " What was taught is saved: pick the same file again to continue from line %,d.", taken + replaced, stages, resumedAfter);
            }
            return (resumedAfter > 0 ? String.format(java.util.Locale.US, "Continued from line %,d. ", resumedAfter) : "")
                    + (stages > 1 ? String.format(java.util.Locale.US, "In %,d stages. ", stages) : "") + String.format(java.util.Locale.US, "Taught %,d answers%s.", taken + replaced,
                    (replaced > 0 ? String.format(java.util.Locale.US, " (%,d replaced older ones)", replaced) : "")
                            + (operatesApp + multiTurn + broken + tooLong > 0 ? String.format(java.util.Locale.US,
                            ". Left out: %,d that operate the app, %,d longer conversations, %,d unreadable, %,d too long",
                            operatesApp, multiTurn, broken, tooLong) : ""));
        }
    }

    private static final Map<String, Taught> OPEN = new HashMap<String, Taught>();

    /** The store in a brain folder, read once and shared (the chat sees an import from Settings at once). */
    public static Taught of(File brainDir) {
        File f = new File(brainDir, "taught.ibk");
        String k = f.getAbsolutePath();
        Object reading;
        synchronized (Taught.class) {
            Taught t = OPEN.get(k);
            if (t != null) {
                return t;
            }
            reading = READING.computeIfAbsent(k, x -> new Object());
        }
        // read under this store's own lock, never the class's: reading 471k answers takes minutes on a phone, and every
        // question asks ready() (the class's lock) whether the store is there; it must answer at once (0.99.764 hung)
        synchronized (reading) {
            synchronized (Taught.class) {
                Taught t = OPEN.get(k);
                if (t != null) {
                    return t;
                }
            }
            Taught t = new Taught(f);
            synchronized (Taught.class) {
                OPEN.put(k, t);
                READING.remove(k);
            }
            return t;
        }
    }

    /** One lock per store being read, so two callers read it once. */
    private static final Map<String, Object> READING = new HashMap<String, Object>();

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

    /** FNV-1a, 64 bits, of a key; never 0 (0 marks an empty slot). */
    static long hash(String key) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < key.length(); i++) {
            h ^= key.charAt(i);
            h *= 0x100000001b3L;
        }
        return h == 0 ? 1 : h;
    }

    /**
     * The answers in the order taught, found by their key's hash: one list and two plain arrays instead of a map entry
     * and a key string each (471k answers were millions of small objects, and every memory collection walked them).
     */
    static final class Answers {
        private final ArrayList<Answer> list = new ArrayList<Answer>();
        private long[] keys = new long[1024];
        private int[] slots = new int[1024];
        private int live, used;

        int size() {
            return live;
        }

        boolean isEmpty() {
            return live == 0;
        }

        private int find(long h) {
            int mask = keys.length - 1, i = (int) (h ^ (h >>> 32)) & mask;
            while (keys[i] != 0 && keys[i] != h) {
                i = (i + 1) & mask;
            }
            return i;
        }

        Answer get(long h) {
            int i = find(h);
            if (keys[i] == 0 || slots[i] < 0) {
                return null;
            }
            return list.get(slots[i]);
        }

        Answer remove(long h) {
            int i = find(h);
            if (keys[i] == 0 || slots[i] < 0) {
                return null;
            }
            Answer a = list.get(slots[i]);
            list.set(slots[i], null);
            slots[i] = -1; // a tombstone: the key may come back
            live--;
            if (list.size() > 1024 && live < list.size() / 2) {
                rebuild(keys.length);
            }
            return a;
        }

        void put(Answer a) {
            remove(a.hash);
            if ((used + 1) * 2 > keys.length) {
                rebuild(Math.max(1024, Integer.highestOneBit(Math.max(1, live) * 4) * 2));
            }
            int i = find(a.hash);
            if (keys[i] == 0) {
                used++;
            }
            keys[i] = a.hash;
            slots[i] = list.size();
            list.add(a);
            live++;
        }

        /** The table again, without the forgotten answers. */
        private void rebuild(int size) {
            ArrayList<Answer> kept = new ArrayList<Answer>(live);
            for (Answer a : list) {
                if (a != null) {
                    kept.add(a);
                }
            }
            list.clear();
            list.addAll(kept);
            list.trimToSize();
            keys = new long[size];
            slots = new int[size];
            used = 0;
            for (int n = 0; n < list.size(); n++) {
                int i = find(list.get(n).hash);
                keys[i] = list.get(n).hash;
                slots[i] = n;
                used++;
            }
        }

        void clear() {
            list.clear();
            keys = new long[1024];
            slots = new int[1024];
            live = used = 0;
        }

        /** The answers kept, in the order taught. */
        Iterable<Answer> values() {
            return () -> new java.util.Iterator<Answer>() {
                int i = skip(0);

                private int skip(int from) {
                    while (from < list.size() && list.get(from) == null) {
                        from++;
                    }
                    return from;
                }

                @Override
                public boolean hasNext() {
                    return i < list.size();
                }

                @Override
                public Answer next() {
                    Answer a = list.get(i);
                    i = skip(i + 1);
                    return a;
                }
            };
        }
    }

    private final File file;
    /** question key → its answer, in the order taught (compact: no key strings, no map entries). */
    private final Answers all = new Answers();
    /** meaning word → the answers whose question has it. */
    private final Map<String, List<Answer>> index = new HashMap<String, List<Answer>>();
    /** One copy of each word and number string, however many questions use it. */
    private final Map<String, String> pool = new HashMap<String, String>();
    private java.io.RandomAccessFile data;

    Taught(File file) {
        this.file = file;
        load();
    }

    String pooled(String s) {
        String p = pool.putIfAbsent(s, s);
        return p == null ? s : p;
    }

    public synchronized int size() {
        return all.size();
    }

    /** The taught answer to a question asked in these or close words, or null. */
    public Answer recall(String question) {
        return recall(question, true);
    }

    /** The same; {@code byMeaningToo} false keeps to the words (Swift: instant). */
    public synchronized Answer recall(String question, boolean byMeaningToo) {
        if (all.isEmpty() || question == null) {
            return null;
        }
        Answer exact = all.get(hash(key(question)));
        if (exact != null) {
            return exact;
        }
        List<String> m = Knowledge.meaning(plainNumbers(question));
        if (m.isEmpty()) {
            return null;
        }
        Knowledge.Kind k = Knowledge.kind(question);
        String nums = numbers(question);
        List<String> names = names(question);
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
                double s = overlap(m, java.util.Arrays.asList(a.meaning));
                if (s > top && hasNames(a, names)) {
                    top = s;
                    best = a;
                }
            }
        }
        if (top >= CLOSE) {
            return best;
        }
        return byMeaningToo ? byMeaning(question, k, nums, names) : null;
    }

    /** The taught question in lower case, read from the file (only for the few closest answers). */
    private static String lower(Answer a) {
        return a.question().toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean hasNames(Answer a, List<String> names) {
        if (names.isEmpty()) {
            return true;
        }
        for (String n : names) {
            if (!lower(a).contains(n)) {
                return false;
            }
        }
        return true;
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
     * question; null when nothing is close enough or no vectors are made yet.
     */
    private Answer byMeaning(String question, Knowledge.Kind k, String nums, List<String> names) {
        ai.ibiko.ibiko1.neural.SentenceEncoder n = encoder();
        if (n == null || vectors == null) {
            return null;
        }
        float[] q = n.encode(question);
        if (q == null) {
            return null;
        }
        Answer best = null;
        double top = 0;
        for (Answer a : all.values()) {
            if (!a.numbers.equals(nums) || !Knowledge.compatible(k, a.kind)) {
                continue;
            }
            double dot = dot(q, a.row);
            if (dot > top && hasNames(a, names)) {
                top = dot;
                best = a;
            }
        }
        return top >= MEANING ? best : null;
    }

    /** The closest taught question by meaning and how close it is, for tuning ({@link #MEANING}); null when none. */
    synchronized Object[] closestByMeaning(String question) {
        ai.ibiko.ibiko1.neural.SentenceEncoder n = ai.ibiko.ibiko1.neural.SentenceEncoder.get();
        float[] q = n == null || vectors == null ? null : n.encode(question);
        if (q == null) {
            return null;
        }
        Answer best = null;
        double top = -2;
        for (Answer a : all.values()) {
            double dot = dot(q, a.row);
            if (dot != NO_VECTOR && dot > top) {
                top = dot;
                best = a;
            }
        }
        return best == null ? null : new Object[]{best, top};
    }

    // ---- meaning vectors: in taught.vec, mapped from the file (not the app's memory); made once in the background

    private static final double NO_VECTOR = -9;
    /** "IBKV", 2, count, dims. */
    private static final int VEC_HEADER = 13;
    private java.nio.MappedByteBuffer vectors;
    private int dims;
    /** Changes whenever the answers are taught again or forgotten: vectors being made for the old ones stop. */
    private int generation;

    /** The cosine of a question's vector with a row's, or NO_VECTOR when the row has none yet. */
    private double dot(float[] q, int row) {
        if (vectors == null || row < 0) {
            return NO_VECTOR;
        }
        int base = VEC_HEADER + row * (4 + dims);
        if (base + 4 + dims > vectors.capacity()) {
            return NO_VECTOR;
        }
        float scale = vectors.getFloat(base);
        if (scale == 0f) {
            return NO_VECTOR;
        }
        double d = 0;
        for (int i = 0; i < dims && i < q.length; i++) {
            d += q[i] * vectors.get(base + 4 + i);
        }
        return d * scale;
    }

    /** Makes the meaning vectors the answers don't have yet. Run off the main thread. */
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

    /** How many answers have a meaning vector, and how many there are. */
    public synchronized int[] vectorsMade() {
        int made = 0;
        if (vectors != null) {
            for (Answer a : all.values()) {
                if (a.row >= 0 && vectors.getFloat(VEC_HEADER + a.row * (4 + dims)) != 0f) {
                    made++;
                }
            }
        }
        return new int[]{made, all.size()};
    }

    /** {@code always}: made even while finding by meaning is off (to measure it). */
    void makeVectors(boolean always, java.util.function.BiConsumer<Integer, Integer> done) {
        ai.ibiko.ibiko1.neural.SentenceEncoder n = always ? ai.ibiko.ibiko1.neural.SentenceEncoder.get() : encoder();
        if (n == null) {
            return; // no encoder: nothing would use them, so no time or battery spent
        }
        List<Answer> todo = new ArrayList<Answer>();
        int gen;
        synchronized (this) {
            if (all.isEmpty()) {
                return;
            }
            gen = generation;
            if (vectors == null) {
                float[] probe = n.encode("hello");
                if (probe == null) {
                    return;
                }
                try {
                    newVectorFile(probe.length, null);
                } catch (IOException e) {
                    return;
                }
            }
            for (Answer a : all.values()) {
                if (a.row < 0 || vectors.getFloat(VEC_HEADER + a.row * (4 + dims)) == 0f) {
                    todo.add(a);
                }
            }
        }
        int made = 0;
        for (Answer a : todo) {
            if (done != null && made % 50 == 0) {
                done.accept(made, todo.size());
            }
            made++;
            String q = a.question();
            float[] v = n.encode(q);
            if (v == null) {
                continue;
            }
            float most = 1e-9f;
            for (float x : v) {
                most = Math.max(most, Math.abs(x));
            }
            synchronized (this) {
                if (gen != generation || vectors == null || a.row < 0 || v.length != dims) {
                    return; // taught again or forgotten meanwhile: made afresh for the new answers
                }
                int base = VEC_HEADER + a.row * (4 + dims);
                for (int i = 0; i < dims; i++) {
                    vectors.put(base + 4 + i, (byte) Math.round(v[i] / most * 127));
                }
                vectors.putFloat(base, most / 127);
            }
            if (made % 2000 == 0) {
                synchronized (this) {
                    if (vectors != null) {
                        vectors.force();
                    }
                }
            }
        }
        synchronized (this) {
            if (vectors != null && gen == generation) {
                vectors.force();
            }
        }
        if (done != null) {
            done.accept(todo.size(), todo.size());
        }
    }

    private File vectorFile() {
        return new File(file.getPath().replaceAll("\\.ibk$", "") + ".vec");
    }

    /**
     * Writes a new taught.vec with a row for every answer, in order, copying the vector each already had (from
     * {@code old}, by its old row), and maps it. The rows are renumbered.
     */
    private void newVectorFile(int dims, java.nio.MappedByteBuffer old) throws IOException {
        int oldDims = this.dims;
        File tmp = new File(vectorFile().getPath() + ".tmp");
        try (java.io.DataOutputStream d = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(tmp), 1 << 16))) {
            d.writeBytes("IBKV");
            d.writeByte(2); // 2: all-MiniLM-L6-v2 vectors
            d.writeInt(all.size());
            d.writeInt(dims);
            byte[] row = new byte[dims];
            int r = 0;
            for (Answer a : all.values()) {
                int base = a.row < 0 || old == null || oldDims != dims ? -1 : VEC_HEADER + a.row * (4 + dims);
                if (base >= 0 && base + 4 + dims <= old.capacity()) {
                    d.writeFloat(old.getFloat(base));
                    for (int i = 0; i < dims; i++) {
                        row[i] = old.get(base + 4 + i);
                    }
                    d.write(row);
                } else {
                    d.writeFloat(0f);
                    java.util.Arrays.fill(row, (byte) 0);
                    d.write(row);
                }
                a.row = r++;
            }
        }
        vectors = null;
        if (!tmp.renameTo(vectorFile())) {
            vectorFile().delete();
            if (!tmp.renameTo(vectorFile())) {
                throw new IOException("couldn't keep the meaning vectors");
            }
        }
        this.dims = dims;
        mapVectors();
    }

    /** Maps taught.vec when it belongs to these answers (same count); otherwise there are no vectors yet. */
    private void mapVectors() {
        vectors = null;
        File f = vectorFile();
        if (!f.isFile() || f.length() < VEC_HEADER) {
            return;
        }
        try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "rw")) {
            byte[] magic = new byte[4];
            r.readFully(magic);
            if (!"IBKV".equals(new String(magic, StandardCharsets.US_ASCII)) || r.readByte() != 2) {
                return;
            }
            int count = r.readInt(), d = r.readInt();
            if (count != all.size() || d <= 0 || d > 4096 || f.length() != VEC_HEADER + (long) count * (4 + d)) {
                return;
            }
            vectors = r.getChannel().map(java.nio.channels.FileChannel.MapMode.READ_WRITE, 0, f.length());
            dims = d;
            int row = 0;
            for (Answer a : all.values()) {
                a.row = row++;
            }
        } catch (IOException | RuntimeException e) {
            vectors = null;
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

    /** Chats saved to the file at a time: a stop loses at most one batch. */
    static final int BATCH = 5000;
    /** Below this much free memory between batches it pauses (after saving) instead of running out. */
    static long lowMemory = 48L << 20;

    /** Reads a JSONL training file and keeps its question-and-answer chats. */
    public Report teach(InputStream in) throws IOException {
        return teach(in, null);
    }

    private File resumeFile() {
        return new File(file.getPath().replaceAll("\\.ibk$", "") + ".resume");
    }

    /** Free memory left to the app, after a collection when it looks low. */
    private static long freeMemory() {
        Runtime rt = Runtime.getRuntime();
        long free = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory());
        if (free < lowMemory * 2) {
            System.gc();
            free = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory());
        }
        return free;
    }

    /**
     * The same, stage by stage: the chats are saved in batches of {@link #BATCH}; when memory runs low between batches it
     * pauses, and {@code source} (the file's name and size, say) lets the next import of the same file continue after the
     * lines already taken instead of starting over. Null: no resuming.
     */
    public synchronized Report teach(InputStream in, String source) throws IOException {
        Report r = new Report();
        int skip = 0;
        if (source != null && resumeFile().isFile()) {
            try {
                String[] saved = new String(java.nio.file.Files.readAllBytes(resumeFile().toPath()), StandardCharsets.UTF_8).split("\t");
                if (saved.length == 2 && saved[0].equals(source.replace('\t', ' '))) {
                    skip = Integer.parseInt(saved[1].trim());
                }
            } catch (IOException | NumberFormatException ignored) {
                // started from the top
            }
        }
        r.resumedAfter = skip;
        generation++;
        java.nio.MappedByteBuffer oldVectors = vectors;
        int dead = 0;
        closeData();
        if (file.isFile() && goodEnd > 0 && file.length() > goodEnd) {
            // a record cut off by a stop: dropped, so what is added next lines up
            try (java.io.RandomAccessFile cut = new java.io.RandomAccessFile(file, "rw")) {
                cut.setLength(goodEnd);
            }
        }
        boolean fresh = !file.isFile() || file.length() < MAGIC.length;
        long pos = fresh ? 0 : file.length();
        if (file.getParentFile() != null) {
            file.getParentFile().mkdirs();
        }
        try (java.io.DataOutputStream out = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(file, !fresh), 1 << 16));
             BufferedReader b = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            if (fresh) {
                out.write(MAGIC);
                pos = MAGIC.length;
            }
            String line;
            int lineNo = 0, inBatch = 0;
            while ((line = b.readLine()) != null && all.size() < MOST) {
                if (++lineNo <= skip || line.trim().isEmpty()) {
                    continue;
                }
                if (inBatch >= BATCH) {
                    // a stage done: saved, and where it got to noted, before the next
                    out.flush();
                    goodEnd = pos;
                    r.stages++;
                    inBatch = 0;
                    if (source != null) {
                        java.nio.file.Files.write(resumeFile().toPath(), (source.replace('\t', ' ') + "\t" + (lineNo - 1)).getBytes(StandardCharsets.UTF_8));
                    }
                    if (freeMemory() < lowMemory) {
                        r.paused = true;
                        r.resumedAfter = lineNo - 1;
                        break;
                    }
                }
                inBatch++;
                String[] qa = chat(line, r);
                if (qa == null) {
                    continue;
                }
                Answer old = all.remove(hash(key(qa[0])));
                if (old != null) {
                    unindex(old);
                    dead++;
                    r.replaced++;
                } else {
                    r.taken++;
                }
                long at = pos;
                pos += write(out, qa[0], qa[1]);
                add(new Answer(this, qa[0], at));
            }
            out.flush();
            goodEnd = pos;
            r.stages++;
        }
        if (!r.paused) {
            resumeFile().delete(); // the whole file is in
        }
        if (dead > 0) {
            compact();
        }
        goodEnd = file.length();
        // the vectors follow the answers' new order: the ones already made are kept
        if (oldVectors != null && dims > 0) {
            newVectorFile(dims, oldVectors);
        } else {
            vectors = null;
            vectorFile().delete();
            for (Answer a : all.values()) {
                a.row = -1;
            }
        }
        return r;
    }

    /** Forgets everything taught (what the pilot confirmed stays). */
    public synchronized void clear() {
        generation++;
        closeData();
        all.clear();
        index.clear();
        pool.clear();
        vectors = null;
        if (file.isFile()) {
            file.delete();
        }
        vectorFile().delete();
        resumeFile().delete();
        goodEnd = 0;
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
        all.put(a);
        for (String w : new java.util.HashSet<String>(java.util.Arrays.asList(a.meaning))) {
            index.computeIfAbsent(w, x -> new ArrayList<Answer>(2)).add(a);
        }
    }

    private void unindex(Answer a) {
        for (String w : new java.util.HashSet<String>(java.util.Arrays.asList(a.meaning))) {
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

    /** taught.ibk: "IBK2", then each record: the question's length and UTF-8 bytes, then the answer's. */
    private static final byte[] MAGIC = {'I', 'B', 'K', '2'};

    /** Writes one record; its length in bytes. */
    private static long write(java.io.DataOutputStream out, String q, String a) throws IOException {
        byte[] qb = q.getBytes(StandardCharsets.UTF_8), ab = a.getBytes(StandardCharsets.UTF_8);
        out.writeInt(qb.length);
        out.write(qb);
        out.writeInt(ab.length);
        out.write(ab);
        return 8L + qb.length + ab.length;
    }

    /** {question, answer} of a record, read from the file; null when it can't be read. */
    synchronized String[] read(Answer a) {
        try {
            if (data == null) {
                data = new java.io.RandomAccessFile(file, "r");
            }
            data.seek(a.at);
            int ql = data.readInt();
            if (ql < 0 || ql > 64 * LONGEST) {
                return null;
            }
            byte[] qb = new byte[ql];
            data.readFully(qb);
            int al = data.readInt();
            if (al < 0 || al > 64 * LONGEST) {
                return null;
            }
            byte[] ab = new byte[al];
            data.readFully(ab);
            return new String[]{new String(qb, StandardCharsets.UTF_8), new String(ab, StandardCharsets.UTF_8)};
        } catch (IOException e) {
            closeData();
            return null;
        }
    }

    private void closeData() {
        if (data != null) {
            try {
                data.close();
            } catch (IOException ignored) {
                // closed anyway
            }
            data = null;
        }
    }

    /** Rewrites taught.ibk with only the answers still kept (an answer taught again leaves its old record behind). */
    private void compact() throws IOException {
        File tmp = new File(file.getPath() + ".tmp");
        try (java.io.RandomAccessFile in = new java.io.RandomAccessFile(file, "r");
             java.io.DataOutputStream out = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(tmp), 1 << 16))) {
            out.write(MAGIC);
            long pos = MAGIC.length;
            byte[] buf = new byte[8192];
            for (Answer a : all.values()) {
                in.seek(a.at);
                int ql = in.readInt();
                if (buf.length < ql) {
                    buf = new byte[ql];
                }
                in.readFully(buf, 0, ql);
                out.writeInt(ql);
                out.write(buf, 0, ql);
                int al = in.readInt();
                if (buf.length < al) {
                    buf = new byte[al];
                }
                in.readFully(buf, 0, al);
                out.writeInt(al);
                out.write(buf, 0, al);
                a.at = pos;
                pos += 8L + ql + al;
            }
        }
        closeData();
        if (!tmp.renameTo(file)) {
            file.delete();
            if (!tmp.renameTo(file)) {
                throw new IOException("couldn't save what was taught");
            }
        }
    }

    private void load() {
        try {
            if (file.isFile() && file.length() >= MAGIC.length && startsWithMagic()) {
                try (java.io.DataInputStream d = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.io.FileInputStream(file), 1 << 16))) {
                    d.skipBytes(MAGIC.length);
                    long pos = MAGIC.length;
                    while (true) {
                        int ql;
                        try {
                            ql = d.readInt();
                        } catch (java.io.EOFException end) {
                            break;
                        }
                        if (ql < 0 || ql > 64 * LONGEST) {
                            throw new IOException("bad record length");
                        }
                        byte[] qb = new byte[ql];
                        d.readFully(qb);
                        int al = d.readInt();
                        if (al < 0 || al > 64 * LONGEST) {
                            throw new IOException("bad record length");
                        }
                        long skipped = 0;
                        while (skipped < al) {
                            long n = d.skip(al - skipped);
                            if (n <= 0) {
                                throw new java.io.EOFException();
                            }
                            skipped += n;
                        }
                        Answer a = new Answer(this, new String(qb, StandardCharsets.UTF_8), pos);
                        Answer old = all.remove(a.hash);
                        if (old != null) {
                            unindex(old);
                        }
                        add(a);
                        pos += 8L + ql + al;
                        goodEnd = pos;
                    }
                }
                mapVectors();
            } else {
                loadOlder();
            }
        } catch (IOException | RuntimeException e) {
            // what was read so far is kept
        }
    }

    private int dupes;
    /** Where the last whole record ends in taught.ibk. */
    private long goodEnd;

    private boolean startsWithMagic() throws IOException {
        byte[] m = new byte[MAGIC.length];
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            return in.read(m) == m.length && java.util.Arrays.equals(m, MAGIC);
        }
    }

    /** An older store (IBK1T TextCode, or the plain table before it): read once and written again as records. */
    private void loadOlder() throws IOException {
        File plain = new File(file.getPath().replaceAll("\\.ibk$", "") + ".tsv");
        java.io.InputStream in;
        if (file.isFile()) {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream raw = new java.io.FileInputStream(file)) {
                TextCode.decode(raw, buf);
            }
            in = new java.io.ByteArrayInputStream(buf.toByteArray());
        } else if (plain.isFile()) {
            in = new java.io.FileInputStream(plain);
        } else {
            return;
        }
        File tmp = new File(file.getPath() + ".tmp");
        try (BufferedReader b = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
             java.io.DataOutputStream out = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(tmp), 1 << 16))) {
            out.write(MAGIC);
            long pos = MAGIC.length;
            String line;
            dupes = 0;
            while ((line = b.readLine()) != null) {
                int tab = line.indexOf('\t');
                if (tab > 0) {
                    String q = unescape(line.substring(0, tab)), a = unescape(line.substring(tab + 1));
                    Answer old = all.remove(hash(key(q)));
                    if (old != null) {
                        unindex(old);
                        dupes++;
                    }
                    long at = pos;
                    pos += write(out, q, a);
                    add(new Answer(this, q, at));
                }
            }
        }
        if (all.isEmpty()) {
            tmp.delete();
            return;
        }
        // records are written in reading order; an answer met twice keeps its later record
        try {
            java.nio.file.Files.move(tmp.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        plain.delete();
        vectorFile().delete(); // the older vectors were in another layout: made again
        if (dupes > 0) {
            compact();
        }
        goodEnd = file.length();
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
