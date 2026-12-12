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

    // C, G, A minor, F: the four chords most pop songs turn on
    private static final double[][] CHORDS = {
            {261.63, 329.63, 392.00}, {196.00, 246.94, 293.66}, {220.00, 261.63, 329.63}, {174.61, 220.00, 261.63}};

    /** Composes {@code seconds} of music in the mood, interleaved stereo; the same every time for the same seed. */
    public static short[] compose(String mood, double seconds, long seed) {
        int n = (int) (seconds * RATE);
        double[] l = new double[n], r = new double[n];
        boolean calm = CALM.equals(mood);
        double bpm = calm ? 72 : 112, beat = 60.0 / bpm;
        java.util.Random rnd = new java.util.Random(seed);
        int shift = rnd.nextInt(3); // a different start in the progression for some variety
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            int b = (int) (t / beat);
            double inBeat = t - b * beat;
            double[] ch = CHORDS[((b / 2) + shift) % CHORDS.length];
            double bass = ch[0] / 2;
            if (calm) {
                // soft pads, the chord held, slightly apart left and right; a quiet bass each bar
                double inChord = t - (b / 2) * 2 * beat, swell = Math.min(1, inChord / 0.6);
                double pl = 0, pr = 0;
                for (double f : ch) {
                    pl += Math.sin(2 * Math.PI * f * t) + 0.3 * Math.sin(2 * Math.PI * f * 2 * t);
                    pr += Math.sin(2 * Math.PI * f * 1.003 * t) + 0.3 * Math.sin(2 * Math.PI * f * 2.006 * t);
                }
                double bs = 0.6 * Math.sin(2 * Math.PI * bass * t) * Math.exp(-inChord * 1.2);
                l[i] = 0.18 * swell * pl + bs;
                r[i] = 0.18 * swell * pr + bs;
                continue;
            }
            // upbeat: a kick on each beat, a tick off the beat, the bass on the beat, the chord picked in eighths
            double kick = Math.sin(2 * Math.PI * (50 + 70 * Math.exp(-inBeat * 30)) * inBeat) * Math.exp(-inBeat * 9);
            double off = inBeat - beat / 2;
            double hat = off >= 0 ? (rnd.nextDouble() * 2 - 1) * Math.exp(-off * 60) * 0.25 : 0;
            double bs = Math.sin(2 * Math.PI * bass * t) * Math.exp(-inBeat * 4) * 0.7;
            int eighth = (int) (t / (beat / 2));
            double inEighth = t - eighth * beat / 2;
            double f = ch[eighth % 3] * 2;
            double pluck = (Math.sin(2 * Math.PI * f * t) + 0.4 * Math.sin(2 * Math.PI * 2 * f * t)) * Math.exp(-inEighth * 7) * 0.35;
            double s = 0.9 * kick + bs;
            l[i] = s + pluck * 0.8 + hat * 0.6;
            r[i] = s + pluck * 0.6 + hat;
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
