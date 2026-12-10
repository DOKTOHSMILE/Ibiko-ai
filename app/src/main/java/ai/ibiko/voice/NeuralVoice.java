package ai.ibiko.voice;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import java.io.File;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Speaks with a downloaded voice pack ({@link VoicePacks}) instead of the device's text-to-speech: the neural model
 * (sherpa-onnx, on the device, no internet) makes the sound sentence by sentence and an AudioTrack plays it while the
 * rest is still being made. There is no pitch shifting: each voice speaks at its own natural pitch, and only the pace
 * follows the settings. A short pause after each sentence keeps the rhythm of someone talking.
 */
public final class NeuralVoice {
    /** Told as each sentence starts and ends, with the id it was given (the same calls the device's voice makes). */
    public interface Events {
        void onStart(String id);

        void onDone(String id);

        void onError(String id);

    }

    private static final class Item {
        final String id, text;
        final int speaker, epoch;
        final float speed, volume;
        final Events events;
        /** For a {@link #MARK}: run when everything queued before it has been made. */
        Runnable after;
        /** The message ("<chat>/<message>") whose voice this is: its sound is kept under that id. Null: none. */
        String owner;
        /** How many pieces of this sentence are already made, so a pause does not make them again. */
        int fromPart;
        java.util.List<float[]> carried;

        Item(Events events, String id, String text, int speaker, float speed, float volume, int epoch) {
            this.events = events;
            this.id = id;
            this.text = text;
            this.speaker = speaker;
            this.speed = speed;
            this.volume = volume;
            this.epoch = epoch;
        }
    }

    /** Why the human voice last failed to start (Settings › Voice shows it), in files/voices/. */
    public static final String PROBLEM = "voice_problem.txt";

    /** The pause after each sentence, in seconds. */
    static final float GAP = 0.16f;

    private final File filesDir;
    private final LinkedBlockingQueue<Item> queue = new LinkedBlockingQueue<Item>();
    /** Sentences to make ahead that arrived before the voice had loaded: held, not dropped, and made once it has. */
    private final java.util.ArrayList<Item> waitingAhead = new java.util.ArrayList<Item>();
    /** Marks that must run only after {@link #waitingAhead} has been made. */
    private final java.util.ArrayList<Item> waitingMarks = new java.util.ArrayList<Item>();
    private volatile int epoch;
    private volatile VoicePacks.Pack pack;
    private volatile boolean ready, closed;
    private volatile String failed;
    private com.k2fsa.sherpa.onnx.OfflineTts tts;
    private AudioTrack track;
    private int rate;
    private final Thread worker;

    private static NeuralVoice shared;

    /**
     * The one voice engine of the app, loaded once and kept on standby while Ibiko runs: every screen speaks through
     * it, so nothing waits for the model to load again and two voices can never play over each other.
     */
    public static synchronized NeuralVoice shared(File filesDir) {
        if (shared == null || shared.closed || !shared.filesDir.equals(filesDir)) {
            if (shared != null && !shared.closed) {
                shared.shutdown(); // another files folder (only in tests): a fresh engine for it
            }
            shared = new NeuralVoice(filesDir);
        }
        return shared;
    }

    /** Lets the app's voice model go if it is idle (see {@link #sleepIfIdle}); nothing when there is none. */
    public static synchronized void sleepShared() {
        if (shared != null && !shared.closed) {
            shared.sleepIfIdle();
        }
    }

    /** Loads the chosen voice as soon as Ibiko starts (off the main thread), before anything is said. */
    public static void preload(File filesDir, String key) {
        VoicePacks.Pack p = VoicePacks.byKey(key == null ? "" : key);
        if (p != null && VoicePacks.installed(filesDir, p)) {
            shared(filesDir).use(p);
        }
    }

    private NeuralVoice(File filesDir) {
        this.filesDir = filesDir;
        worker = new Thread(this::run, "ibiko-voice");
        worker.setDaemon(true);
        worker.start();
    }

