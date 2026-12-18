package ai.ibiko.social.campaign;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Surface;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders a {@link VideoPlan} to an MP4 at its format's size: each scene's picture moved by its camera (push in, pull
 * out, pan, rise, drift), the next scene coming in by its transition, Ibiko's own words animated over it, the voice
 * line as a subtitle, and the end card with the brand, the call to act and the contacts, set exactly. The sound (the
 * narrator over music, ducked) is made first and muxed in with {@link ClipMaker}'s encoder drain. A scene without a
 * picture gets a designed, moving scene in the brand's colours (rays, bubbles, bands, rings or dots), and a product cut
 * out of its photo floats over one. Everything is drawn on the phone: no video service is needed. Not the main thread.
 */
public final class VideoStudio {
    private VideoStudio() {
    }

    /** What the end card shows. */
    public static final class Card {
        public String brand = "", phone = "", site = "";
        /** The business's logo (a picture file), or null: its initials stand in. */
        public File logo;
        /** {deep, main, accent, call to act} as #rrggbb. */
        public String[] colours = {"#101820", "#1f6feb", "#f5b700", "#f5b700"};
        /** True when the owner set the background colour, or the brand's own colours: a director's colours don't replace them. */
        public boolean ownGround, ownColours;

        public static Card of(Campaign.Brief b) {
            Card c = new Card();
            c.brand = b.business == null ? "" : b.business.trim();
            c.phone = AdPoster.phone(b.whatsapp);
            c.site = ""; // the phone number only: no web address on the picture
            c.colours = AdPoster.palette(b);
            c.ownGround = !AdPoster.ground(b).isEmpty();
            c.ownColours = !AdPoster.brandColours(b.colours).isEmpty();
            return c;
        }

        /** As {@link #of(Campaign.Brief)} with the business's logo when one was added. */
        public static Card of(Context ctx, Campaign camp) {
            Card c = of(camp.brief);
            c.logo = CampaignArt.logo(ctx, camp);
            return c;
        }
    }

    /**
     * The video with its sound: the voice reads each scene's line from the scene's start (scenes lengthened to fit
     * their line), music under it in the plan's mood. Without a voice on the phone it goes with music alone.
     */
    public static File make(Context c, VideoPlan plan, List<File> pictures, Card card, File voiceDir, File out) {
        return make(c, plan, pictures, card, voiceDir, out, plan.mood, null, System.nanoTime());
    }

    /**
     * As above with the music chosen: a {@link ClipMusic} mood, the owner's song for {@link ClipMusic#OWN}, none for
     * {@link ClipMusic#NONE}. No voice when {@code voiceDir} is null: the lines show as subtitles only.
     */
    public static File make(Context c, VideoPlan plan, List<File> pictures, Card card, File voiceDir, File out,
            String music, String song, long seed) {
        return make(c, plan, pictures, null, card, voiceDir, out, music, song, seed);
    }

    /** As above with each scene's AI clip where there is one ({@link #animate}). */
    public static File make(Context c, VideoPlan plan, List<File> pictures, List<File> clips, Card card, File voiceDir, File out,
            String music, String song, long seed) {
        List<String> lines = new ArrayList<String>();
        boolean any = false;
        for (VideoPlan.Scene s : plan.scenes) {
            lines.add(s.voice);
            any |= !s.voice.isEmpty();
        }
        List<short[]> voices = any && voiceDir != null ? ClipVoice.speak(c, lines, voiceDir) : null;
        if (voices != null) {
            int[] spoken = new int[voices.size()];
            for (int i = 0; i < spoken.length; i++) {
                spoken[i] = lines.get(i).isEmpty() ? 0 : ClipVoice.ms(voices.get(i));
            }
            plan.fit(spoken);
        }
        double seconds = plan.seconds();
        short[] bed = null;
        if (ClipMusic.OWN.equals(music) && song != null && !song.isEmpty() && new File(song).isFile()) {
            bed = ClipMusic.read(new File(song), seconds);
        }
        if (bed == null && !ClipMusic.NONE.equals(music)) {
            bed = ToneMusic.render(c, plan.sound, seconds); // the model's Tone.js song, rendered on the phone
        }
        if (bed == null && !ClipMusic.NONE.equals(music)) {
            MusicScore score = MusicScore.of(ai.ibiko.brain.MiniJson.parse(plan.sound.isEmpty() ? "{}" : plan.sound));
            if (score != null) { // the music the model composed for this video, played as written
                bed = score.play(seconds, seed);
            }
        }
        if (bed == null && !ClipMusic.NONE.equals(music)) {
            // no score from the model: the director's groove, unless the owner asked for calm music and it chose a lively one
            String groove = ClipMusic.CALM.equals(music) && java.util.Arrays.asList(ClipMusic.GROOVES).contains(plan.groove) ? "" : plan.groove;
            bed = ClipMusic.compose(ClipMusic.CALM.equals(music) ? ClipMusic.CALM : ClipMusic.UPBEAT, seconds, seed, groove,
                    groove.isEmpty() ? 0 : plan.tempo);
        }
        if (bed == null) {
            bed = new short[(int) (seconds * ClipMusic.RATE) * 2];
        }
        ClipMusic.Encoded sound = voices == null && ClipMusic.NONE.equals(music) ? null
                : ClipMusic.encode(voices == null ? bed : ClipVoice.mix(bed, voices, plan.lengths()));
        File prepDir = new File(c.getCacheDir(), "clip-prep-" + System.nanoTime());
        try {
            return render(plan, pictures, ClipPrep.ready(c, plan, clips, prepDir), card, sound, out);
        } finally {
            File[] left = prepDir.listFiles();
            for (int i = 0; left != null && i < left.length; i++) {
                left[i].delete();
            }
            prepDir.delete();
        }
    }

