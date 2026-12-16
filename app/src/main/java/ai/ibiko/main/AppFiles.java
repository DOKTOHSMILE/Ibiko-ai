package ai.ibiko.main;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.zip.GZIPInputStream;

/**
 * The files Ibiko needs before it opens: carried inside the app (the build puts them in its assets) and unpacked on the
 * first start, or, from a build that couldn't carry them, downloaded once; either way checked against their checksum. The pilot only sees "Downloading app files"; until they are in place the app does not open
 * (AppFilesActivity). They are the common-sense table (brain/knowledge/concepts.tsv) the comprehension layer reads
 * and the human voice (Kokoro: a man's and a woman's voices, {@link ai.ibiko.voice.VoicePacks}). Models (llama and
 * the others) are not among them: they are chosen and downloaded in Settings. Pure Java: the network is behind
 * {@link Source} so tests give a file instead.
 */
public final class AppFiles {
    private AppFiles() {
    }

    /** Which build of the table the app expects; tools/build_concepts.py prints the checksum for a new one. */
    static final String CONCEPTS_VERSION = "2026-11-11";
    static final String CONCEPTS_SHA256 = "4e019a34747edd6fa3989f3d570978b2a7c266cfe202b570de5200abd16d9f04";
    static final String CONCEPTS_URL = "https://raw.githubusercontent.com/DOKTOHSMILE/Dvine-ai-frontend/main/downloads/knowledge/concepts-"
            + CONCEPTS_VERSION + ".tsv.gz";
    /** What the pilot is shown, the same for every file. */
    public static final String TITLE = "Downloading app files";
    /** What the pilot is shown when the files are inside the app: they are only unpacked. */
    public static final String SETTING_UP = "Setting up Ibiko";

    /** Where a download comes from; it can start part-way, so a broken download carries on (resume). */
    public interface Source extends ai.ibiko.net.Resume.Source {
    }

    /** How far it is, over all the files: a percent (0 to 100) and a line such as "12.3 of 105.0 MB". */
    public interface Progress {
        void at(int percent, String line);
    }

    /** The fast neural voice (Piper Amy): an optional download in Settings, no longer needed to open the app. */
    public static final ai.ibiko.voice.VoicePacks.Pack VOICE = ai.ibiko.voice.VoicePacks.DEFAULT;
    /** The common-sense table's download size, for the one progress bar over everything. */
    static final long CONCEPTS_BYTES = 2_622_379L;

    public static final Source WEB = ai.ibiko.net.Resume.WEB::open;

    /**
     * The files carried inside the app ({@code assets/appfiles/<name>}, put there by the build), read from the APK
     * with no internet; a file the build couldn't carry comes from {@code fallback} (the web).
     */
    public static Source bundled(java.util.function.Function<String, InputStream> assets, Source fallback) {
        return (url, from, info) -> {
            String name = url.substring(url.lastIndexOf('/') + 1);
            InputStream in = assets.apply("appfiles/" + name);
            if (in == null) {
                return fallback.open(url, from, info);
            }
            long skipped = 0;
            while (skipped < from) {
                long s = in.skip(from - skipped);
                if (s <= 0) {
                    break;
                }
                skipped += s;
            }
            if (info != null && info.length >= 2) {
                info[0] = -1; // the length is checked by its checksum once read
                info[1] = skipped == from ? 1 : 0;
            }
            return in;
        };
    }

    /** Whether the app carries its files inside (then the first start needs no internet). */
    public static boolean carried(java.util.function.Function<String, InputStream> assets) {
        try (InputStream in = assets.apply("appfiles/" + CONCEPTS_URL.substring(CONCEPTS_URL.lastIndexOf('/') + 1))) {
            return in != null;
        } catch (IOException e) {
            return false;
        }
    }

    /** How long a broken download waits before it carries on (tests don't wait). */
    static ai.ibiko.net.Resume.Pause pause = ai.ibiko.net.Resume.WAIT;

    static File concepts(File filesDir) {
        return new File(new File(new File(filesDir, "brain"), "knowledge"), "concepts.tsv");
    }

    private static File mark(File filesDir) {
        return new File(concepts(filesDir).getPath() + ".download");
    }

    /**
     * What the first start needs besides the common-sense table: no voice. Marketing speaks with the phone's own voice;
     * {@link #VOICE} is downloaded only when chosen in Settings.
     */
    static final ai.ibiko.voice.VoicePacks.Pack FIRST_START_VOICE = null;

    /** Everything is in place: the app can open. */
    public static boolean ready(File filesDir) {
        return ready(filesDir, FIRST_START_VOICE);
    }

    static boolean ready(File filesDir, ai.ibiko.voice.VoicePacks.Pack voice) {
        return conceptsReady(filesDir) && (voice == null || ai.ibiko.voice.VoicePacks.installed(filesDir, voice))
                && !needEncoder(filesDir);
    }

