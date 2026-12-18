package ai.ibiko.chat.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * How a video shows in a grid, as in a phone's gallery: its own first frame, a play button in the middle and its
 * length in the corner, so a video never looks like a picture. While a video is still being made, the play button is
 * dimmed and the corner says so.
 */
public final class VideoTile {
    private VideoTile() {
    }

    /** First frames and lengths already read, by file and its time, so scrolling doesn't read a video again. */
    private static final android.util.LruCache<String, Bitmap> FRAMES = new android.util.LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount();
        }
    };
    private static final java.util.Map<String, Long> LENGTHS = new java.util.concurrent.ConcurrentHashMap<String, Long>();

    /** A moment past the opening brand sting, so the thumbnail is this post and not the same card on every video. */
    static long frameAt(long ms) {
        long us = Math.max(0, ms) * 1000L;
        if (us <= 1_500_000L) {
            return us / 2;
        }
        return Math.min(2_500_000L, us / 3);
    }
    static String length(long ms) {
        long s = Math.max(0, Math.round(ms / 1000.0));
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(java.util.Locale.US, "%d:%02d", m, sec);
    }

    /**
     * Dresses {@code tile} as a video: {@code into} gets the video's first frame ({@code instead} hides once it does),
     * with a play button and the length at the bottom end, {@code lift} pixels up (above a label already there).
     * {@code video} null: the video is still being made. {@code big}: the size for a full post, not a grid.
     */
    static void dress(Activity a, FrameLayout tile, ImageView into, View instead, java.io.File video, boolean big, int lift) {
        dress(a, tile, into, instead, video, big, lift, null);
    }

    /**
     * As above for post {@code item}: while its video is being made, the tile shows it building (the newest frame and
     * how far along, "Making video 42%"), a few times a second while it is on screen.
     */
    static void dress(Activity a, FrameLayout tile, ImageView into, View instead, java.io.File video, boolean big, int lift,
            String item) {
        ImageView play = new ImageView(a);
        play.setImageResource(ai.ibiko.R.drawable.ic_play);
        play.setColorFilter(0xFFFFFFFF);
        int pp = Ui.dp(a, big ? 14 : 8);
        play.setPadding(pp, pp, pp, pp);
        play.setBackground(Ui.round(a, 0x99000000, 0x66FFFFFF, big ? 32 : 20));
        play.setAlpha(video == null ? 0.55f : 1f);
        play.setTag("video_play");
        int d = Ui.dp(a, big ? 64 : 40);
        tile.addView(play, new FrameLayout.LayoutParams(d, d, Gravity.CENTER));
        TextView corner = Ui.text(a, video == null ? "Making video…" : "", big ? 13 : 11, 0xFFFFFFFF, true);
        corner.setTag("video_length");
        corner.setPadding(Ui.dp(a, 6), Ui.dp(a, 2), Ui.dp(a, 6), Ui.dp(a, 2));
        corner.setBackground(Ui.round(a, 0xB3000000, 0, 6));
        corner.setVisibility(video == null ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        cp.setMargins(0, 0, Ui.dp(a, 6), lift + Ui.dp(a, 6));
        tile.addView(corner, cp);
        if (video == null && item != null) {
            live(corner, into, instead, item);
        }
        if (video == null || !video.isFile()) {
            return;
        }
        final String path = video.getPath();
        final String key = path + "@" + video.lastModified();
        Bitmap kept = FRAMES.get(key);
        Long len = LENGTHS.get(key);
        if (kept != null && len != null) {
            show(into, instead, kept, corner, len);
            return;
        }
        final int side = Ui.dp(a, big ? 360 : 160);
        ai.ibiko.Background.job(() -> {
            Bitmap frame = null;
            long ms = 0;
            if (path.toLowerCase(java.util.Locale.ROOT).endsWith(".gif")) {
                frame = android.graphics.BitmapFactory.decodeFile(path); // a GIF's first frame; it has no length to show
            } else {
                android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                try {
                    r.setDataSource(path);
                    String dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
                    ms = dur == null ? 0 : Long.parseLong(dur.trim());
                    // a moment in, so it isn't a fade from black
                    frame = r.getFrameAtTime(frameAt(ms), android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                } catch (RuntimeException ignored) {
                    // the play button stays; the post's picture shows under it
                } finally {
                    try {
                        r.release();
                    } catch (Exception ignored) {
                        // released already
                    }
                }
            }
            if (frame != null && Math.max(frame.getWidth(), frame.getHeight()) > side * 2) {
                float k = side * 2f / Math.max(frame.getWidth(), frame.getHeight());
                Bitmap small = Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(frame.getWidth() * k)),
                        Math.max(1, Math.round(frame.getHeight() * k)), true);
                if (small != frame) {
                    frame.recycle();
                }
                frame = small;
            }
            final Bitmap f = frame;
            final long length = ms;
            if (f != null) {
                FRAMES.put(key, f);
            }
            LENGTHS.put(key, length);
            a.runOnUiThread(() -> show(into, instead, f, corner, length));
        }, "ibiko-video-frame").start();
    }

    /** The corner says how far along the making is, and the newest frame shows, while the tile is on screen. */
    private static void live(final TextView corner, final ImageView into, final View instead, final String item) {
        final Object[] shown = {null};
        corner.post(new Runnable() {
            @Override
            public void run() {
                ai.ibiko.social.campaign.LiveMaking.State s = ai.ibiko.social.campaign.LiveMaking.of(item);
                if (s != null && !s.finished) {
                    String pct = ai.ibiko.social.campaign.LiveMaking.percent(s.done);
                    corner.setText(pct.isEmpty() ? "Making video\u2026" : "Making video " + pct);
                    Object p = s.preview;
                    if (into != null && p instanceof Bitmap && p != shown[0]) {
                        shown[0] = p;
                        into.setImageBitmap((Bitmap) p);
                        if (instead != null) {
                            instead.setVisibility(View.GONE);
                        }
                    }
                } else if (s != null && s.ok) {
                    corner.setText("Ready: tap to play");
                } else {
                    corner.setText("Making video\u2026");
                }
                if (corner.isAttachedToWindow()) {
                    corner.postDelayed(this, 500);
                }
            }
        });
    }

    private static void show(ImageView into, View instead, Bitmap frame, TextView corner, long ms) {
        if (frame != null && into != null) {
            into.setImageBitmap(frame);
            if (instead != null) {
                instead.setVisibility(View.GONE);
            }
        }
        if (ms > 0) {
            corner.setText(length(ms));
            corner.setVisibility(View.VISIBLE);
        }
    }

    /** A video sent in the chat: its first frame with the play button and length; a tap plays it. */
    public static View chat(Activity a, java.io.File video) {
        FrameLayout tile = new FrameLayout(a);
        int w = Ui.dp(a, 220);
        tile.setLayoutParams(new android.view.ViewGroup.LayoutParams(w, w * 4 / 3));
        tile.setBackground(Ui.round(a, 0xFF000000, 0, 12));
        tile.setClipToOutline(true);
        tile.setContentDescription("Video. Tap to play.");
        ImageView into = new ImageView(a);
        into.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tile.addView(into, new FrameLayout.LayoutParams(-1, -1));
        dress(a, tile, into, null, video, true, 0);
        tile.setOnClickListener(v -> play(a, video));
        return tile;
    }

    /** Plays a video full screen. {@code title} is what the person reads, never the file's storage name. */
    static void play(Activity a, java.io.File video) {
        play(a, video, null);
    }

    static void play(Activity a, java.io.File video, String title) {
        android.content.Intent i = new android.content.Intent(a, MediaPlayActivity.class)
                .putExtra(MediaPlayActivity.EXTRA_PATH, video.getPath())
                .putExtra(MediaPlayActivity.EXTRA_VIDEO, true);
        if (title != null && !title.trim().isEmpty()) {
            i.putExtra(MediaPlayActivity.EXTRA_TITLE, title.trim());
        }
        a.startActivity(i);
    }
}
