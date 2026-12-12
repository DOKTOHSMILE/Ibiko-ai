package ai.ibiko.social.campaign;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Explainer clips: a post told as a few slides, each line on screen as a caption and read aloud by the phone's own
 * voice (text to speech, nothing to pay), with the campaign's music quietly under it.
 */
public final class ClipVoice {
    /** The most slides an explainer has, and the longest line on one. */
    static final int MOST_SLIDES = 6, LONGEST = 110;
    /** A slide stays at least this long, and this long after its line is read. */
    static final int SHORTEST_MS = 2200, AFTER_MS = 600;
    /** How loud the music is under the voice (it comes back up between lines). */
    static final double UNDER_VOICE = 0.18, ALONE = 0.55;

    private ClipVoice() {
    }

    /**
     * The post as slides: its headline first, then its sentences, without links, hashtags or emoji, long ones split,
     * the call to action last; at most {@link #MOST_SLIDES}.
     */
    public static List<String> script(String headline, String text) {
        List<String> out = new ArrayList<String>();
        String h = clean(headline);
        if (!h.isEmpty()) {
            out.add(h);
        }
        String body = clean(text);
        for (String sentence : body.split("(?<=[.!?])\\s+|\\n+")) {
            String s = sentence.trim();
            while (s.length() > LONGEST) {
                int cut = s.lastIndexOf(' ', LONGEST);
                if (cut < 40) {
                    cut = LONGEST;
                }
                addLine(out, s.substring(0, cut).trim(), h);
                s = s.substring(cut).trim();
            }
            addLine(out, s, h);
        }
        if (out.size() > MOST_SLIDES) {
            // the opening lines and the last one (where the call to action is)
            List<String> kept = new ArrayList<String>(out.subList(0, MOST_SLIDES - 1));
            kept.add(out.get(out.size() - 1));
            return kept;
        }
        return out;
    }

    private static void addLine(List<String> out, String s, String headline) {
        if (s.replaceAll("[^\\p{L}\\p{N}]", "").length() >= 3 && !s.equalsIgnoreCase(headline)) {
            out.add(s);
        }
    }

    /** Words for reading out and showing: no links, hashtags, mentions or emoji, spaces tidied. */
    static String clean(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("https?://\\S+|www\\.\\S+", "")
                .replaceAll("(^|\\s)[#@]\\w+", " ")
                .replaceAll("[\\p{So}\\p{Cn}\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}\\x{200D}]", "")
                .replace("(Made with AI)", "")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\s*\\n\\s*", "\n")
                .trim();
    }

    /** How long each slide shows: its line's speaking time and a breath after, never shorter than {@link #SHORTEST_MS}. */
    static int[] timing(int[] spokenMs) {
        int[] ms = new int[spokenMs.length];
        for (int i = 0; i < ms.length; i++) {
            ms[i] = Math.max(SHORTEST_MS, spokenMs[i] + AFTER_MS);
        }
        return ms;
    }