    /**
     * Each scene's picture animated by an AI video model the owner has a key for (kept in {@code dir}, named by the
     * picture and the camera, so it is made once). A scene whose clip couldn't be made keeps its camera move; the
     * end card is Ibiko's own. {@code why} gets the first reason one failed. Slow: minutes per scene.
     */
    public static List<File> animate(Context c, VideoPlan plan, List<File> pictures, File dir, String name, StringBuilder why) {
        List<File> out = new ArrayList<File>();
        List<ai.ibiko.llm.VideoMaker.Source> sources = ai.ibiko.llm.VideoMaker.sources(new ai.ibiko.llm.ProviderStore(c));
        boolean tall = plan.height >= plan.width;
        for (int i = 0; i < plan.scenes.size(); i++) {
            VideoPlan.Scene s = plan.scenes.get(i);
            File pic = pictures != null && i < pictures.size() ? pictures.get(i) : null;
            if (s.endCard || pic == null || !pic.isFile() || sources.isEmpty()) {
                out.add(null);
                continue;
            }
            File kept = new File(dir, name + "-clip-" + Integer.toHexString((pic.getName() + s.camera + tall).hashCode()) + ".mp4");
            if (!kept.isFile()) {
                byte[] jpeg = sized(pic, tall);
                ai.ibiko.llm.VideoMaker.Result r = jpeg == null ? null : ai.ibiko.llm.VideoMaker.animate(sources, jpeg,
                        ai.ibiko.llm.VideoMaker.prompt(s.picture.startsWith(VideoPlan.OWN) ? "" : s.picture, s.camera, plan.style),
                        s.seconds, tall, kept, ai.ibiko.llm.VideoMaker.WEB, 8 * 60_000L);
                if ((r == null || r.file == null) && why != null && why.length() == 0) {
                    why.append(r == null ? "a picture couldn't be read" : r.error);
                }
            }
            out.add(kept.isFile() ? kept : null);
        }
        if (sources.isEmpty() && why != null && why.length() == 0) {
            why.append("no video model is set up: add an OpenAI or Google Gemini key in AI providers");
        }
        return out;
    }

    /** The picture cut to fill 720×1280 (tall) or 1280×720, as JPEG: the size the video models start from. */
    static byte[] sized(File pic, boolean tall) {
        Bitmap b = ClipMaker.load(pic);
        if (b == null) {
            return null;
        }
        int w = tall ? 720 : 1280, h = tall ? 1280 : 720;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        float k = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
        float bw = b.getWidth() * k, bh = b.getHeight() * k;
        cv.drawBitmap(b, null, new RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        out.compress(Bitmap.CompressFormat.JPEG, 90, o);
        b.recycle();
        out.recycle();
        return o.toByteArray();
    }

    /** The video alone; null when it couldn't be made. */
    public static File render(VideoPlan plan, List<File> pictures, Card card, ClipMusic.Encoded sound, File out) {
        return render(plan, pictures, null, card, sound, out);
    }

    /** As above with each scene's moving clip from an AI video model, where there is one (else its picture moves). */
    public static File render(VideoPlan plan, List<File> pictures, List<File> clips, Card card, ClipMusic.Encoded sound, File out) {
        int w = plan.width, h = plan.height, n = plan.scenes.size();
        List<Bitmap> pics = new ArrayList<Bitmap>();
        for (int i = 0; i < n; i++) {
            File f = pictures != null && i < pictures.size() ? pictures.get(i) : null;
            pics.add(f != null && f.isFile() ? ClipMaker.load(f) : null);
        }
        if (n > 0 && pics.get(n - 1) == null) { // the end card sits over the last scene's picture, softened
            for (int i = n - 2; i >= 0; i--) {
                if (pics.get(i) != null) {
                    pics.set(n - 1, pics.get(i));
                    break;
                }
            }
        }
        File part = new File(out.getPath() + ".part");
        out.getParentFile().mkdirs();
        MediaCodec codec = null;
        MediaMuxer muxer = null;
        Surface surface = null;
        Painter p = null;
        boolean ok = false;
        try {
            MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(4_000_000, w * h * 5));
            fmt.setInteger(MediaFormat.KEY_FRAME_RATE, plan.fps);
            fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            fmt.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface = codec.createInputSurface();
            codec.start();
            muxer = new MediaMuxer(part.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            ClipMaker.Drain d = new ClipMaker.Drain(codec, muxer, sound);
            p = new Painter(plan, pics, card);
            for (int i = 0; clips != null && i < clips.size() && i < n; i++) {
                File f = clips.get(i);
                p.clips[i] = f != null && f.isFile() ? Clip.open(f) : null;
            }
            boolean watched = LiveMaking.current() != null;
            float look = Math.min(1f, 360f / Math.max(w, h)); // the live frame: small, for the screen to show
            for (int f = 0, total = plan.frames(); f < total; f++) {
                Canvas cv = surface.lockHardwareCanvas();
                try {
                    p.frame(cv, f);
                } finally {
                    surface.unlockCanvasAndPost(cv);
                }
                d.drain(false);
                if (watched && f % 6 == 0) { // the video as it builds, for the screen
                    int k = (int) plan.at(f)[0];
                    LiveMaking.stage(plan.scenes.get(k).endCard ? "Building the end card"
                            : "Building scene " + (k + 1) + " of " + n);
                    LiveMaking.progress(0.2f, 0.98f, f / (float) total);
                    try {
                        Bitmap shot = Bitmap.createBitmap(Math.max(1, Math.round(w * look)), Math.max(1, Math.round(h * look)),
                                Bitmap.Config.ARGB_8888);
                        Canvas pc = new Canvas(shot);
                        pc.scale(look, look);
                        p.frame(pc, f);
                        LiveMaking.preview(shot);
                    } catch (RuntimeException | OutOfMemoryError skipped) {
                        // the screen keeps the last frame it had
                    }
                }
            }
            LiveMaking.stage("Saving the video");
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
                ok = false;
            }
            if (muxer != null) {
                muxer.release();
            }
            if (p != null) {
                for (Clip k : p.clips) {
                    if (k != null) {
                        k.close();
                    }
                }
            }
            java.util.Set<Bitmap> done = new java.util.HashSet<Bitmap>();
            for (Bitmap b : pics) {
                if (b != null && done.add(b)) {
                    b.recycle();
                }
            }
        }
        if (ok && part.length() > 0 && (!out.exists() || out.delete()) && part.renameTo(out)) {
            return out;
        }
        part.delete();
        return null;
    }