    /** Loads a pack (on the voice's own thread); null or a pack not downloaded turns the neural voice off. */
    public synchronized void use(VoicePacks.Pack p) {
        String key = p == null ? null : p.key;
        if (key != null ? key.equals(wanted) : wanted == null) {
            return; // already loaded or on its way: kept on standby, not loaded again
        }
        wanted = key;
        stop();
        loading = p != null;
        queue.offer(new Item(null, null, key, 0, 0, 0, -1)); // a "load" order, in turn with the speech
    }

    /** The pack last asked for (loaded, loading, or failed). */
    private String wanted;

    /** A pack is being loaded: sentences wait for it rather than going to the device's voice. */
    public boolean loading() {
        return loading && !closed;
    }

    private volatile boolean loading;

    /** Ready to speak: a pack is loaded (or set aside to save memory, and loaded again by the first sentence). */
    public boolean ready() {
        return (ready || asleep) && !closed;
    }

    /** The model was let go to save memory; the pack is still the chosen one and loads again when next needed. */
    private volatile boolean asleep;

    /**
     * Frees the voice model's memory (a few hundred MB) when nothing is being said or made: Ibiko is in the background
     * or the phone is short of memory. The first sentence after loads it again.
     */
    public void sleepIfIdle() {
        if (closed || !ready || sounding || !queue.isEmpty() || !ready2play.isEmpty()) {
            return;
        }
        queue.offer(new Item(null, null, null, 0, 0, 0, SLEEP));
    }

    /** True while the model is set aside to save memory. */
    public boolean asleep() {
        return asleep;
    }

    public VoicePacks.Pack pack() {
        return pack;
    }

    /** Why the last pack didn't load, or null. */
    public String failed() {
        return failed;
    }

    /** Speaks a sentence after those waiting; {@code flush} drops them (and what is playing) first. */
    public void speak(Events events, String id, String text, int speaker, float speed, float volume, boolean flush) {
        if (flush) {
            stop();
        }
        Item it = new Item(events, id, text, speaker, speed, volume, epoch);
        it.owner = owner;
        progressed();
        queue.offer(it);
    }

    /** The message being read or prepared now ("<chat>/<message>"): what is made is kept under it. Null: none. */
    private volatile String owner;

    public void setOwner(String messageOwner) {
        owner = messageOwner;
    }

    /** An item that only makes a sentence's sound ahead, to keep (not to play): marked by this epoch. */
    static final int AHEAD = -2;
    /** A mark in the queue: its runnable runs once all the sound queued before it is made (or couldn't be). */
    static final int MARK = -3;
    /** An order to free the model's memory if nothing is being said or made by the time it is reached. */
    static final int SLEEP = -4;

    /** Runs {@code then} (on the voice's thread) once all the sentences prepared before this call are made. */
    public void afterMade(Runnable then) {
        Item mark = new Item(null, "mark", "", 0, 0, 0, MARK);
        mark.after = then;
        queue.offer(mark);
    }

    /** Whether this sentence's sound is made and kept (in memory, or on the device for a week). */
    public boolean has(String text, int speaker, float speed) {
        return has(owner, text, speaker, speed);
    }

    /** As {@link #has(String, int, float)} for one message, without changing which message is being made now. */
    public boolean has(String messageOwner, String text, int speaker, float speed) {
        String key = madeKey(text, speaker, speed);
        SpeechCache c = said();
        if (messageOwner != null) {
            return c != null && c.has(messageOwner, key); // this message's own kept voice
        }
        synchronized (made) {
            if (made.containsKey(key)) {
                return true;
            }
        }
        return c != null && c.has(key);
    }