    /**
     * The sound track: each line's voice from its slide's start, the music under it, lowered while a voice speaks.
     * Every part is 44.1 kHz interleaved stereo; the result is as long as {@code music}.
     */
    static short[] mix(short[] music, List<short[]> voices, int[] slideMs) {
        int n = music.length;
        double[] voice = new double[n];
        boolean[] speaking = new boolean[n / 2 + 1];
        long start = 0;
        for (int i = 0; i < voices.size() && i < slideMs.length; i++) {
            short[] v = voices.get(i);
            int at = (int) (start * ClipMusic.RATE / 1000) * 2;
            for (int k = 0; v != null && k < v.length && at + k < n; k++) {
                voice[at + k] += v[k];
                speaking[(at + k) / 2] = true;
            }
            start += slideMs[i];
        }
        short[] out = new short[n];
        double level = ALONE;
        for (int k = 0; k < n; k++) {
            double want = speaking[k / 2] ? UNDER_VOICE : ALONE;
            level += (want - level) * 0.0005; // eased, so the music dips and comes back smoothly
            double s = music[k] * level + voice[k];
            out[k] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(s)));
        }
        return out;
    }

    /** The voice reading each line as 44.1 kHz stereo; null for a line it couldn't read, or null if there's no voice. */
    static List<short[]> speak(Context c, List<String> lines, File dir) {
        final CountDownLatch ready = new CountDownLatch(1);
        final boolean[] ok = new boolean[1];
        final TextToSpeech[] holder = new TextToSpeech[1];
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        final java.util.concurrent.atomic.AtomicBoolean gaveUp = new java.util.concurrent.atomic.AtomicBoolean();
        main.post(() -> holder[0] = new TextToSpeech(c.getApplicationContext(), status -> {
            ok[0] = status == TextToSpeech.SUCCESS;
            ready.countDown();
            if (gaveUp.get() && holder[0] != null) {
                holder[0].shutdown(); // started after the wait was over: nobody else shuts it down
            }
        }));
        try {
            if (!ready.await(15, TimeUnit.SECONDS) || !ok[0] || holder[0] == null) {
                return null;
            }
            TextToSpeech tts = holder[0];
            Locale l = Locale.getDefault();
            if (tts.isLanguageAvailable(l) < TextToSpeech.LANG_AVAILABLE) {
                l = Locale.US;
            }
            tts.setLanguage(l);
            tts.setSpeechRate(0.95f);
            dir.mkdirs();
            List<short[]> out = new ArrayList<short[]>();
            for (int i = 0; i < lines.size(); i++) {
                File wav = new File(dir, "line" + i + ".wav");
                final CountDownLatch done = new CountDownLatch(1);
                final String id = "line" + i;
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String u) {
                    }

                    @Override
                    public void onDone(String u) {
                        done.countDown();
                    }

                    @Override
                    public void onError(String u) {
                        done.countDown();
                    }
                });
                int r = tts.synthesizeToFile(lines.get(i), new android.os.Bundle(), wav, id);
                boolean finished = r == TextToSpeech.SUCCESS && done.await(30, TimeUnit.SECONDS);
                out.add(finished ? wav(wav) : null);
                wav.delete();
            }
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            gaveUp.set(true);
            TextToSpeech tts = holder[0];
            if (tts != null) {
                main.post(tts::shutdown);
            }
        }
    }

    /** A WAV file's sound (16-bit PCM, any rate, mono or stereo) as 44.1 kHz stereo; null when it isn't one. */
    static short[] wav(File f) {
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            byte[] all = new byte[(int) Math.min(in.length(), 64L * 1024 * 1024)];
            in.readFully(all);
            return wav(all);
        } catch (Exception e) {
            return null;
        }
    }

    static short[] wav(byte[] all) {
        ByteBuffer b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        if (all.length < 44 || b.getInt(0) != 0x46464952 || b.getInt(8) != 0x45564157) { // "RIFF", "WAVE"
            return null;
        }
        int pos = 12, rate = 0, chans = 0, bits = 0;
        while (pos + 8 <= all.length) {
            int id = b.getInt(pos), size = b.getInt(pos + 4);
            if (id == 0x20746d66) { // "fmt "
                chans = b.getShort(pos + 10);
                rate = b.getInt(pos + 12);
                bits = b.getShort(pos + 22);
            } else if (id == 0x61746164) { // "data"
                if (bits != 16 || rate <= 0 || chans <= 0) {
                    return null;
                }
                int len = Math.min(size < 0 ? all.length : size, all.length - pos - 8) / 2;
                short[] s = new short[len];
                b.position(pos + 8);
                b.asShortBuffer().get(s, 0, len);
                List<short[]> parts = new ArrayList<short[]>();
                parts.add(s);
                double secs = (len / (double) chans) / rate;
                return raw(parts, chans, rate, secs);
            }
            if (size < 0 || size > all.length) {
                return null; // a chunk that claims no size or more than the file: not a readable WAV (it looped forever)
            }
            pos += 8 + size + (size & 1);
        }
        return null;
    }

    /** Decoded sound at any rate as 44.1 kHz stereo, as it is (no fades, no level change: it's a voice). */
    static short[] raw(List<short[]> parts, int chans, int rate, double seconds) {
        int total = 0;
        for (short[] p : parts) {
            total += p.length;
        }
        short[] all = new short[total];
        int at = 0;
        for (short[] p : parts) {
            System.arraycopy(p, 0, all, at, p.length);
            at += p.length;
        }
        int c = Math.max(1, chans), frames = total / c, n = (int) (seconds * ClipMusic.RATE);
        short[] out = new short[n * 2];
        for (int i = 0; i < n && frames > 1; i++) {
            double src = Math.min(frames - 1.001, i * (double) rate / ClipMusic.RATE);
            int a = (int) src;
            double w = src - a;
            int rc = c > 1 ? 1 : 0;
            out[2 * i] = (short) Math.round(all[a * c] * (1 - w) + all[(a + 1) * c] * w);
            out[2 * i + 1] = (short) Math.round(all[a * c + rc] * (1 - w) + all[(a + 1) * c + rc] * w);
        }
        return out;
    }

    /** The speaking time of a voice in milliseconds. */
    static int ms(short[] voice) {
        return voice == null ? 0 : (int) ((voice.length / 2) * 1000L / ClipMusic.RATE);
    }

    /**
     * The explainer for a post: its script read aloud over its pictures; null when there's nothing to show or this
     * phone can't make it (then the plain clip is made instead).
     */
    public static File explainer(Context c, Campaign camp, Campaign.Item it, List<File> files, File out) {
        List<String> lines = script(it.headline, it.text);
        if (lines.isEmpty() || ClipMaker.stills(files).isEmpty()) {
            return null;
        }
        String mood = ClipMusic.NONE.equals(camp.music) ? ClipMusic.NONE : ClipMusic.CALM.equals(camp.music) ? ClipMusic.CALM : ClipMusic.UPBEAT;
        File song = ClipMusic.OWN.equals(camp.music) && !camp.song.isEmpty() ? new File(camp.song) : null;
        return told(c, files, lines, mood, song, it.id.hashCode(), new File(out.getParentFile(), "voice-" + it.id), out);
    }

    /**
     * Pictures shown one per line while the line is read aloud, over music ducked under the voice (none for
     * {@link ClipMusic#NONE}; the owner's song when given and readable). Null when there's no voice on this phone.
     */
    public static File told(Context c, List<File> files, List<String> lines, String mood, File song, long seed, File voiceDir, File out) {
        List<short[]> voices = speak(c, lines, voiceDir);
        if (voices == null) {
            return null; // no voice on this phone
        }
        int[] spoken = new int[lines.size()];
        for (int i = 0; i < spoken.length; i++) {
            spoken[i] = ms(voices.get(i));
        }
        int[] slides = timing(spoken);
        double seconds = ClipMaker.seconds(slides);
        short[] music = null;
        if (!ClipMusic.NONE.equals(mood)) {
            if (song != null && song.isFile()) {
                music = ClipMusic.read(song, seconds);
            }
            if (music == null) {
                music = ClipMusic.compose(ClipMusic.CALM.equals(mood) ? ClipMusic.CALM : ClipMusic.UPBEAT, seconds, seed);
            }
        }
        if (music == null) {
            music = new short[(int) (seconds * ClipMusic.RATE) * 2];
        }
        ClipMusic.Encoded sound = ClipMusic.encode(mix(music, voices, slides));
        return ClipMaker.explainer(files, lines, slides, out, sound);
    }

    /** As {@link #told} without a voice: each picture held long enough to read its line, over the music. */
    public static File shown(List<File> files, List<String> lines, String mood, long seed, File out) {
        // one slide a line (the pictures taken in turn): the call to action, last, is never cut by the picture count
        int[] ms = new int[Math.max(1, lines.size())];
        java.util.Arrays.fill(ms, ClipMaker.HOLD_MS);
        return ClipMaker.explainer(files, lines, ms, out, ClipMusic.forClip(mood, null, ClipMaker.seconds(ms), seed));
    }
}
