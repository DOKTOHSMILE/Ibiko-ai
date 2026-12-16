package ai.ibiko.social.campaign;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.effect.FrameDropEffect;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Gets a scene's video clip ready with Media3 Transformer (Apache 2.0): only as long as its scene, at the video's own
 * size and 30 frames a second, as plain H.264 without sound. Phones film in 4K, HDR, sideways or at 60 frames; the
 * frames read back from the prepared clip are the right size and way up, and far fewer. When a clip can't be
 * prepared the original is used as it is.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class) // Transformer's API is marked unstable
public final class ClipPrep {
    static final int FPS = 30;

    private ClipPrep() {
    }

    /** Each scene's clip prepared (or the original, or null where the scene has none), in {@code dir}. */
    public static List<File> ready(Context c, VideoPlan plan, List<File> clips, File dir) {
        if (clips == null) {
            return null;
        }
        List<File> out = new ArrayList<File>();
        for (int i = 0; i < clips.size(); i++) {
            File f = clips.get(i);
            long ms = i < plan.scenes.size() ? plan.scenes.get(i).seconds * 1000L + 500 : 0;
            File done = f != null && f.isFile() && ms > 0 && dir != null
                    ? prepare(c, f, new File(dir, "scene-" + i + ".mp4"), ms, plan.width, plan.height) : null;
            out.add(done != null ? done : f);
        }
        return out;
    }

    /** The clip's first {@code ms} at {@code w} by {@code h}, cropped to fill; null when the phone couldn't. */
    static File prepare(Context c, File in, File out, long ms, int w, int h) {
        out.getParentFile().mkdirs();
        out.delete();
        final CountDownLatch done = new CountDownLatch(1);
        final boolean[] ok = {false};
        final Transformer[] t = {null};
        HandlerThread thread = new HandlerThread("clip-prep");
        thread.start();
        Handler h0 = new Handler(thread.getLooper());
        h0.post(() -> {
            try {
                MediaItem item = new MediaItem.Builder().setUri(Uri.fromFile(in))
                        .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setEndPositionMs(ms).build())
                        .build();
                List<Effect> look = new ArrayList<Effect>();
                look.add(FrameDropEffect.createDefaultFrameDropEffect(FPS));
                look.add(Presentation.createForWidthAndHeight(even(w), even(h), Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP));
                EditedMediaItem edited = new EditedMediaItem.Builder(item).setRemoveAudio(true)
                        .setEffects(new Effects(Collections.emptyList(), look)).build();
                t[0] = new Transformer.Builder(c.getApplicationContext()).setLooper(thread.getLooper())
                        .setVideoMimeType(MimeTypes.VIDEO_H264)
                        .addListener(new Transformer.Listener() {
                            @Override
                            public void onCompleted(Composition composition, ExportResult result) {
                                ok[0] = true;
                                done.countDown();
                            }

                            @Override
                            public void onError(Composition composition, ExportResult result, ExportException e) {
                                done.countDown();
                            }
                        }).build();
                t[0].start(edited, out.getPath());
            } catch (RuntimeException e) {
                done.countDown();
            }
        });
        boolean inTime = false;
        try {
            inTime = done.await(60 + ms / 250, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!inTime) {
            h0.post(() -> {
                if (t[0] != null) {
                    t[0].cancel();
                }
            });
        }
        thread.quitSafely();
        if (ok[0] && out.length() > 0) {
            return out;
        }
        out.delete();
        return null;
    }

    static int even(int v) {
        return Math.max(2, v - v % 2);
    }
}
