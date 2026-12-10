package ai.ibiko.social.campaign;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.Surface;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Makes a short upright video (MP4, no sound) from a post's pictures: each one held for a few seconds with a slow
 * zoom, fading into the next, with the post's headline across the bottom and music under it ({@link ClipMusic}).
 * Made on the phone, with nothing to pay.
 */
public final class ClipMaker {
    public static final int WIDTH = 720, HEIGHT = 1280, FPS = 30;
    /** How long each picture is shown, and how much of that is the fade into the next. */
    static final int HOLD_MS = 2800, FADE_MS = 500;
    /** The most pictures in one clip (about 11 seconds). */
    static final int MOST_PICTURES = 4;
    /** How far a picture zooms in while it is shown. */
    static final float ZOOM = 0.08f;

    private ClipMaker() {
    }

    /** Equal lengths for this many pictures (at most {@link #MOST_PICTURES}). */
    static int[] even(int pictures) {
        int[] ms = new int[Math.min(Math.max(pictures, 0), MOST_PICTURES)];
        java.util.Arrays.fill(ms, HOLD_MS);
        return ms;
    }

    /** The frames a clip of this many pictures has. */
    static int frames(int pictures) {
        return frames(even(pictures));
    }

    /** The frames a clip of slides this long (milliseconds each) has. */
    static int frames(int[] ms) {
        long total = 0;
        for (int m : ms) {
            total += m;
        }
        return (int) (total * FPS / 1000);
    }

    /** Which picture frame f shows, how far into it (0..1), and how much of the next shows over it (0..1). */
    static float[] at(int f, int pictures) {
        return at(f, even(Math.max(pictures, 1)));
    }

    /** As above, for slides of these lengths. */
    static float[] at(int f, int[] ms) {
        long t = (long) f * 1000 / FPS, start = 0;
        int i = 0;
        while (i < ms.length - 1 && t >= start + ms[i]) {
            start += ms[i];
            i++;
        }
        long len = ms[i], in = t - start;
        float fade = i < ms.length - 1 && in > len - FADE_MS ? (in - (len - FADE_MS)) / (float) FADE_MS : 0f;
        return new float[] {i, Math.min(1f, in / (float) len), Math.min(1f, fade)};
    }

    /** The zoom a picture has this far into its time on screen. */
    static float zoom(float into) {
        return 1f + ZOOM * into;
    }

    /** The stills among these files (videos can't be made into a clip), at most {@link #MOST_PICTURES}. */
    static List<File> stills(List<File> files) {
        List<File> out = new ArrayList<File>();
        for (File f : files) {
            if (f != null && f.isFile() && !CampaignMedia.moving(f.getPath()) && out.size() < MOST_PICTURES) {
                out.add(f);
            }
        }
        return out;
    }

    /** As below, with no music. */
    public static File make(List<File> files, String headline, File out) {
        return make(files, headline, out, null);
    }

    /** The clip's length in seconds for this many pictures. */
    static double seconds(int pictures) {
        return frames(pictures) / (double) FPS;
    }

    /**
     * Makes the clip at {@code out}, with {@code music} under it when given (it is left silent when the music can't be
     * made); null when there are no stills or this phone couldn't make it.
     */
    public static File make(List<File> files, String headline, File out, ClipMusic.Encoded music) {
        int n = stills(files).size();
        String[] captions = new String[n];
        java.util.Arrays.fill(captions, headline == null ? "" : headline);
        return render(files, captions, even(n), false, out, music);
    }

    /** The clip's length in seconds for slides this long. */
    static double seconds(int[] ms) {
        return frames(ms) / (double) FPS;
    }

    /**
     * An explainer: one slide for each line, shown as long as its line is spoken ({@code ms}), the line as a large
     * caption with the slide's place in the run, over the post's pictures in turn; {@code sound} the voice and music.
     */
    public static File explainer(List<File> files, List<String> lines, int[] ms, File out, ClipMusic.Encoded sound) {
        return render(files, lines.toArray(new String[0]), ms, true, out, sound);
    }

