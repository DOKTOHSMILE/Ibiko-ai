package ai.ibiko.social.campaign;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The music under a campaign's clips: composed on the phone (so no one's copyright is used), or the owner's own track.
 * Everything here is 44.1 kHz, 16-bit stereo, encoded to AAC for the clip.
 */
public final class ClipMusic {
    public static final int RATE = 44_100;
    /** The kinds of music Ibiko composes, and "none". */
    public static final String UPBEAT = "upbeat", CALM = "calm", NONE = "none", OWN = "own";

    private ClipMusic() {
    }

    /** A music choice from the owner's words or a setting; upbeat when unclear. */
    public static String mood(String s) {
        String m = s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
        if (m.matches(".*\\b(none|no music|silent|off|false)\\b.*")) {
            return NONE;
        }
        if (m.equals(OWN) || m.matches(".*\\b(my|own)\\b.*\\b(song|track|music|audio|sound)s?\\b.*")) {
            return OWN;
        }
        if (m.matches(".*\\b(calm|soft|chill|slow|relax\\w*|gentle|ambient)\\b.*")) {
            return CALM;
        }
        return UPBEAT;
    }

    /** A song file the owner can send for the clips. */
    public static boolean isAudio(String path) {
        return path != null && path.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|m4a|aac|wav|ogg|oga|opus|flac|amr)$");
    }

    /** The major scale's steps, in semitones from the key note. */
    private static final int[] SCALE = {0, 2, 4, 5, 7, 9, 11};
    /** Chord progressions as scale degrees (0 = the key's own chord): pop, soulful, gospel, highlife, minor, sunny. */
    static final int[][] PROGRESSIONS = {
            {0, 4, 5, 3}, {5, 3, 0, 4}, {0, 5, 3, 4}, {1, 4, 0, 5}, {0, 3, 4, 3}, {5, 4, 3, 4}, {0, 2, 3, 4}, {3, 4, 5, 5}};
    /** The upbeat grooves: four on the floor, Afrobeats, a log-drum groove, highlife guitar. */
    static final String[] GROOVES = {"pop", "afro", "log drum", "highlife"};
    /** The calm grooves: soft pads, a piano, a slow lo-fi beat. */
    static final String[] CALM_GROOVES = {"pads", "piano", "lo-fi"};

    /** One tune's choices, all from the seed: so each video gets its own music, and the same video the same music. */
    static final class Tune {
        final int key, groove;
        final int[] progression;
        final double bpm;
        final int[] melody; // a scale step per eighth note, -1 for a rest

        Tune(boolean calm, long seed) {
            java.util.Random r = new java.util.Random(seed * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
            key = r.nextInt(12) - 5;
            progression = PROGRESSIONS[r.nextInt(PROGRESSIONS.length)];
            groove = r.nextInt(calm ? CALM_GROOVES.length : GROOVES.length);
            bpm = calm ? 64 + r.nextInt(22) : 98 + r.nextInt(28);
            melody = new int[16]; // two bars, repeated with the chords under it
            int step = 2 + r.nextInt(3);
            for (int i = 0; i < melody.length; i++) {
                if (r.nextInt(calm ? 3 : 4) == 0) {
                    melody[i] = -1;
                    continue;
                }
                step = Math.max(0, Math.min(9, step + r.nextInt(5) - 2));
                melody[i] = step;
            }
        }

        /** As above with the director's groove and tempo where it chose them (the rest still from the seed). */
        Tune(boolean calm, long seed, String wanted, int bpmWanted) {
            this(calm, seed, (calm ? CALM_GROOVES : GROOVES), wanted, bpmWanted);
        }

        private Tune(boolean calm, long seed, String[] grooves, String wanted, int bpmWanted) {
            java.util.Random r = new java.util.Random(seed * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
            key = r.nextInt(12) - 5;
            progression = PROGRESSIONS[r.nextInt(PROGRESSIONS.length)];
            int g = java.util.Arrays.asList(grooves).indexOf(wanted == null ? "" : wanted);
            int seeded = r.nextInt(grooves.length);
            groove = g >= 0 ? g : seeded;
            double seededBpm = calm ? 64 + r.nextInt(22) : 98 + r.nextInt(28);
            bpm = bpmWanted > 0 ? bpmWanted : seededBpm;
            melody = new int[16];
            int step = 2 + r.nextInt(3);
            for (int i = 0; i < melody.length; i++) {
                if (r.nextInt(calm ? 3 : 4) == 0) {
                    melody[i] = -1;
                    continue;
                }
                step = Math.max(0, Math.min(9, step + r.nextInt(5) - 2));
                melody[i] = step;
            }
        }

        String name(boolean calm) {
            return (calm ? CALM_GROOVES : GROOVES)[groove];
        }
    }

    /** The pitch of a scale step in the key (0 = the key note around middle C), in Hz. */
    private static double pitch(int key, int step, int octave) {
        int semis = SCALE[Math.floorMod(step, 7)] + 12 * (Math.floorDiv(step, 7) + octave) + key;
        return 261.63 * Math.pow(2, semis / 12.0);
    }

    /** The three notes of the chord on a scale degree, in Hz. */
    private static double[] chord(int key, int degree) {
        return new double[]{pitch(key, degree, 0), pitch(key, degree + 2, 0), pitch(key, degree + 4, 0)};
    }

    /** A plucked string: a bright start that mellows (a few harmonics dying faster than the note). */
    private static double pluck(double f, double t, double decay) {
        return (Math.sin(2 * Math.PI * f * t) + 0.5 * Math.sin(4 * Math.PI * f * t) * Math.exp(-t * 6)
                + 0.25 * Math.sin(6 * Math.PI * f * t) * Math.exp(-t * 12)) * Math.exp(-t * decay);
    }

    /** A bell or marimba: a clean note with an inharmonic shimmer that dies fast. */
    private static double bell(double f, double t) {
        return (Math.sin(2 * Math.PI * f * t) + 0.3 * Math.sin(2 * Math.PI * f * 3.9 * t) * Math.exp(-t * 18)) * Math.exp(-t * 5);
    }

    /** Composes {@code seconds} of music in the mood, interleaved stereo; the same every time for the same seed. */
    public static short[] compose(String mood, double seconds, long seed) {
        return compose(mood, seconds, seed, "", 0);
    }

    /**
     * As above in the groove and tempo a video's director chose ({@link VideoPlan#groove}); a calm groove plays calm.
     * An unknown groove, or 0 beats, is left to the seed.
     */
    public static short[] compose(String mood, double seconds, long seed, String wanted, int bpm) {
        boolean calm = java.util.Arrays.asList(CALM_GROOVES).contains(wanted) || (!java.util.Arrays.asList(GROOVES).contains(wanted) && CALM.equals(mood));
        Tune tune = new Tune(calm, seed, wanted, bpm);
        int n = (int) (seconds * RATE);
        double[] l = new double[n], r = new double[n];
        double beat = 60.0 / tune.bpm, eighth = beat / 2, sixteenth = beat / 4, bar = beat * 4;
        java.util.Random noise = new java.util.Random(seed);
        String groove = tune.name(calm);
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            int barNo = (int) (t / bar);
            double inBar = t - barNo * bar;
            int b = (int) (t / beat);
            double inBeat = t - b * beat;
            int e = (int) (t / eighth);
            double inEighth = t - e * eighth;
            int s16 = (int) (t / sixteenth);
            double in16 = t - s16 * sixteenth;
            int degree = tune.progression[barNo % tune.progression.length];
            double[] ch = chord(tune.key, degree);
            double bassF = ch[0] / 2;
            double hiss = noise.nextDouble() * 2 - 1;
            double left = 0, right = 0;
            // the tune: a note per eighth from the two-bar melody, only from the second time round in calm music
            int m = tune.melody[e % tune.melody.length];
            double lead = m < 0 || (calm && barNo < 2) ? 0 : (calm ? bell(pitch(tune.key, degree + m, 1), inEighth) * 0.18
                    : pluck(pitch(tune.key, degree + m, 1), inEighth, 9) * 0.22);
            switch (groove) {
                case "pads": {
                    double swell = Math.min(1, inBar / 0.8);
                    for (double f : ch) {
                        left += Math.sin(2 * Math.PI * f * t) + 0.3 * Math.sin(4 * Math.PI * f * t);
                        right += Math.sin(2 * Math.PI * f * 1.003 * t) + 0.3 * Math.sin(4 * Math.PI * f * 1.003 * t);
                    }
                    double bs = 0.6 * Math.sin(2 * Math.PI * bassF * t) * Math.exp(-inBar * 0.8);
                    left = 0.16 * swell * left + bs;
                    right = 0.16 * swell * right + bs;
                    break;
                }
                case "piano": {
                    // broken chords, one note an eighth, ringing on
                    double f = ch[new int[]{0, 1, 2, 1}[e % 4]];
                    double p = pluck(f, inEighth, 2.2) * 0.45 + 0.5 * Math.sin(2 * Math.PI * bassF * t) * Math.exp(-inBar * 1.0);
                    left = p;
                    right = p * 0.9;
                    break;
                }
                case "lo-fi": {
                    double kick = b % 2 == 0 ? Math.sin(2 * Math.PI * (45 + 40 * Math.exp(-inBeat * 25)) * inBeat) * Math.exp(-inBeat * 8) : 0;
                    double snare = b % 2 == 1 ? hiss * Math.exp(-inBeat * 18) * 0.25 : 0;
                    double keys = 0;
                    for (double f : ch) {
                        keys += Math.sin(2 * Math.PI * f * t) * (0.6 + 0.4 * Math.sin(2 * Math.PI * 0.5 * t));
                    }
                    double bs = Math.sin(2 * Math.PI * bassF * t) * Math.exp(-inBeat * 2) * 0.5;
                    left = 0.7 * kick + snare + keys * 0.12 + bs + hiss * 0.008;
                    right = 0.7 * kick + snare * 0.8 + keys * 0.1 + bs + hiss * 0.008;
                    break;
                }
                case "afro": {
                    // kick on one and the "and" of two, a rim on three, shaker sixteenths, a syncopated guitar
                    int sb = s16 % 16;
                    double kick = (sb == 0 || sb == 6 || sb == 8) ? Math.sin(2 * Math.PI * (48 + 60 * Math.exp(-in16 * 30)) * in16) * Math.exp(-in16 * 10) : 0;
                    double rim = (sb == 4 || sb == 12) ? Math.sin(2 * Math.PI * 1700 * in16) * Math.exp(-in16 * 70) * 0.3 : 0;
                    double shaker = hiss * Math.exp(-in16 * 55) * (sb % 2 == 1 ? 0.22 : 0.1);
                    boolean hit = sb == 2 || sb == 5 || sb == 7 || sb == 10 || sb == 13 || sb == 15;
                    double gtr = hit ? pluck(ch[sb % 3] * 2, in16, 14) * 0.32 : 0;
                    double bs = (sb == 0 || sb == 3 || sb == 8 || sb == 11) ? Math.sin(2 * Math.PI * bassF * in16) * Math.exp(-in16 * 5) * 0.7 : 0;
                    left = 0.9 * kick + rim + shaker * 0.7 + gtr + bs;
                    right = 0.9 * kick + rim * 0.7 + shaker + gtr * 0.8 + bs;
                    break;
                }
                case "log drum": {
                    // a sliding low drum on the off-beats, a soft shaker, a held chord
                    int sb = s16 % 16;
                    boolean log = sb == 3 || sb == 6 || sb == 10 || sb == 14;
                    double drop = log ? Math.sin(2 * Math.PI * (bassF * 1.4 * Math.exp(-in16 * 3)) * in16) * Math.exp(-in16 * 4) * 0.9 : 0;
                    double kick = sb % 4 == 0 ? Math.sin(2 * Math.PI * (45 + 55 * Math.exp(-in16 * 30)) * in16) * Math.exp(-in16 * 9) : 0;
                    double shaker = hiss * Math.exp(-in16 * 50) * 0.14;
                    double pad = 0;
                    for (double f : ch) {
                        pad += Math.sin(2 * Math.PI * f * t);
                    }
                    left = 0.8 * kick + drop + shaker + pad * 0.07;
                    right = 0.8 * kick + drop + shaker * 0.8 + pad * 0.07;
                    break;
                }
                case "highlife": {
                    // bright guitar running in sixteenths over the chord, a bell on the beat, kick on one and three
                    int sb = s16 % 16;
                    double gtr = pluck(ch[new int[]{0, 2, 1, 2}[sb % 4]] * 2, in16, 11) * 0.3;
                    double bellHit = sb % 4 == 0 ? bell(ch[2] * 4, in16) * 0.15 : 0;
                    double kick = (sb == 0 || sb == 8) ? Math.sin(2 * Math.PI * (50 + 60 * Math.exp(-in16 * 30)) * in16) * Math.exp(-in16 * 9) : 0;
                    double bs = Math.sin(2 * Math.PI * bassF * t) * Math.exp(-inBeat * 3) * 0.6;
                    left = gtr + bellHit * 0.6 + kick * 0.85 + bs;
                    right = gtr * 0.8 + bellHit + kick * 0.85 + bs;
                    break;
                }
                default: { // pop: a kick each beat, a tick off the beat, the chord picked in eighths
                    double kick = Math.sin(2 * Math.PI * (50 + 70 * Math.exp(-inBeat * 30)) * inBeat) * Math.exp(-inBeat * 9);
                    double off = inBeat - beat / 2;
                    double hat = off >= 0 ? hiss * Math.exp(-off * 60) * 0.25 : 0;
                    double bs = Math.sin(2 * Math.PI * bassF * t) * Math.exp(-inBeat * 4) * 0.7;
                    double p = pluck(ch[e % 3] * 2, inEighth, 7) * 0.3;
                    left = 0.9 * kick + bs + p * 0.8 + hat * 0.6;
                    right = 0.9 * kick + bs + p * 0.6 + hat;
                }
            }
            l[i] = left + lead * 0.8;
            r[i] = right + lead;
        }
        return finish(l, r);
    }

    /** Fades in and out and brings the loudest point to a comfortable level, as 16-bit interleaved stereo. */
    static short[] finish(double[] l, double[] r) {
        int n = l.length;
        double peak = 1e-9;
        for (int i = 0; i < n; i++) {
            peak = Math.max(peak, Math.max(Math.abs(l[i]), Math.abs(r[i])));
        }
        double gain = 0.7 / peak;
        int in = (int) (0.3 * RATE), out = Math.min(n, RATE);
        short[] pcm = new short[n * 2];
        for (int i = 0; i < n; i++) {
            double env = Math.min(1, Math.min(i / (double) Math.max(1, in), (n - 1 - i) / (double) Math.max(1, out)));
            pcm[2 * i] = (short) Math.round(Math.max(-1, Math.min(1, l[i] * gain * env)) * 32767);
            pcm[2 * i + 1] = (short) Math.round(Math.max(-1, Math.min(1, r[i] * gain * env)) * 32767);
        }
        return pcm;
    }

    /** The owner's song: its first {@code seconds}, faded, as 44.1 kHz stereo; null when the phone can't read it. */
    static short[] read(File song, double seconds) {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            ex.setDataSource(song.getPath());
            int track = -1;
            MediaFormat in = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    in = f;
                    break;
                }
            }
            if (track < 0) {
                return null;
            }
            ex.selectTrack(track);
            dec = MediaCodec.createDecoderByType(in.getString(MediaFormat.KEY_MIME));
            dec.configure(in, null, null, 0);
            dec.start();
            int rate = in.getInteger(MediaFormat.KEY_SAMPLE_RATE), chans = in.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            List<short[]> parts = new ArrayList<short[]>();
            long got = 0, want = (long) (seconds * rate);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            long deadline = System.currentTimeMillis() + 60_000; // a decoder that stops answering doesn't hold the clip forever
            while (got < want && System.currentTimeMillis() < deadline) {
                if (!inputDone) {
                    int ix = dec.dequeueInputBuffer(10_000);
                    if (ix >= 0) {
                        int size = ex.readSampleData(dec.getInputBuffer(ix), 0);
                        if (size < 0) {
                            dec.queueInputBuffer(ix, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            dec.queueInputBuffer(ix, 0, size, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int ox = dec.dequeueOutputBuffer(info, 10_000);
                if (ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    chans = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    want = (long) (seconds * rate);
                } else if (ox >= 0) {
                    ByteBuffer b = dec.getOutputBuffer(ox);
                    if (b != null && info.size > 0) {
                        b.position(info.offset).limit(info.offset + info.size);
                        short[] s = new short[info.size / 2];
                        b.order(ByteOrder.nativeOrder()).asShortBuffer().get(s);
                        parts.add(s);
                        got += s.length / Math.max(1, chans);
                    }
                    dec.releaseOutputBuffer(ox, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                }
            }
            return got == 0 ? null : resample(parts, chans, rate, seconds);
        } catch (Exception | Error e) {
            return null;
        } finally {
            if (dec != null) {
                try {
                    dec.stop();
                } catch (RuntimeException ignored) {
                    // not started
                }
                dec.release();
            }
            ex.release();
        }
    }

    /** Decoded sound in any rate and channel count, as {@code seconds} of 44.1 kHz stereo (looped if shorter), faded. */
    static short[] resample(List<short[]> parts, int chans, int rate, double seconds) {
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
        int c = Math.max(1, chans), frames = total / c;
        int n = (int) (seconds * RATE);
        double[] l = new double[n], r = new double[n];
        for (int i = 0; i < n && frames > 0; i++) {
            double src = (i * (double) rate / RATE) % frames;
            int a = (int) src, b = (a + 1) % frames;
            double w = src - a;
            l[i] = (all[a * c] * (1 - w) + all[b * c] * w) / 32768.0;
            int rc = c > 1 ? 1 : 0;
            r[i] = (all[a * c + rc] * (1 - w) + all[b * c + rc] * w) / 32768.0;
        }
        return finish(l, r);
    }

    /** What the encoder made: its format and each piece with its timing, ready for the clip's file. */
    static final class Encoded {
        MediaFormat format;
        final List<byte[]> data = new ArrayList<byte[]>();
        final List<Long> times = new ArrayList<Long>();
        final List<Integer> flags = new ArrayList<Integer>();
    }

    /** The sound as AAC; null when this phone can't encode it. */
    static Encoded encode(short[] pcm) {
        MediaCodec enc = null;
        try {
            MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2);
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            f.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            Encoded out = new Encoded();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int pos = 0;
            boolean inputDone = false;
            long deadline = System.currentTimeMillis() + 30_000;
            while (System.currentTimeMillis() < deadline) {
                if (!inputDone) {
                    int ix = enc.dequeueInputBuffer(10_000);
                    if (ix >= 0) {
                        ByteBuffer b = enc.getInputBuffer(ix);
                        b.clear();
                        int shorts = Math.min(b.remaining() / 2, pcm.length - pos);
                        long pts = (long) (pos / 2) * 1_000_000L / RATE;
                        if (shorts <= 0) {
                            enc.queueInputBuffer(ix, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            b.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, pos, shorts);
                            enc.queueInputBuffer(ix, 0, shorts * 2, pts, 0);
                            pos += shorts;
                        }
                    }
                }
                int ox = enc.dequeueOutputBuffer(info, 10_000);
                if (ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    out.format = enc.getOutputFormat();
                } else if (ox >= 0) {
                    ByteBuffer b = enc.getOutputBuffer(ox);
                    boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (!config && info.size > 0 && b != null) {
                        byte[] d = new byte[info.size];
                        b.position(info.offset).limit(info.offset + info.size);
                        b.get(d);
                        out.data.add(d);
                        out.times.add(info.presentationTimeUs);
                        out.flags.add(info.flags & ~MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    }
                    enc.releaseOutputBuffer(ox, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                }
            }
            return out.format == null || out.data.isEmpty() ? null : out;
        } catch (Exception | Error e) {
            return null;
        } finally {
            if (enc != null) {
                try {
                    enc.stop();
                } catch (RuntimeException ignored) {
                    // not started
                }
                enc.release();
            }
        }
    }

    /** The clip's sound for a campaign's choice: composed, the owner's song, or null for none or when it can't be made. */
    static Encoded forClip(String mood, String ownSong, double seconds, long seed) {
        if (NONE.equals(mood)) {
            return null;
        }
        short[] pcm = null;
        if (OWN.equals(mood) && ownSong != null && !ownSong.isEmpty() && new File(ownSong).isFile()) {
            pcm = read(new File(ownSong), seconds);
        }
        if (pcm == null) {
            pcm = compose(CALM.equals(mood) ? CALM : UPBEAT, seconds, seed);
        }
        return encode(pcm);
    }
}