    /**
     * The sentence encoder (all-MiniLM-L6-v2, 25 MB) Ibiko finds answers by meaning with: downloaded at the first start
     * rather than carried in the app, and only on a phone whose processor runs it (on the others it would never load).
     */
    static boolean needEncoder(File filesDir) {
        return encoderWanted.getAsBoolean() && !ai.ibiko.ibiko1.neural.SentenceEncoder.installed(filesDir);
    }

    /** Whether this phone runs the encoder (tests set it). */
    static java.util.function.BooleanSupplier encoderWanted = ai.ibiko.ibiko1.neural.SentenceEncoder::wanted;

    static boolean conceptsReady(File filesDir) {
        File f = concepts(filesDir), m = mark(filesDir);
        try {
            return f.isFile() && f.length() > 0 && m.isFile()
                    && CONCEPTS_VERSION.equals(new String(Files.readAllBytes(m.toPath()), StandardCharsets.UTF_8).trim());
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Downloads what is missing, checks it and unpacks it, with one progress over all of it. Throws when a download
     * breaks off or is not the expected file; nothing half-made is left as if it were ready.
     */
    public static void fetch(File filesDir, Source source, Progress progress) throws IOException {
        fetch(filesDir, source, progress, FIRST_START_VOICE);
    }

    static synchronized void fetch(File filesDir, Source source, Progress progress, ai.ibiko.voice.VoicePacks.Pack voice)
            throws IOException {
        boolean needConcepts = !conceptsReady(filesDir);
        boolean needVoice = voice != null && !ai.ibiko.voice.VoicePacks.installed(filesDir, voice);
        boolean needEncoder = needEncoder(filesDir);
        final long e = needEncoder ? ai.ibiko.ibiko1.neural.SentenceEncoder.BYTES : 0;
        final long a = (needConcepts ? CONCEPTS_BYTES : 0) + e, b = needVoice ? voice.bytes : 0, all = Math.max(1, a + b);
        if (needEncoder) {
            fetchEncoder(filesDir, source, (got, total) -> say(progress, got, all, null));
        }
        if (needConcepts) {
            fetchConcepts(filesDir, source, (got, total) -> say(progress, e + got, all, null));
        }
        if (needVoice) {
            // the voice: downloaded (most of the bar), then unpacked (the last tenth)
            ai.ibiko.voice.VoicePacks.install(filesDir, voice, source::open, (stage, pct) -> {
                if ("Downloading".equals(stage)) {
                    say(progress, a + (long) (b * 0.9 * pct / 100.0), all, null);
                } else {
                    say(progress, a + (long) (b * (0.9 + 0.1 * pct / 100.0)), all, "Setting up the app files");
                }
            });
        }
        if (progress != null) {
            progress.at(100, "Done");
        }
    }

    private static void say(Progress p, long got, long all, String line) {
        if (p != null) {
            p.at((int) Math.min(100, got * 100 / all), line != null ? line
                    : String.format(java.util.Locale.US, "%.1f of %.1f MB", got / 1048576.0, all / 1048576.0));
        }
    }

    private interface Bytes {
        void at(long got, long total);
    }

    /** The sentence encoder: downloaded (a broken download carries on), checked by its SHA-256, then put in place. */
    private static void fetchEncoder(File filesDir, Source source, Bytes progress) throws IOException {
        File out = ai.ibiko.ibiko1.neural.SentenceEncoder.file(filesDir);
        out.getParentFile().mkdirs();
        File part = new File(out.getPath() + ".part");
        ai.ibiko.net.Resume.fetch(ai.ibiko.ibiko1.neural.SentenceEncoder.URL, part, source, progress::at,
                ai.ibiko.net.Resume.TRIES, pause);
        if (part.length() != ai.ibiko.ibiko1.neural.SentenceEncoder.BYTES
                || !ai.ibiko.ibiko1.neural.SentenceEncoder.SHA256.equals(ai.ibiko.net.Resume.sha256(part))) {
            part.delete();
            throw new IOException("The download was not the expected file.");
        }
        Files.move(part.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static void fetchConcepts(File filesDir, Source source, Bytes progress) throws IOException {
        File out = concepts(filesDir);
        File dir = out.getParentFile();
        dir.mkdirs();
        File gz = new File(dir, "concepts.tsv.gz.part"), tsv = new File(dir, "concepts.tsv.part");
        // what arrived before is kept: a broken download carries on from there
        ai.ibiko.net.Resume.fetch(CONCEPTS_URL, gz, source, progress::at, ai.ibiko.net.Resume.TRIES, pause);
        if (!CONCEPTS_SHA256.equals(ai.ibiko.net.Resume.sha256(gz))) {
            gz.delete();
            throw new IOException("The download was not the expected file.");
        }
        try (InputStream in = new GZIPInputStream(new FileInputStream(gz), 65536); OutputStream o = new FileOutputStream(tsv)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                o.write(buf, 0, n);
            }
        } catch (IOException e) {
            tsv.delete();
            throw e;
        } finally {
            gz.delete();
        }
        Files.move(tsv.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.write(mark(filesDir).toPath(), CONCEPTS_VERSION.getBytes(StandardCharsets.UTF_8));
    }
}