    private static File render(List<File> files, String[] captions, int[] ms, boolean explain, File out, ClipMusic.Encoded music) {
        List<File> stills = stills(files);
        if (stills.isEmpty()) {
            return null;
        }
        List<Bitmap> pics = new ArrayList<Bitmap>();
        for (File f : stills) {
            Bitmap b = load(f);
            if (b != null) {
                pics.add(b);
            }
        }
        if (pics.isEmpty()) {
            return null;
        }
        File part = new File(out.getPath() + ".part");
        out.getParentFile().mkdirs();
        MediaCodec codec = null;
        MediaMuxer muxer = null;
        Surface surface = null;
        boolean ok = false;
        try {
            MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT);
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000);
            fmt.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
            fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            fmt.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface = codec.createInputSurface();
            codec.start();
            muxer = new MediaMuxer(part.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            Drain d = new Drain(codec, muxer, music);
            int total = frames(ms);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            for (int f = 0; f < total; f++) {
                Canvas cv = surface.lockHardwareCanvas();
                try {
                    frame(cv, pics, f, ms, captions, explain, p);
                } finally {
                    surface.unlockCanvasAndPost(cv);
                }
                d.drain(false);
            }
            codec.signalEndOfInputStream();
            d.drain(true);
            ok = d.written > 0;
        } catch (Exception | Error e) {
            ok = false;
        } finally {
            try {
                if (codec != null) {
                    codec.stop();
                }
            } catch (RuntimeException ignored) {
                // already stopped
            }
            if (codec != null) {
                codec.release();
            }
            if (surface != null) {
                surface.release();
            }
            try {
                if (muxer != null) {
                    muxer.stop();
                }
            } catch (RuntimeException e) {
                ok = false; // nothing was written
            }
            if (muxer != null) {
                muxer.release();
            }
            for (Bitmap b : pics) {
                b.recycle();
            }
        }
        if (ok && part.length() > 0 && (!out.exists() || out.delete()) && part.renameTo(out)) {
            return out;
        }
        part.delete();
        return null;
    }

    private static void frame(Canvas cv, List<Bitmap> pics, int f, int[] ms, String[] captions, boolean explain, Paint p) {
        float[] a = at(f, ms);
        int i = (int) a[0];
        Bitmap now = pics.get(i % pics.size()), next = pics.get((i + 1) % pics.size());
        cv.drawColor(Color.BLACK);
        p.setAlpha(255);
        draw(cv, now, zoom(a[1]), p);
        if (a[2] > 0f && i + 1 < ms.length && next != now) {
            p.setAlpha(Math.round(255 * a[2]));
            draw(cv, next, zoom(0f), p);
            p.setAlpha(255);
        }
        String text = i < captions.length && captions[i] != null ? captions[i].trim() : "";
        if (explain) {
            slide(cv, text, i, ms.length, a[1]);
        } else if (!text.isEmpty()) {
            caption(cv, text);
        }
    }

    /** An explainer slide's words: large, on a dark panel low on the frame, with dots for where it is in the run. */
    private static void slide(Canvas cv, String text, int i, int n, float into) {
        Paint shade = new Paint();
        shade.setShader(new android.graphics.LinearGradient(0, HEIGHT * 0.45f, 0, HEIGHT, 0x00000000, 0xE6000000,
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, HEIGHT * 0.45f, WIDTH, HEIGHT, shade);
        if (!text.isEmpty()) {
            TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(Color.WHITE);
            tp.setTextSize(i == 0 ? 64f : 50f);
            tp.setFakeBoldText(i == 0);
            tp.setShadowLayer(6f, 0, 2f, 0xAA000000);
            StaticLayout l = StaticLayout.Builder.obtain(text, 0, text.length(), tp, WIDTH - 96)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(6).setEllipsize(android.text.TextUtils.TruncateAt.END)
                    .setLineSpacing(6f, 1f).build();
            float top = HEIGHT - 190 - l.getHeight();
            cv.save();
            cv.translate(48, top);
            l.draw(cv);
            cv.restore();
        }
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        float gap = 26, x0 = WIDTH / 2f - gap * (n - 1) / 2f;
        for (int k = 0; k < n; k++) {
            dot.setColor(k == i ? Color.WHITE : 0x66FFFFFF);
            cv.drawCircle(x0 + k * gap, HEIGHT - 110, k == i ? 8 : 6, dot);
        }
        Paint bar = new Paint();
        bar.setColor(0xCCFFFFFF);
        cv.drawRect(0, HEIGHT - 8, WIDTH * ((i + into) / Math.max(1, n)), HEIGHT, bar);
    }

    /** The picture across the frame's width, centred, a soft copy filling the space above and below it. */
    private static void draw(Canvas cv, Bitmap b, float zoom, Paint p) {
        float fill = Math.max(WIDTH / (float) b.getWidth(), HEIGHT / (float) b.getHeight());
        int alpha = p.getAlpha();
        p.setAlpha(Math.round(alpha * 0.35f)); // the background: the same picture, filling, dimmed
        cv.drawBitmap(b, null, centred(b, fill), p);
        p.setAlpha(alpha);
        float fit = Math.min(WIDTH / (float) b.getWidth(), HEIGHT / (float) b.getHeight()) * zoom;
        cv.drawBitmap(b, null, centred(b, fit), p);
    }

    private static RectF centred(Bitmap b, float scale) {
        float w = b.getWidth() * scale, h = b.getHeight() * scale;
        return new RectF((WIDTH - w) / 2f, (HEIGHT - h) / 2f, (WIDTH + w) / 2f, (HEIGHT + h) / 2f);
    }

    private static void caption(Canvas cv, String text) {
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.WHITE);
        tp.setTextSize(54f);
        tp.setFakeBoldText(true);
        int width = WIDTH - 96;
        StaticLayout l = StaticLayout.Builder.obtain(text, 0, text.length(), tp, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3).setEllipsize(android.text.TextUtils.TruncateAt.END).build();
        float top = HEIGHT - 200 - l.getHeight();
        Paint band = new Paint();
        band.setColor(0x99000000);
        cv.drawRoundRect(new RectF(24, top - 28, WIDTH - 24, top + l.getHeight() + 28), 28, 28, band);
        cv.save();
        cv.translate(48, top);
        l.draw(cv);
        cv.restore();
    }

    /** The picture, read no bigger than about twice the clip's size. */
    private static Bitmap load(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        while (o.outWidth / (sample * 2) >= WIDTH && o.outHeight / (sample * 2) >= WIDTH) {
            sample *= 2;
        }
        BitmapFactory.Options r = new BitmapFactory.Options();
        r.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), r);
    }

    /** Moves what the encoder made into the file, each frame timed by its place (the canvas can't set times). */
    private static final class Drain {
        final MediaCodec codec;
        final MediaMuxer muxer;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        final ClipMusic.Encoded music;
        int track = -1;
        int written;

        Drain(MediaCodec codec, MediaMuxer muxer, ClipMusic.Encoded music) {
            this.codec = codec;
            this.muxer = muxer;
            this.music = music;
        }

        /** Both tracks are added before the file starts; the music, all made already, goes in first. */
        private void start() {
            track = muxer.addTrack(codec.getOutputFormat());
            int sound = -1;
            if (music != null && music.format != null) {
                try {
                    sound = muxer.addTrack(music.format);
                } catch (RuntimeException e) {
                    sound = -1; // the clip goes without it
                }
            }
            muxer.start();
            if (sound >= 0) {
                MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
                for (int i = 0; i < music.data.size(); i++) {
                    byte[] d = music.data.get(i);
                    bi.set(0, d.length, music.times.get(i), music.flags.get(i));
                    muxer.writeSampleData(sound, ByteBuffer.wrap(d), bi);
                }
            }
        }

        void drain(boolean end) {
            long waitUntil = System.currentTimeMillis() + (end ? 10_000 : 0);
            while (true) {
                int ix = codec.dequeueOutputBuffer(info, end ? 10_000 : 0);
                if (ix == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!end || System.currentTimeMillis() > waitUntil) {
                        return;
                    }
                } else if (ix == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    start();
                } else if (ix >= 0) {
                    ByteBuffer buf = codec.getOutputBuffer(ix);
                    boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (!config && info.size > 0 && buf != null && track >= 0) {
                        info.presentationTimeUs = (long) written * 1_000_000L / FPS;
                        buf.position(info.offset).limit(info.offset + info.size);
                        muxer.writeSampleData(track, buf, info);
                        written++;
                    }
                    codec.releaseOutputBuffer(ix, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        return;
                    }
                }
            }
        }
    }
}