    /** A scene's moving clip, read a few frames at a time as the video is drawn. */
    static final class Clip {
        static final int CHUNK = 12;
        final android.media.MediaMetadataRetriever r;
        final int count;
        final float fps;
        int start = -1;
        List<Bitmap> chunk = new ArrayList<Bitmap>();

        private Clip(android.media.MediaMetadataRetriever r, int count, float fps) {
            this.r = r;
            this.count = count;
            this.fps = fps;
        }

        static Clip open(File f) {
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try {
                r.setDataSource(f.getPath());
                int count = Integer.parseInt(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT));
                long ms = Long.parseLong(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));
                if (count <= 0 || ms <= 0) {
                    r.release();
                    return null;
                }
                return new Clip(r, count, count * 1000f / ms);
            } catch (RuntimeException | java.io.IOException e) {
                try {
                    r.release();
                } catch (java.io.IOException | RuntimeException ignored) {
                    // nothing more to do
                }
                return null;
            }
        }

        /** The clip's frame {@code seconds} in (its last frame once it has run out); null when it can't be read. */
        Bitmap at(float seconds) {
            int i = Math.max(0, Math.min(count - 1, (int) (seconds * fps)));
            if (start < 0 || i < start || i >= start + chunk.size()) {
                for (Bitmap b : chunk) {
                    b.recycle();
                }
                chunk = new ArrayList<Bitmap>();
                try {
                    android.media.MediaMetadataRetriever.BitmapParams bp = new android.media.MediaMetadataRetriever.BitmapParams();
                    bp.setPreferredConfig(Bitmap.Config.RGB_565);
                    chunk = r.getFramesAtIndex(i, Math.min(CHUNK, count - i), bp);
                    start = i;
                } catch (RuntimeException e) {
                    start = -1;
                    return null;
                }
            }
            int k = i - start;
            return k >= 0 && k < chunk.size() ? chunk.get(k) : null;
        }

        void close() {
            for (Bitmap b : chunk) {
                b.recycle();
            }
            chunk.clear();
            try {
                r.release();
            } catch (java.io.IOException | RuntimeException ignored) {
                // nothing more to do
            }
        }
    }

    /** The designed scenes a video can have where there is no photo: all drawn on the phone, free. */
    static final String[] GROUNDS = {"rays", "bubbles", "bands", "rings", "dots"};

    /** Scene k's designed scene: they take turns, starting from one picked by the scene's length, so videos differ. */
    static String ground(int k, float seconds) {
        int start = Math.abs(Math.round(seconds * 10)) % GROUNDS.length;
        return GROUNDS[(start + k) % GROUNDS.length];
    }

    /** True when a picture is a cut-out: its corners are see-through (the background was taken away). */
    static boolean cutOut(Bitmap b) {
        if (b == null || !b.hasAlpha() || b.getWidth() < 4 || b.getHeight() < 4) {
            return false;
        }
        int x = b.getWidth() - 1, y = b.getHeight() - 1;
        return Color.alpha(b.getPixel(0, 0)) < 16 && Color.alpha(b.getPixel(x, 0)) < 16
                && Color.alpha(b.getPixel(0, y)) < 16 && Color.alpha(b.getPixel(x, y)) < 16;
    }

    /**
     * A logo that is missing, clear or plain white. The initials stand in: a blank file must not become an empty white
     * tile on every video.
     */
    static boolean blankMark(Bitmap b) {
        if (b == null || b.getWidth() < 2 || b.getHeight() < 2) {
            return true;
        }
        int w = b.getWidth(), h = b.getHeight(), n = 0, blank = 0;
        for (int y = 0; y < 6; y++) {
            for (int x = 0; x < 6; x++) {
                int px = b.getPixel((int) ((x + 0.5f) * (w - 1) / 6f), (int) ((y + 0.5f) * (h - 1) / 6f));
                n++;
                int a = Color.alpha(px), r = Color.red(px), g = Color.green(px), bl = Color.blue(px);
                if (a < 32 || (r > 242 && g > 242 && bl > 242)) {
                    blank++;
                }
            }
        }
        return blank * 10 >= n * 9;
    }
    private static final class Painter {
        final VideoPlan plan;
        final List<Bitmap> pics;
        final Card card;
        final int w, h;
        final float u; // one unit: the short side over 1080
        final int deep, main, accent, cta;
        final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint head = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final Bitmap logo;
        final Clip[] clips;

        Painter(VideoPlan plan, List<Bitmap> pics, Card card) {
            this.plan = plan;
            this.pics = pics;
            this.card = card;
            this.clips = new Clip[plan.scenes.size()];
            w = plan.width;
            h = plan.height;
            u = Math.min(w, h) / 1080f;
            int d = colour(card.colours[0], 0xFF101820), m = colour(card.colours[1], 0xFF1F6FEB), a = colour(card.colours[2], 0xFFF5B700);
            int c = colour(card.colours.length > 3 ? card.colours[3] : card.colours[2], a);
            if (plan.colours.size() == 3) { // the director's colours, where the owner hasn't set their own
                if (!card.ownGround) {
                    d = colour(plan.colours.get(0), d);
                }
                if (!card.ownColours) {
                    m = colour(plan.colours.get(1), m);
                    a = colour(plan.colours.get(2), a);
                    c = a;
                }
            }
            deep = d;
            main = m;
            accent = a;
            cta = c;
            head.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
            head.setColor(Color.WHITE);
            head.setShadowLayer(14 * u, 0, 4 * u, 0x99000000);
            small.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            small.setColor(Color.WHITE);
            Bitmap l = null;
            if (card.logo != null && card.logo.isFile()) {
                l = android.graphics.BitmapFactory.decodeFile(card.logo.getPath());
            }
            if (blankMark(l)) {
                if (l != null) {
                    l.recycle();
                }
                l = null;
            }
            logo = l;
        }

        void frame(Canvas cv, int f) {
            float[] a = plan.at(f);
            int i = (int) a[0];
            VideoPlan.Scene s = plan.scenes.get(i);
            cv.drawColor(deep);
            scene(cv, i, a[2], 1f, 0, 1f);
            if (a[3] > 0 && i + 1 < plan.scenes.size()) {
                float e = a[3] * a[3] * (3 - 2 * a[3]);
                String tr = s.transition;
                if ("slide".equals(tr)) {
                    scene(cv, i + 1, 0, 1f, (1 - e) * w, 1f);
                } else if ("zoom".equals(tr)) {
                    scene(cv, i + 1, 0, e, 0, 1.35f - 0.35f * e);
                } else {
                    scene(cv, i + 1, 0, e, 0, 1f);
                }
            }
            float out = a[3] > 0 ? 1 - a[3] : 1; // the words leave as the next scene comes in
            boolean cover = i == 0 && !opensOnPicture() && (logo != null || !card.brand.isEmpty());
            if (s.endCard) {
                endCard(cv, a[1], out);
            } else {
                float tw = cover ? Math.max(0, a[1] - VideoPlan.STING - 0.2f) : a[1]; // the words wait for the sting to clear
                if ("steps".equals(s.layout) || "benefits".equals(s.layout)) {
                    list(cv, s, tw, out);
                } else {
                    words(cv, s, tw, out);
                    if ("price".equals(s.layout)) {
                        priceTag(cv, s.price, tw, out);
                    }
                }
                subtitle(cv, s.voice, tw, out);
                if (wordsOn(s) || !opensOnPicture()) {
                    badge(cv, i == 0 && cover ? Math.max(0, Math.min(1, (a[1] - VideoPlan.STING) / 0.4f)) : 1);
                }
            }
            if (cover && a[1] < VideoPlan.STING + 0.4f) {
                sting(cv, a[1]);
            }
        }

        /** The first scene has its own picture, so the video opens on that post and not a shared brand card. */
        boolean opensOnPicture() {
            return !pics.isEmpty() && pics.get(0) != null;
        }

        /** Words Ibiko would paint over the picture. A poster that already says them needs no shade and no second badge. */
        static boolean wordsOn(VideoPlan.Scene s) {
            return s != null && (!s.text.isEmpty() || !s.voice.isEmpty() || !s.price.isEmpty() || !s.items.isEmpty());
        }

        /** The brand's mark: its logo on a white tile, else its initials in a ring; centred at (cx, cy), {@code r} across half. */
        void mark(Canvas cv, float cx, float cy, float r, int alpha) {
            if (logo != null) {
                fill.setColor(Color.WHITE);
                fill.setAlpha(alpha);
                cv.drawRoundRect(new RectF(cx - r, cy - r, cx + r, cy + r), r * 0.28f, r * 0.28f, fill);
                float in = r * 0.8f, k = Math.min(2 * in / logo.getWidth(), 2 * in / logo.getHeight());
                float lw = logo.getWidth() * k, lh = logo.getHeight() * k;
                bmp.setAlpha(alpha);
                cv.drawBitmap(logo, null, new RectF(cx - lw / 2, cy - lh / 2, cx + lw / 2, cy + lh / 2), bmp);
                bmp.setAlpha(255);
                return;
            }
            fill.setColor(main);
            fill.setAlpha(alpha);
            cv.drawCircle(cx, cy, r, fill);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(6 * u * r / (92 * u));
            fill.setColor(accent);
            fill.setAlpha(alpha);
            cv.drawCircle(cx, cy, r + 10 * u * r / (92 * u), fill);
            fill.setStyle(Paint.Style.FILL);
            head.setTextSize(70 * u * r / (92 * u));
            head.setTextAlign(Paint.Align.CENTER);
            head.setAlpha(alpha);
            cv.drawText(AdPoster.initials(card.brand), cx, cy + 25 * u * r / (92 * u), head);
            head.setTextAlign(Paint.Align.LEFT);
            head.setAlpha(255);
        }

        /** The brand's mark in the top corner of every scene. */
        void badge(Canvas cv, float in) {
            if (in <= 0 || (logo == null && card.brand.isEmpty())) {
                return;
            }
            float r = 44 * u;
            mark(cv, pad() + r, pad() + r, r, Math.round(255 * 0.92f * in));
        }

        /** The opening: the brand's colour with its mark, clearing to the first scene. */
        void sting(Canvas cv, float t) {
            if (logo == null && card.brand.isEmpty()) {
                return;
            }
            float gone = Math.max(0, Math.min(1, (t - VideoPlan.STING) / 0.4f));
            int alpha = Math.round(255 * (1 - gone));
            fill.setColor(deep);
            fill.setAlpha(alpha);
            cv.drawRect(0, 0, w, h, fill);
            float pop = VideoPlan.textIn(t + 0.35f);
            mark(cv, w / 2f, h / 2f - 40 * u, 110 * u * (0.6f + 0.4f * pop), alpha);
            if (!card.brand.isEmpty()) {
                small.setTextSize(48 * u);
                small.setTextAlign(Paint.Align.CENTER);
                small.setAlpha(Math.round(alpha * pop));
                cv.drawText(card.brand, w / 2f, h / 2f + 140 * u, small);
                small.setTextAlign(Paint.Align.LEFT);
                small.setAlpha(255);
            }
        }

        /** Scene k's picture (or the brand's colours) with its camera at p, faded to alpha, shifted dx, scaled extra. */
        void scene(Canvas cv, int k, float p, float alpha, float dx, float extra) {
            VideoPlan.Scene s = plan.scenes.get(k);
            Bitmap b = pics.get(k);
            int al = Math.round(255 * Math.max(0, Math.min(1, alpha)));
            cv.save();
            cv.translate(dx, 0);
            Bitmap moving = clips[k] == null ? null : clips[k].at(p * s.seconds);
            if (moving != null) { // the AI model's clip: it moves on its own, filling the frame
                float scale = Math.max(w / (float) moving.getWidth(), h / (float) moving.getHeight()) * extra;
                float bw = moving.getWidth() * scale, bh = moving.getHeight() * scale;
                bmp.setAlpha(al);
                cv.drawBitmap(moving, null, new RectF((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f), bmp);
            } else if (b == null) {
                designed(cv, k, p, al); // no photo: a designed, moving scene in the brand's colours
            } else if (cutOut(b)) {
                designed(cv, k, p, al); // a product cut out of its photo: it floats over a designed scene
                if (!s.endCard) {
                    product(cv, b, p, al);
                }
            } else {
                float[] cam = VideoPlan.camera(s.camera, p);
                float scale = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight()) * cam[0] * extra;
                float bw = b.getWidth() * scale, bh = b.getHeight() * scale;
                float x = (w - bw) / 2f + cam[1] * (bw - w) / 2f, y = (h - bh) / 2f + cam[2] * (bh - h) / 2f;
                bmp.setAlpha(al);
                cv.drawBitmap(b, null, new RectF(x, y, x + bw, y + bh), bmp);
                if (s.endCard) { // softened under the card
                    fill.setColor(deep);
                    fill.setAlpha(Math.round(al * 0.78f));
                    cv.drawRect(0, 0, w, h, fill);
                }
            }
            if (!s.endCard && wordsOn(s)) { // shade where the words sit; a poster that already has them stays clear
                fill.setShader(new LinearGradient(0, h * 0.42f, 0, h, 0x00000000, 0xD0000000, Shader.TileMode.CLAMP));
                fill.setAlpha(al);
                cv.drawRect(0, h * 0.42f, w, h, fill);
                fill.setShader(null);
            }
            cv.restore();
        }

        /** The designed scene for scene k: one of {@link #GROUNDS}, taking turns, in the brand's colours. */
        void designed(Canvas cv, int k, float p, int al) {
            String own = plan.scenes.get(k).design.isEmpty() ? plan.design : plan.scenes.get(k).design;
            SceneDesign d = own.isEmpty() ? null : SceneDesign.of(ai.ibiko.brain.MiniJson.parse(own));
            if (d != null) {
                drawDesign(cv, d, p, al);
                return;
            }
            String chosen = plan.scenes.get(k).backdrop;
            String style = chosen == null || chosen.isEmpty() ? ground(k, plan.scenes.get(k).seconds) : chosen;
            fill.setShader(new LinearGradient(0, 0, w * (0.3f + 0.4f * p), h, main, deep, Shader.TileMode.CLAMP));
            fill.setAlpha(al);
            cv.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
            float big = Math.max(w, h);
            int soft = Math.round(al * 0.16f), softer = Math.round(al * 0.09f);
            switch (style) {
                case "rays": { // light turning slowly from behind the middle
                    cv.save();
                    cv.rotate(18 * p, w / 2f, h * 0.38f);
                    fill.setColor(Color.WHITE);
                    fill.setAlpha(softer);
                    for (int r = 0; r < 12; r++) {
                        android.graphics.Path ray = new android.graphics.Path();
                        double a0 = Math.PI * 2 * r / 12, a1 = a0 + Math.PI / 18;
                        ray.moveTo(w / 2f, h * 0.38f);
                        ray.lineTo(w / 2f + (float) Math.cos(a0) * big, h * 0.38f + (float) Math.sin(a0) * big);
                        ray.lineTo(w / 2f + (float) Math.cos(a1) * big, h * 0.38f + (float) Math.sin(a1) * big);
                        ray.close();
                        cv.drawPath(ray, fill);
                    }
                    cv.restore();
                    break;
                }
                case "bubbles": { // soft circles rising
                    java.util.Random r = new java.util.Random(k * 7919L);
                    for (int i = 0; i < 14; i++) {
                        float x = r.nextFloat() * w, size = (0.03f + r.nextFloat() * 0.09f) * big;
                        float y = ((r.nextFloat() + 1.2f) * h - p * h * (0.5f + r.nextFloat())) % (h * 1.2f);
                        fill.setColor(i % 3 == 0 ? accent : Color.WHITE);
                        fill.setAlpha(i % 3 == 0 ? soft : softer);
                        cv.drawCircle(x, y, size, fill);
                    }
                    break;
                }
                case "bands": { // wide stripes gliding across
                    cv.save();
                    cv.rotate(-24, w / 2f, h / 2f);
                    float band = big * 0.16f, shift = p * band * 2;
                    for (float x = -big - band * 2 + shift; x < big * 2; x += band * 2) {
                        fill.setColor(Color.WHITE);
                        fill.setAlpha(softer);
                        cv.drawRect(x, -big, x + band, big * 2, fill);
                    }
                    cv.restore();
                    break;
                }
                case "rings": { // rings opening out from the middle, like a pulse
                    fill.setStyle(Paint.Style.STROKE);
                    fill.setStrokeWidth(10 * u);
                    for (int i = 0; i < 5; i++) {
                        float t = (p + i / 5f) % 1f;
                        fill.setColor(i % 2 == 0 ? accent : Color.WHITE);
                        fill.setAlpha(Math.round(al * 0.22f * (1 - t)));
                        cv.drawCircle(w / 2f, h * 0.38f, t * big * 0.7f, fill);
                    }
                    fill.setStyle(Paint.Style.FILL);
                    break;
                }
                default: { // "dots": a grid of dots in a slow wave
                    float gap = 64 * u;
                    for (float y = gap / 2; y < h; y += gap) {
                        for (float x = gap / 2; x < w; x += gap) {
                            float wave = (float) Math.sin((x + y) / (gap * 3) + p * Math.PI * 2);
                            fill.setColor(Color.WHITE);
                            fill.setAlpha(Math.round(softer * (0.6f + 0.4f * wave)));
                            cv.drawCircle(x, y, (4 + 3 * wave) * u, fill);
                        }
                    }
                }
            }
            fill.setColor(accent); // a glow drifting across
            fill.setAlpha(Math.round(al * 0.14f));
            cv.drawCircle(w * (0.2f + 0.6f * p), h * 0.3f, big * 0.3f, fill);
        }

        /** A scene the model designed ({@link SceneDesign}): its background and its shapes, moving as it said. */
        void drawDesign(Canvas cv, SceneDesign d, float p, int al) {
            if (d.background.isEmpty()) {
                fill.setShader(new LinearGradient(0, 0, w, h, main, deep, Shader.TileMode.CLAMP));
            } else if (d.background.size() == 1) {
                fill.setColor(colour(d.background.get(0), deep));
            } else {
                int[] cs = new int[d.background.size()];
                for (int i = 0; i < cs.length; i++) {
                    cs[i] = colour(d.background.get(i), deep);
                }
                double a = Math.toRadians(d.angle);
                float cx = w / 2f, cy = h / 2f, rr = Math.max(w, h) / 2f;
                fill.setShader(new LinearGradient(cx - (float) Math.cos(a) * rr, cy - (float) Math.sin(a) * rr,
                        cx + (float) Math.cos(a) * rr, cy + (float) Math.sin(a) * rr, cs, null, Shader.TileMode.CLAMP));
            }
            fill.setAlpha(al);
            cv.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
            float unit = Math.min(w, h) / 100f;
            for (SceneDesign.Shape s : d.shapes) {
                for (int i = 0; i < s.count; i++) {
                    float[] at = SceneDesign.at(s, i, p);
                    float x = at[0] * w / 100f, y = at[1] * h / 100f, size = s.size * unit * at[2] / 2f;
                    fill.setColor(colour(s.color, Color.WHITE));
                    fill.setAlpha(Math.round(al * s.opacity * at[4]));
                    fill.setStyle(s.filled ? Paint.Style.FILL : Paint.Style.STROKE);
                    fill.setStrokeWidth(Math.max(2 * u, size * 0.08f));
                    cv.save();
                    cv.rotate(at[3], x, y);
                    shape(cv, s.shape, x, y, size, p);
                    cv.restore();
                }
            }
            fill.setStyle(Paint.Style.FILL);
        }

        private void shape(Canvas cv, String kind, float x, float y, float r, float p) {
            android.graphics.Path path = new android.graphics.Path();
            switch (kind) {
                case "ring":
                    fill.setStyle(Paint.Style.STROKE);
                    cv.drawCircle(x, y, r, fill);
                    return;
                case "rect":
                case "rectangle":
                    cv.drawRect(x - r * 1.6f, y - r * 0.8f, x + r * 1.6f, y + r * 0.8f, fill);
                    return;
                case "square":
                    cv.drawRect(x - r, y - r, x + r, y + r, fill);
                    return;
                case "line":
                    fill.setStyle(Paint.Style.STROKE);
                    cv.drawLine(x - r, y, x + r, y, fill);
                    return;
                case "arc":
                    fill.setStyle(Paint.Style.STROKE);
                    cv.drawArc(x - r, y - r, x + r, y + r, 200, 140, false, fill);
                    return;
                case "dots": {
                    float gap = Math.max(6 * u, r / 3);
                    for (float yy = y - r; yy <= y + r; yy += gap) {
                        for (float xx = x - r; xx <= x + r; xx += gap) {
                            cv.drawCircle(xx, yy, gap * 0.18f, fill);
                        }
                    }
                    return;
                }
                case "stripes": {
                    float band = Math.max(4 * u, r / 4);
                    for (float xx = x - r; xx < x + r; xx += band * 2) {
                        cv.drawRect(xx, y - r, xx + band, y + r, fill);
                    }
                    return;
                }
                case "wave": {
                    fill.setStyle(Paint.Style.STROKE);
                    path.moveTo(x - r * 2, y);
                    for (int i = 1; i <= 40; i++) {
                        float xx = x - r * 2 + i * r / 10f;
                        path.lineTo(xx, y + (float) Math.sin(i / 40f * Math.PI * 4 + p * Math.PI * 2) * r * 0.3f);
                    }
                    cv.drawPath(path, fill);
                    return;
                }
                case "triangle":
                    polygon(path, x, y, r, 3, 0);
                    break;
                case "diamond":
                    polygon(path, x, y, r, 4, 0);
                    break;
                case "hexagon":
                    polygon(path, x, y, r, 6, 0);
                    break;
                case "star":
                case "sparkle": {
                    int points = "sparkle".equals(kind) ? 4 : 5;
                    float inner = "sparkle".equals(kind) ? 0.25f : 0.45f;
                    for (int i = 0; i < points * 2; i++) {
                        double a = -Math.PI / 2 + Math.PI * i / points;
                        float rad = i % 2 == 0 ? r : r * inner;
                        if (i == 0) {
                            path.moveTo(x + (float) Math.cos(a) * rad, y + (float) Math.sin(a) * rad);
                        } else {
                            path.lineTo(x + (float) Math.cos(a) * rad, y + (float) Math.sin(a) * rad);
                        }
                    }
                    path.close();
                    break;
                }
                case "blob": {
                    for (int i = 0; i <= 24; i++) {
                        double a = Math.PI * 2 * i / 24;
                        float rad = r * (0.85f + 0.15f * (float) Math.sin(a * 3 + p * Math.PI * 2));
                        float xx = x + (float) Math.cos(a) * rad, yy = y + (float) Math.sin(a) * rad;
                        if (i == 0) {
                            path.moveTo(xx, yy);
                        } else {
                            path.lineTo(xx, yy);
                        }
                    }
                    path.close();
                    break;
                }
                default:
                    cv.drawCircle(x, y, r, fill);
                    return;
            }
            cv.drawPath(path, fill);
        }

        private static void polygon(android.graphics.Path path, float x, float y, float r, int sides, double turn) {
            for (int i = 0; i < sides; i++) {
                double a = -Math.PI / 2 + turn + Math.PI * 2 * i / sides;
                if (i == 0) {
                    path.moveTo(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r);
                } else {
                    path.lineTo(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r);
                }
            }
            path.close();
        }

        /** The product cut out of its photo, floating above the words with a shadow under it. */
        void product(Canvas cv, Bitmap b, float p, int al) {
            float boxW = w * 0.74f, boxH = h * (h > w ? 0.42f : 0.56f);
            float scale = Math.min(boxW / b.getWidth(), boxH / b.getHeight()) * (0.94f + 0.06f * p);
            float bw = b.getWidth() * scale, bh = b.getHeight() * scale;
            float cx = w / 2f, top = h * (h > w ? 0.14f : 0.08f) + (float) Math.sin(p * Math.PI * 2) * 10 * u;
            fill.setColor(0xFF000000);
            fill.setAlpha(Math.round(al * 0.28f));
            cv.drawOval(new RectF(cx - bw * 0.36f, top + bh - 14 * u, cx + bw * 0.36f, top + bh + 22 * u), fill);
            bmp.setAlpha(al);
            cv.drawBitmap(b, null, new RectF(cx - bw / 2f, top, cx + bw / 2f, top + bh), bmp);
        }

        /** The scene's words, coming in by their motion. */
        void words(Canvas cv, VideoPlan.Scene s, float t, float out) {
            String text = s.text.trim();
            if (text.isEmpty()) {
                return;
            }
            float in = VideoPlan.textIn(t);
            if ("type".equals(s.motion)) {
                text = text.substring(0, VideoPlan.typed(text, t));
                in = Math.min(1, t * 3);
                if (text.isEmpty()) {
                    return;
                }
            }
            head.setTextSize((h > w ? 92 : 84) * u);
            int width = Math.round(w - 2 * pad());
            StaticLayout l = layout(s.text.trim(), text, head, width, 3, Layout.Alignment.ALIGN_NORMAL);
            float top = h * (h > w ? 0.60f : 0.55f) - l.getHeight();
            float dx = 0, dy = 0, sc = 1;
            if ("slide".equals(s.motion)) {
                dx = -(1 - in) * w * 0.4f;
            } else if ("scale".equals(s.motion)) {
                sc = 0.8f + 0.2f * in;
            } else if (!"type".equals(s.motion)) {
                dy = (1 - in) * 80 * u;
            }
            int alpha = Math.round(255 * Math.min(in, out));
            // the accent bar over the words
            fill.setColor(accent);
            fill.setAlpha(alpha);
            float bar = 120 * u * in;
            cv.drawRoundRect(new RectF(pad() + dx, top - 34 * u + dy, pad() + dx + bar, top - 22 * u + dy), 6 * u, 6 * u, fill);
            cv.save();
            cv.translate(pad() + dx, top + dy);
            cv.scale(sc, sc, 0, l.getHeight() / 2f);
            head.setAlpha(alpha);
            l.draw(cv);
            cv.restore();
            head.setAlpha(255);
        }

        /**
         * A steps or benefits scene: its words as a heading, then each line coming in after the last on a panel, with a
         * numbered disc (steps) or a tick (benefits).
         */
        void list(Canvas cv, VideoPlan.Scene s, float t, float out) {
            boolean steps = "steps".equals(s.layout);
            int n = s.items.size();
            float rowH = 128 * u, gap = 18 * u, x = pad(), width = w - 2 * pad();
            float panelH = n * rowH + (n - 1) * gap + 48 * u;
            float bottom = h * (h > w ? 0.80f : 0.84f), top = bottom - panelH;
            float in = VideoPlan.textIn(t);
            int alpha = Math.round(255 * Math.min(in, out));
            if (!s.text.trim().isEmpty()) {
                head.setTextSize((h > w ? 72 : 64) * u);
                StaticLayout l = layout(s.text.trim(), s.text.trim(), head, Math.round(width), 2, Layout.Alignment.ALIGN_NORMAL);
                cv.save();
                cv.translate(x, top - 30 * u - l.getHeight() + (1 - in) * 50 * u);
                head.setAlpha(alpha);
                l.draw(cv);
                cv.restore();
                head.setAlpha(255);
            }
            fill.setColor(0xB0000000);
            fill.setAlpha(Math.round(0xB0 * Math.min(in, out)));
            cv.drawRoundRect(new RectF(x, top, x + width, bottom), 28 * u, 28 * u, fill);
            small.setTextSize(52 * u);
            for (int k = 0; k < n; k++) {
                float at = 0.35f + 0.55f * k; // each line a little after the one before
                float e = VideoPlan.textIn(Math.max(0, t - at));
                if (e <= 0) {
                    continue;
                }
                int a = Math.round(255 * Math.min(e, out));
                float cy = top + 24 * u + k * (rowH + gap) + rowH / 2f, r = 40 * u;
                float cx = x + 32 * u + r - (1 - e) * 60 * u;
                fill.setColor(accent);
                fill.setAlpha(a);
                cv.drawCircle(cx, cy, r * (0.7f + 0.3f * e), fill);
                if (steps) {
                    head.setTextSize(48 * u);
                    head.setTextAlign(Paint.Align.CENTER);
                    head.setColor(deep);
                    head.setAlpha(a);
                    head.clearShadowLayer();
                    cv.drawText(String.valueOf(k + 1), cx, cy + 17 * u, head);
                    head.setShadowLayer(14 * u, 0, 4 * u, 0x99000000);
                    head.setColor(Color.WHITE);
                    head.setTextAlign(Paint.Align.LEFT);
                } else {
                    fill.setColor(deep);
                    fill.setAlpha(a);
                    fill.setStyle(Paint.Style.STROKE);
                    fill.setStrokeWidth(9 * u);
                    fill.setStrokeCap(Paint.Cap.ROUND);
                    android.graphics.Path tick = new android.graphics.Path();
                    tick.moveTo(cx - 17 * u, cy + 1 * u);
                    tick.lineTo(cx - 5 * u, cy + 13 * u);
                    tick.lineTo(cx + 18 * u, cy - 13 * u);
                    cv.drawPath(tick, fill);
                    fill.setStyle(Paint.Style.FILL);
                }
                small.setAlpha(a);
                StaticLayout line = layout(s.items.get(k), s.items.get(k), small, Math.round(width - 2 * r - 80 * u), 2,
                        Layout.Alignment.ALIGN_NORMAL);
                cv.save();
                cv.translate(cx + r + 28 * u, cy - line.getHeight() / 2f);
                line.draw(cv);
                cv.restore();
                small.setAlpha(255);
            }
            head.setAlpha(255);
        }

        /** The price on a tag that pops in, tilted, above the words. */
        void priceTag(Canvas cv, String price, float t, float out) {
            if (price == null || price.isEmpty()) {
                return;
            }
            float e = VideoPlan.textIn(Math.max(0, t - 0.6f));
            if (e <= 0) {
                return;
            }
            head.setTextSize(84 * u);
            head.clearShadowLayer();
            float tw = head.measureText(price), tagW = tw + 72 * u, tagH = 132 * u;
            float cx = w - pad() - tagW / 2f, cy = h * (h > w ? 0.30f : 0.26f);
            int a = Math.round(255 * Math.min(e, out));
            cv.save();
            cv.translate(cx, cy);
            cv.rotate(-6);
            float pop = 0.6f + 0.4f * e + 0.08f * (float) Math.sin(Math.min(1, e) * Math.PI);
            cv.scale(pop, pop);
            fill.setColor(0x66000000);
            fill.setAlpha(Math.round(0x66 * Math.min(e, out)));
            cv.drawRoundRect(new RectF(-tagW / 2f + 8 * u, -tagH / 2f + 12 * u, tagW / 2f + 8 * u, tagH / 2f + 12 * u), 26 * u, 26 * u, fill);
            fill.setColor(cta);
            fill.setAlpha(a);
            cv.drawRoundRect(new RectF(-tagW / 2f, -tagH / 2f, tagW / 2f, tagH / 2f), 26 * u, 26 * u, fill);
            head.setColor(deep);
            head.setAlpha(a);
            head.setTextAlign(Paint.Align.CENTER);
            cv.drawText(price, 0, 30 * u, head);
            cv.restore();
            head.setTextAlign(Paint.Align.LEFT);
            head.setColor(Color.WHITE);
            head.setAlpha(255);
            head.setShadowLayer(14 * u, 0, 4 * u, 0x99000000);
        }

        /** The narrator's line, for those watching without sound. */
        void subtitle(Canvas cv, String voice, float t, float out) {
            if (voice.isEmpty()) {
                return;
            }
            small.setTextSize(40 * u);
            int width = Math.round(w - 2 * pad() - 48 * u);
            StaticLayout l = StaticLayout.Builder.obtain(voice, 0, voice.length(), small, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).build();
            float bottom = h - (h > w ? 210 : 80) * u, top = bottom - l.getHeight();
            int alpha = Math.round(255 * Math.min(Math.min(1, t * 4), out));
            fill.setColor(0x000000);
            fill.setAlpha(Math.round(alpha * 0.55f));
            cv.drawRoundRect(new RectF(pad(), top - 18 * u, w - pad(), bottom + 18 * u), 22 * u, 22 * u, fill);
            cv.save();
            cv.translate(pad() + 24 * u, top);
            small.setAlpha(alpha);
            l.draw(cv);
            cv.restore();
            small.setAlpha(255);
        }

        /** The brand, the call to act and the contacts. */
        void endCard(Canvas cv, float t, float out) {
            float in = VideoPlan.textIn(t), cx = w / 2f;
            int alpha = Math.round(255 * Math.min(in, out));
            float y = h * 0.36f;
            float r = 92 * u * (0.7f + 0.3f * in);
            mark(cv, cx, y, r, alpha);
            y += r + 110 * u;
            head.setTextAlign(Paint.Align.LEFT);
            if (!card.brand.isEmpty()) {
                head.setTextSize(78 * u);
                StaticLayout l = layout(card.brand, card.brand, head, Math.round(w - 2 * pad()), 2, Layout.Alignment.ALIGN_CENTER);
                cv.save();
                cv.translate(pad(), y - 70 * u);
                l.draw(cv);
                cv.restore();
                y += l.getHeight() + 30 * u;
            }
            String act = plan.cta.isEmpty() ? "Get in touch" : plan.cta;
            small.setTextSize(52 * u);
            small.setFakeBoldText(true);
            float tw = small.measureText(act), bw = tw + 120 * u, bh = 110 * u;
            float pulse = 1 + 0.03f * (float) Math.sin(t * Math.PI * 2);
            cv.save();
            cv.scale(pulse, pulse, cx, y + bh / 2);
            fill.setColor(cta);
            fill.setAlpha(alpha);
            cv.drawRoundRect(new RectF(cx - bw / 2, y, cx + bw / 2, y + bh), bh / 2, bh / 2, fill);
            small.setColor(0.299 * Color.red(cta) + 0.587 * Color.green(cta) + 0.114 * Color.blue(cta) > 153 ? 0xFF111111 : Color.WHITE); // dark words on a light button
            small.setAlpha(alpha);
            small.setTextAlign(Paint.Align.CENTER);
            cv.drawText(act, cx, y + bh / 2 + 18 * u, small);
            cv.restore();
            small.setFakeBoldText(false);
            small.setColor(Color.WHITE);
            y += bh + 90 * u;
            small.setTextSize(46 * u);
            small.setAlpha(alpha);
            for (String line : new String[] {card.phone.isEmpty() ? "" : "WhatsApp " + card.phone, card.site}) {
                if (!line.isEmpty()) {
                    cv.drawText(line, cx, y, small);
                    y += 66 * u;
                }
            }
            small.setTextAlign(Paint.Align.LEFT);
            small.setAlpha(255);
            head.setAlpha(255);
        }

        float pad() {
            return 72 * u;
        }

        /** The words laid out at the size the whole of {@code full} fits in {@code lines}, showing {@code shown}. */
        StaticLayout layout(String full, String shown, TextPaint tp, int width, int lines, Layout.Alignment al) {
            for (int k = 0; k < 6; k++) {
                StaticLayout whole = StaticLayout.Builder.obtain(full, 0, full.length(), tp, width).setAlignment(al).build();
                if (whole.getLineCount() <= lines) {
                    break;
                }
                tp.setTextSize(tp.getTextSize() * 0.88f);
            }
            return StaticLayout.Builder.obtain(shown, 0, shown.length(), tp, width).setAlignment(al).setMaxLines(lines)
                    .setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0, 0.95f).build();
        }

        private static int colour(String hex, int otherwise) {
            try {
                return Color.parseColor(hex);
            } catch (RuntimeException e) {
                return otherwise;
            }
        }
    }
}
