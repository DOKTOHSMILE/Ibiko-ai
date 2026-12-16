package ai.ibiko.ibiko1.neural;

import java.io.File;

/**
 * A trained sentence encoder: all-MiniLM-L6-v2 (Apache 2.0, about 22M parameters, GGUF Q8_0, 25 MB), run by the
 * app's own llama.cpp engine (libibiko_llm, {@code ibiko::Embedder}). A text in, one 384-number meaning vector out
 * (length 1): two texts that mean the same have vectors close together even when their words differ, and opposites
 * ("down" against "happy") are told apart, which averaged word vectors can't do. A few milliseconds a sentence on a
 * phone's CPU, nothing generated. {@link #get()} is null when the file or the native engine isn't there; everything
 * that uses it then keeps to the word match.
 */
public final class SentenceEncoder {
    /** Where the app keeps the file (downloaded at the first start with the app's other files). */
    public static final String FILE = "minilm/all-MiniLM-L6-v2-Q8_0.gguf";

    private final long handle;

    private SentenceEncoder(long handle) {
        this.handle = handle;
    }

    private static volatile SentenceEncoder shared;
    private static volatile File where;

    /** Tells it where the app's files are; it is loaded on first use. */
    public static void at(File filesDir) {
        where = filesDir == null ? null : new File(filesDir, FILE);
    }

    /** The encoder, loaded once (a fraction of a second), or null when it isn't available. Not on the main thread. */
    public static SentenceEncoder get() {
        if (shared == null) {
            synchronized (SentenceEncoder.class) {
                if (shared == null && where != null && where.isFile() && where.length() == BYTES && processorRunsIt()
                        && ai.ibiko.llm.NativeLlm.available()) {
                    shared = open(where.getPath());
                }
            }
        }
        return shared;
    }

    private static Boolean runs;

    /**
     * Whether this phone's processor can run the engine: 64-bit ARM with dot-product instructions, what libibiko_llm is
     * built for (LocalModel.cpuSupported, the device model's own check). Without them the engine stops the app with an
     * illegal instruction (seen on the CI emulator), so the encoder stays off and the word match answers.
     */
    static synchronized boolean processorRunsIt() {
        if (runs == null) {
            String info = null;
            try {
                info = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc/cpuinfo")), "UTF-8");
            } catch (java.io.IOException | RuntimeException | Error ignored) {
                // unreadable: treated as not supported
            }
            String[] abis;
            try {
                abis = android.os.Build.SUPPORTED_ABIS;
            } catch (RuntimeException | Error e) {
                abis = new String[0];
            }
            runs = ai.ibiko.llm.LocalModel.cpuSupported(abis == null ? new String[0] : abis, info);
        }
        return runs;
    }

    /** Its name in the APK's assets (app/build.gradle appFiles: downloaded at build time, checked by SHA-256). */
    static final String BUNDLED = "appfiles/all-MiniLM-L6-v2-Q8_0.gguf";
    /** Its exact size, so a cut-off copy is never used. */
    public static final long BYTES = 25_282_528L;
    /** Where the first start downloads it (pinned to one revision), and its SHA-256. */
    public static final String URL = "https://huggingface.co/Mozilla/all-MiniLM-L6-v2-GGUF/resolve/"
            + "d5af1fc4fa1fd5d247bde5b55610174c9586e4cd/all-MiniLM-L6-v2-Q8_0.gguf";
    public static final String SHA256 = "ff33740b2eebbd62607d00b92b5b2d72bcff62cdc742bcd506ca0e574bb8e1c3";

    /** The file in the app's files. */
    public static File file(File filesDir) {
        return new File(filesDir, FILE);
    }

    /** Whether this phone should have it: its processor runs the engine. A phone that can't doesn't download it. */
    public static boolean wanted() {
        return processorRunsIt();
    }

    /** Whether it is in place, whole. */
    public static boolean installed(File filesDir) {
        File f = file(filesDir);
        return f.isFile() && f.length() == BYTES;
    }

    /**
     * Copies the encoder out of the APK into the app's files once (llama.cpp maps a real file); nothing when it is
     * already there or the APK doesn't carry it. Off the main thread: 25 MB.
     */
    public static void install(java.util.function.Function<String, java.io.InputStream> assets) {
        File out = where;
        if (out == null || (out.isFile() && out.length() == BYTES) || !processorRunsIt()) {
            return;
        }
        File part = new File(out.getPath() + ".part");
        try (java.io.InputStream in = assets.apply(BUNDLED)) {
            if (in == null) {
                return; // a build without it: the word match alone answers
            }
            out.getParentFile().mkdirs();
            try (java.io.OutputStream o = new java.io.FileOutputStream(part)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) {
                    o.write(buf, 0, n);
                }
            }
            if (part.length() == BYTES && part.renameTo(out)) {
                return;
            }
        } catch (java.io.IOException | RuntimeException ignored) {
            // tried again at the next start
        }
        part.delete();
    }

    /** Opens a model file directly (tests, or a file in another place); null when it can't be read. */
    public static SentenceEncoder open(String path) {
        try {
            long h = nLoad(path, 2);
            return h == 0 ? null : new SentenceEncoder(h);
        } catch (UnsatisfiedLinkError e) {
            return null; // a native part without the encoder
        }
    }

    /** Uses this encoder from now on (tests). */
    public static synchronized void use(SentenceEncoder e) {
        shared = e;
    }

    /** The text's meaning vector (length 1), or null. */
    public synchronized float[] encode(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        return nEmbed(handle, text);
    }

    /** Cosine similarity of two vectors of length 1. */
    public static double cosine(float[] a, float[] b) {
        double d = 0;
        for (int i = 0; i < a.length && i < b.length; i++) {
            d += a[i] * b[i];
        }
        return d;
    }

    static native long nLoad(String path, int threads);

    static native float[] nEmbed(long handle, String text);

    static native void nFree(long handle);
}