    /**
     * Sentences made ahead (text, speaker and speed to the sound): reading aloud asks for the next sentence while this
     * one plays, so when it comes it starts at once instead of being made after the full stop (seconds on a device).
     */
    private final java.util.LinkedHashMap<String, float[]> made = new java.util.LinkedHashMap<String, float[]>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, float[]> e) {
            return size() > 4;
        }
    };

    /** Sentences' sound kept on the device for 30 days ({@link SpeechCache}): Listen plays a prepared reply at once. */
    private volatile SpeechCache said;

    private SpeechCache said() {
        if (said == null && filesDir != null) {
            said = new SpeechCache(filesDir);
        }
        return said;
    }

    /** How high the voice is played (1 normal; above 1 the child's voice): applied as it plays, the speed unchanged. */
    private volatile float pitch = 1f;
    private float pitchSet = 1f;
    /** How fast the kept sound is played (the player's 0.75x … 2x): time-stretched as it plays, the pitch kept. */
    private volatile float tempo = 1f;
    private float tempoSet = 1f;

    public void setTempo(float s) {
        tempo = Math.max(0.5f, Math.min(2.5f, s));
    }

    /** Pitch and speed for the track, when either changed since it was last set. */
    private void applyParams(AudioTrack t) {
        float p = pitch, s = tempo;
        if (p == pitchSet && s == tempoSet) {
            return;
        }
        try {
            t.setPlaybackParams(new android.media.PlaybackParams().setPitch(p).setSpeed(s));
        } catch (RuntimeException ignored) {
            // this device can't change them: played as it is
        }
        pitchSet = p;
        tempoSet = s;
    }

    public void setPitch(float p) {
        pitch = Math.max(0.5f, Math.min(2f, p));
    }

    static String madeKey(String text, int speaker, float speed) {
        return speaker + "|" + Math.round(Math.max(0.5f, Math.min(2f, speed)) * 100) + "|" + (text == null ? "" : text.trim());
    }

    /** Makes the sound of a sentence that is coming next, while the voice is busy saying this one. */
    public void prepare(String text, int speaker, float speed) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        String key = madeKey(text, speaker, speed);
        SpeechCache c = said();
        if (c != null && c.has(owner, key)) {
            return; // already made and kept for this message
        }
        Item it = new Item(null, "ahead", text, speaker, speed, 1f, AHEAD);
        it.owner = owner;
        if (queuedAhead(key, it.owner)) {
            return; // already waiting to be made: a second copy would make the same sentence twice
        }
        queue.offer(it);
    }

    /** Whether this sentence is already waiting to be made ahead (the same words, voice and message). */
    private boolean queuedAhead(String key, String who) {
        for (Item i : queue) {
            if (i.epoch != AHEAD) {
                continue;
            }
            boolean sameOwner = who == null ? i.owner == null : who.equals(i.owner);
            if (sameOwner && key.equals(madeKey(i.text, i.speaker, i.speed))) {
                return true;
            }
        }
        return false;
    }

    /** Stops at once: what is playing and everything waiting. */
    public void stop() {
        epoch++;
        queue.removeIf(i -> i.epoch >= 0);
        ready2play.clear();
        sounding = false;
        AudioTrack t = track;
        if (t != null) {
            try {
                t.pause(); // silent at once; the voice's thread clears what is left before it speaks again
            } catch (IllegalStateException ignored) {
                // released
            }
        }
    }

    public void shutdown() {
        closed = true;
        stop();
        worker.interrupt();
    }

    /** A sentence made ahead, set aside because something to say now came first: made straight after it. */
    private Item held;

    /** The first sentence waiting to be said now (not made ahead), unless a voice load comes before it. */
    private Item firstLive() {
        for (Item i : queue) {
            if (i.epoch == -1) {
                return null; // a voice is loading first: the sentence waits for it
            }
            if (i.epoch >= 0) {
                return i;
            }
        }
        return null;
    }

    /**
     * The next thing for the voice to do. Something to say now always comes first: a reply's sentences made ahead
     * (every reply's, kept for Listen) used to stand in front of it, so a tap on Listen waited until every reply on
     * the screen had been made, minutes on a phone, with the ring turning all that time.
     */
    private Item next() throws InterruptedException {
        Item live = firstLive();
        if (live != null && queue.remove(live)) {
            return live;
        }
        if (held != null) {
            Item h = held;
            held = null;
            return h;
        }
        Item it = queue.take();
        if (it.epoch == AHEAD || it.epoch == MARK) {
            live = firstLive();
            if (live != null && queue.remove(live)) {
                held = it; // made (or run) right after, still before what was queued behind it
                return live;
            }
        }
        return it;
    }

    /** When the voice last got something done (a piece made or played): a stuck voice is told apart from a busy one. */
    private volatile long progress = System.currentTimeMillis();

    public long lastProgress() {
        return progress;
    }

    private void progressed() {
        progress = System.currentTimeMillis();
    }

    private void run() {
        try {
            while (!closed) {
                Item it = next();
                if (it.epoch == SLEEP) {
                    if (ready && !sounding && queue.isEmpty() && ready2play.isEmpty()) {
                        release();
                        asleep = true;
                    }
                    continue;
                }
                if (asleep && (it.epoch == AHEAD || it.epoch >= 0)) {
                    asleep = false;
                    load(wanted); // set aside to save memory: loaded again for this sentence
                }
                if (it.epoch == MARK) {
                    if (!waitingAhead.isEmpty() && !ready) {
                        if (loading) {
                            waitingMarks.add(it); // the voice is still loading: light Listen only once the sound is kept
                            continue;
                        }
                        waitingAhead.clear(); // no voice is coming: nothing will be kept
                    }
                    try {
                        if (it.after != null) {
                            it.after.run();
                        }
                    } catch (RuntimeException ignored) {
                        // a screen gone away: nothing to light up
                    }
                    continue;
                }
                if (it.epoch == AHEAD) {
                    if (!ready) {
                        if (loading) {
                            waitingAhead.add(it); // made when the voice finishes loading, not thrown away
                        }
                        continue;
                    }
                    makeAhead(it);
                    continue;
                }
                if (it.epoch < 0) {
                    load(it.text);
                    continue;
                }
                if (it.epoch != epoch) {
                    continue;
                }
                if (!ready) {
                    // the voice didn't load: nothing is said in another voice (one voice only); the sentence ends
                    it.events.onError(it.id);
                    continue;
                }
                make(it);
            }
        } catch (InterruptedException ended) {
            // shut down
        }
        release();
    }

    /** Thread counts tried the first time a voice loads on this phone (the fastest is kept in voice/<pack>.threads). */
    static int[] threadChoices(int cores) {
        java.util.LinkedHashSet<Integer> t = new java.util.LinkedHashSet<Integer>();
        t.add(Math.min(2, Math.max(1, cores)));
        t.add(Math.max(1, Math.min(4, cores)));
        t.add(Math.max(1, Math.min(6, cores - 1)));
        int[] out = new int[t.size()];
        int i = 0;
        for (int n : t) {
            out[i++] = n;
        }
        return out;
    }

    /**
     * The voice made with the thread count that speaks fastest on this phone. On phones with fast and slow cores, more
     * threads can be slower (the slow cores hold each step back), so the counts are timed once on a test sentence and
     * the fastest kept; later starts read it and load once.
     */
    private com.k2fsa.sherpa.onnx.OfflineTts fastest(VoicePacks.Pack p, File d, String model, String tokens, String data) {
        File saved = new File(VoicePacks.root(filesDir), p.key + ".threads");
        int cores = Runtime.getRuntime().availableProcessors();
        try {
            int n = Integer.parseInt(new String(java.nio.file.Files.readAllBytes(saved.toPath()), "UTF-8").trim());
            if (n >= 1 && n <= 8) {
                return make(p, d, model, tokens, data, n);
            }
        } catch (Exception ignored) {
            // not measured yet on this phone
        }
        com.k2fsa.sherpa.onnx.OfflineTts best = null;
        long bestMs = Long.MAX_VALUE;
        int bestN = threadChoices(cores)[0];
        for (int n : threadChoices(cores)) {
            com.k2fsa.sherpa.onnx.OfflineTts t = make(p, d, model, tokens, data, n);
            long ms;
            try {
                t.generate("Hello.", 0, 1f); // the first run sets the model up: not timed
                long start = System.nanoTime();
                t.generate("The capital of Nigeria is Abuja.", 0, 1f);
                ms = (System.nanoTime() - start) / 1_000_000L;
            } catch (Throwable e) {
                t.release();
                continue;
            }
            if (ms < bestMs) {
                if (best != null) {
                    best.release();
                }
                best = t;
                bestMs = ms;
                bestN = n;
            } else {
                t.release();
            }
        }
        if (best == null) {
            return make(p, d, model, tokens, data, threadChoices(cores)[0]);
        }
        try {
            java.nio.file.Files.write(saved.toPath(), String.valueOf(bestN).getBytes("UTF-8"));
        } catch (java.io.IOException ignored) {
            // measured again next time
        }
        return best;
    }

    private static com.k2fsa.sherpa.onnx.OfflineTts make(VoicePacks.Pack p, File d, String model, String tokens, String data, int threads) {
        com.k2fsa.sherpa.onnx.OfflineTtsModelConfig.Builder m = com.k2fsa.sherpa.onnx.OfflineTtsModelConfig.builder()
                .setNumThreads(threads).setProvider("cpu").setDebug(false);
        if ("kokoro".equals(p.kind)) {
            m.setKokoro(com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig.builder().setModel(model)
                    .setVoices(new File(d, "voices.bin").getPath()).setTokens(tokens).setDataDir(data).build());
        } else {
            m.setVits(com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig.builder().setModel(model).setTokens(tokens)
                    .setDataDir(data).build());
        }
        return new com.k2fsa.sherpa.onnx.OfflineTts(com.k2fsa.sherpa.onnx.OfflineTtsConfig.builder()
                .setModel(m.build()).setMaxNumSentences(1).build());
    }

    private void load(String key) {
        asleep = false;
        release();
        ready = false;
        VoicePacks.Pack p = key == null ? null : VoicePacks.byKey(key);
        pack = p;
        if (p != null && VoicePacks.installed(filesDir, p)) {
            File d = VoicePacks.folder(filesDir, p);
            String data = VoicePacks.espeakData(filesDir, p).getPath(), tokens = new File(d, "tokens.txt").getPath();
            String model = new File(d, p.model).getPath();
            try {
                tts = fastest(p, d, model, tokens, data);
                rate = tts.getSampleRate();
                int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                                .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Math.max(min, rate * 4 / 2)).setTransferMode(AudioTrack.MODE_STREAM).build();
                // a warm-up sentence, not played: the model's first run sets itself up, so the first real one is quick
                try {
                    tts.generate("Hello.", 0, 1f);
                } catch (Throwable ignored) {
                    // only a warm-up
                }
                failed = null;
                ready = true;
                new File(VoicePacks.root(filesDir), PROBLEM).delete();
            } catch (Throwable e) {
                // an engine that won't start says nothing in another voice; why is kept for Settings › Voice and told once
                failed = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
                release();
                try {
                    java.nio.file.Files.write(new File(VoicePacks.root(filesDir), PROBLEM).toPath(),
                            (p.title + "\n" + failed).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (java.io.IOException | RuntimeException ignored) {
                    // nowhere to write it
                }
            }
        }
        loading = false;
        if (ready) {
            for (Item w : waitingAhead) {
                queue.offer(w); // held while the voice loaded: made now, under the message they belong to
            }
        }
        waitingAhead.clear();
        for (Item m : waitingMarks) {
            queue.offer(m);
        }
        waitingMarks.clear();
    }

    /** Frames written since the track was last cleared, and the speech run (epoch) they belong to. */
    private long totalWritten;
    private int playedEpoch = -1;

    /** One sentence's sound, made in full, waiting to be played. */
    private static final class Clip {
        final Item item;
        final float[] samples;
        /** The first piece of its sentence (it starts the sentence) and the last (the pause after it, then done). */
        final boolean first, last;

        Clip(Item item, float[] samples, boolean first, boolean last) {
            this.item = item;
            this.samples = samples;
            this.first = first;
            this.last = last;
        }
    }

    /** Sound is being written to the speaker now. */
    private volatile boolean sounding;

    /** The first piece said after silence is at most this long, so the voice starts with the text, not after it. */
    static final int LEAD_LETTERS = 48;

    /**
     * The parts of a sentence, with the first one cut short (at a comma, else a space, after a few words) when the
     * voice is silent: a short piece is made in a fraction of the time, so speech starts at once and the rest is made
     * while it is heard.
     */
    static java.util.List<String> partsFrom(String text, boolean quick) {
        java.util.List<String> parts = parts(text);
        if (!quick || parts.isEmpty() || parts.get(0).length() <= LEAD_LETTERS + 12) {
            return parts;
        }
        String head = parts.get(0);
        int cut = -1;
        for (String mark : new String[] {", ", "; ", ": ", " - ", " "}) {
            int at = head.lastIndexOf(mark, LEAD_LETTERS);
            if (at >= 12) {
                cut = at + mark.length() - 1;
                break;
            }
        }
        if (cut < 0) {
            return parts;
        }
        java.util.List<String> out = new java.util.ArrayList<String>();
        out.add(head.substring(0, cut + 1).trim());
        out.add(head.substring(cut + 1).trim());
        out.addAll(parts.subList(1, parts.size()));
        return out;
    }

    /**
     * Made sentences waiting to play: the voice makes the next sentence while this one is heard, so playback never
     * waits for the model mid-word (on a slow device the model can make sound slower than it is spoken, and playing
     * it as it came out stuttered and broke words apart).
     */
    private final java.util.concurrent.LinkedBlockingQueue<Clip> ready2play = new java.util.concurrent.LinkedBlockingQueue<Clip>(3);
    private Thread player;

    /** Most letters the model is given at once for live speech: longer sentences are made in parts (long input made it unstable). */
    static final int MOST_LETTERS = 220;

    /** Ahead (to keep under a paragraph, not to play now): a larger piece is faster, because each call has its own setup. */
    static final int AHEAD_LETTERS = 480;

    /** A long sentence in parts at its commas, semicolons or spaces, each at most {@code most}. */
    static java.util.List<String> parts(String text) {
        return parts(text, MOST_LETTERS);
    }

    static java.util.List<String> parts(String text, int most) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        String t = text == null ? "" : text.trim();
        while (t.length() > most) {
            int cut = -1;
            for (String mark : new String[] {"; ", ", ", ": ", " - ", " "}) {
                int at = t.lastIndexOf(mark, most);
                if (at > most / 3) {
                    cut = at + mark.length() - 1;
                    break;
                }
            }
            if (cut < 0) {
                cut = most;
            }
            out.add(t.substring(0, cut + 1).trim());
            t = t.substring(cut + 1).trim();
        }
        if (!t.isEmpty()) {
            out.add(t);
        }
        return out;
    }

    /**
     * Makes a sentence's sound piece by piece and hands each piece to the player as soon as it is made: the first is
     * heard while the next is being made. After silence the first piece is short, so the voice keeps up with the text.
     */
    private void makeAhead(Item it) {
        String known = madeKey(it.text, it.speaker, it.speed);
        SpeechCache kept = said();
        if (kept != null && kept.has(it.owner, known)) {
            return;
        }
        float[] already;
        synchronized (made) {
            already = made.get(known);
        }
        if (already == null && kept != null && it.owner != null) {
            already = kept.get(known); // said live a moment ago: the same sound is filed under its message
        }
        if (already != null && already.length > 0 && kept != null) {
            kept.put(it.owner, known, already, rate);
            return;
        }
        java.util.List<float[]> pieces = it.carried != null ? it.carried : new java.util.ArrayList<float[]>();
        int n = 0;
        for (float[] had : pieces) {
            n += had.length;
        }
        java.util.List<String> bits = parts(it.text, AHEAD_LETTERS);
        try {
            for (int i = it.fromPart; i < bits.size(); i++) {
                com.k2fsa.sherpa.onnx.GeneratedAudio a = tts.generate(bits.get(i), it.speaker, Math.max(0.5f, Math.min(2f, it.speed)));
                float[] got = a == null ? null : a.getSamples();
                if (got != null && got.length > 0) {
                    pieces.add(clean(got));
                    n += got.length;
                }
                progressed();
                it.fromPart = i + 1;
                it.carried = pieces;
                if (i + 1 < bits.size() && firstLive() != null) {
                    // keep what is already made, so a later run does not start the paragraph over
                    if (!pieces.isEmpty() && kept != null) {
                        float[] soFar = new float[n];
                        int p = 0;
                        for (float[] piece : pieces) {
                            System.arraycopy(piece, 0, soFar, p, piece.length);
                            p += piece.length;
                        }
                        kept.put(it.owner, known + "#part" + it.fromPart, soFar, rate);
                    }
                    held = it; // something to say now comes first; this sentence continues where it stopped, in its place
                    return;
                }
            }
        } catch (RuntimeException e) {
            // a piece failed: if earlier pieces already made the whole sentence, still keep them
            if (pieces.isEmpty() || it.fromPart < bits.size()) {
                return;
            }
        }
        if (pieces.isEmpty()) {
            return;
        }
        float[] all = new float[n];
        int at = 0;
        for (float[] p : pieces) {
            System.arraycopy(p, 0, all, at, p.length);
            at += p.length;
        }
        String key = madeKey(it.text, it.speaker, it.speed);
        synchronized (made) {
            made.put(key, all);
        }
        SpeechCache c = said();
        if (c != null) {
            c.put(it.owner, key, all, rate);
        }
    }

    private void make(Item it) throws InterruptedException {
        float[] ahead;
        String key = madeKey(it.text, it.speaker, it.speed);
        synchronized (made) {
            ahead = made.remove(key);
        }
        if (ahead == null && said() != null) {
            ahead = said().get(it.owner, key); // this message's kept voice, made when it arrived
            if (ahead == null && it.owner != null) {
                ahead = said().get(key);
            }
        }
        if (ahead != null && ahead.length > 0) {
            // made ahead while the last sentence played: it starts now, with no wait after the full stop
            ensurePlayer();
            Clip c = new Clip(it, ahead, true, true);
            while (!ready2play.offer(c, 200, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                if (it.epoch != epoch || closed) {
                    return;
                }
            }
            return;
        }
        boolean quick = ready2play.isEmpty() && !sounding;
        java.util.List<String> pieces = partsFrom(it.text, quick);
        boolean first = true;
        java.util.List<float[]> whole = new java.util.ArrayList<float[]>(); // kept, so the next Listen plays at once
        int total = 0;
        for (int i = 0; i < pieces.size(); i++) {
            if (it.epoch != epoch) {
                return; // stopped while it was being made
            }
            float[] got;
            try {
                com.k2fsa.sherpa.onnx.GeneratedAudio a = tts.generate(pieces.get(i), it.speaker,
                        Math.max(0.5f, Math.min(2f, it.speed)));
                got = a == null ? null : a.getSamples();
            } catch (RuntimeException e) {
                it.events.onError(it.id);
                return;
            }
            progressed();
            boolean last = i == pieces.size() - 1;
            if ((got == null || got.length == 0) && !last) {
                continue;
            }
            float[] sound = got == null ? new float[0] : clean(got);
            if (it.epoch != epoch) {
                return;
            }
            ensurePlayer();
            whole.add(sound);
            total += sound.length;
            if (last && said() != null && total > 0) {
                float[] all = new float[total];
                int at = 0;
                for (float[] w : whole) {
                    System.arraycopy(w, 0, all, at, w.length);
                    at += w.length;
                }
                said().put(it.owner, key, all, rate);
            }
            Clip c = new Clip(it, sound, first, last);
            first = false;
            while (!ready2play.offer(c, 200, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                if (it.epoch != epoch || closed) {
                    return;
                }
            }
        }
    }

    /** Keeps the sound within range (no clicks or crackle from samples past full scale) and fades its edges. */
    static float[] clean(float[] s) {
        int fade = Math.min(120, s.length / 4);
        for (int i = 0; i < s.length; i++) {
            float v = s[i];
            if (Float.isNaN(v)) {
                v = 0f;
            }
            v = Math.max(-0.98f, Math.min(0.98f, v));
            if (i < fade) {
                v *= i / (float) fade;
            } else if (i >= s.length - fade) {
                v *= (s.length - 1 - i) / (float) fade;
            }
            s[i] = v;
        }
        return s;
    }

    private synchronized void ensurePlayer() {
        if (player != null && player.isAlive()) {
            return;
        }
        player = new Thread(() -> {
            try {
                while (!closed) {
                    play(ready2play.take());
                }
            } catch (InterruptedException ended) {
                // shut down
            }
        }, "ibiko-voice-player");
        player.setDaemon(true);
        player.start();
    }

    private void play(Clip c) {
        Item it = c.item;
        final int mine = it.epoch;
        final AudioTrack t = track;
        if (mine != epoch) {
            return;
        }
        if (t == null) {
            it.events.onError(it.id); // no speaker to play on: the sentence ends rather than waiting for ever
            return;
        }
        try {
            if (mine != playedEpoch) {
                // new speech after a stop: anything left in the track from the old speech is dropped here, on this thread
                t.pause();
                t.flush();
                totalWritten = 0;
                playedEpoch = mine;
            }
            if (c.first) {
                it.events.onStart(it.id);
            }
            t.setVolume(it.volume);
            applyParams(t); // the child's voice played higher, and the player's speed: neither makes the sound again
            t.play();
            sounding = true;
            int step = rate / 10; // a tenth of a second at a time, so a stop is heard at once
            for (int i = 0; i < c.samples.length && mine == epoch; i += step) {
                applyParams(t); // a speed picked mid-sentence is heard within a tenth of a second
                int len = Math.min(step, c.samples.length - i);
                if (!writeAll(t, c.samples, i, len, mine)) {
                    break;
                }
            }
            if (!c.last) {
                return; // the next piece of the same sentence follows straight on, with no pause
            }
            if (mine == epoch) {
                float[] gap = new float[(int) (rate * GAP)];
                writeAll(t, gap, 0, gap.length, mine);
            }
            // done when the last of it has been heard, not when it was written; a track whose position stops moving
            // (the sound went elsewhere, or the device stalled it) ends the sentence instead of holding it for ever
            long seen = -1, still = System.currentTimeMillis();
            while (mine == epoch && !closed) {
                long head = t.getPlaybackHeadPosition() & 0xffffffffL;
                if (head >= totalWritten) {
                    break;
                }
                if (head != seen) {
                    seen = head;
                    still = System.currentTimeMillis();
                    progressed();
                } else if (System.currentTimeMillis() - still > STALL_MS) {
                    break;
                }
                Thread.sleep(15);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (RuntimeException e) {
            if (mine == epoch) {
                it.events.onError(it.id);
            }
            return;
        }
        sounding = false;
        if (mine == epoch) {
            it.events.onDone(it.id);
        }
    }

    /** How long a track may sit without playing anything before the sentence is given up. */
    static final long STALL_MS = 4000;

    /**
     * Writes the samples without ever blocking for good. A blocking write to a paused track (a stop, Pause, or a new
     * message pauses it) waits until the track plays again, and nothing would ever play it: the player's thread hung,
     * every later sentence waited behind it, and Listen showed the loading ring for ever. Here the write gives way as
     * soon as the speech is stopped, and a track that takes nothing for a while is started again or let go.
     * False when it stopped before all was written.
     */
    private boolean writeAll(AudioTrack t, float[] samples, int from, int len, int mine) throws InterruptedException {
        int done = 0;
        long idle = System.currentTimeMillis();
        while (done < len) {
            if (mine != epoch || closed) {
                return false;
            }
            int w = t.write(samples, from + done, len - done, AudioTrack.WRITE_NON_BLOCKING);
            if (w < 0) {
                throw new IllegalStateException("audio write " + w);
            }
            if (w > 0) {
                done += w;
                totalWritten += w;
                idle = System.currentTimeMillis();
                progressed();
                continue;
            }
            if (t.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                t.play(); // full, and not playing: it was paused under this speech, so it plays on
            }
            if (System.currentTimeMillis() - idle > STALL_MS) {
                return false;
            }
            Thread.sleep(8);
        }
        return true;
    }

    private void release() {
        ready = false;
        if (tts != null) {
            try {
                tts.release();
            } catch (Throwable ignored) {
                // gone
            }
            tts = null;
        }
        if (track != null) {
            try {
                track.release();
            } catch (RuntimeException ignored) {
                // gone
            }
            track = null;
        }
        totalWritten = 0;
        playedEpoch = -1;
    }
}
