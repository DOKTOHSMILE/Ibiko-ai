package ai.ibiko.social.campaign;

import android.content.Context;
import android.graphics.Bitmap;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.ByteBufferExtractor;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenterResult;
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * Cuts a product out of a photo with a busy background, free, on the phone: MediaPipe's Interactive Segmenter
 * (Apache 2.0) is pointed at the middle of the photo, where the product is, and finds its outline ({@link MaskCut}).
 * Its model (about 6 MB) ships inside the app, so it works offline from the first photo.
 */
final class SmartCut {
    /** The model in the app's assets. */
    static final String MODEL = "models/magic_touch.tflite";

    private SmartCut() {
    }

    /** The product in {@code b} (ARGB) cut out, or null when it couldn't be found. */
    static PlainCut.Cut cut(Context c, Bitmap b, int[] px) {
        InteractiveSegmenter seg = null;
        try {
            seg = InteractiveSegmenter.createFromOptions(c.getApplicationContext(),
                    InteractiveSegmenter.InteractiveSegmenterOptions.builder()
                            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                            .setOutputConfidenceMasks(true).setOutputCategoryMask(false).build());
            Bitmap argb = b.getConfig() == Bitmap.Config.ARGB_8888 ? b : b.copy(Bitmap.Config.ARGB_8888, false);
            MPImage image = new BitmapImageBuilder(argb).build();
            ImageSegmenterResult r = seg.segment(image,
                    InteractiveSegmenter.RegionOfInterest.create(NormalizedKeypoint.create(0.5f, 0.5f)));
            if (!r.confidenceMasks().isPresent() || r.confidenceMasks().get().isEmpty()) {
                return null;
            }
            List<MPImage> masks = r.confidenceMasks().get();
            MPImage m = masks.get(masks.size() - 1);
            FloatBuffer fb = ByteBufferExtractor.extract(m).order(ByteOrder.nativeOrder()).asFloatBuffer();
            float[] f = new float[m.getWidth() * m.getHeight()];
            if (fb.remaining() < f.length) {
                return null;
            }
            fb.get(f);
            return MaskCut.cut(px, b.getWidth(), b.getHeight(), f, m.getWidth(), m.getHeight());
        } catch (RuntimeException | UnsatisfiedLinkError | OutOfMemoryError e) {
            return null;
        } finally {
            if (seg != null) {
                seg.close();
            }
        }
    }
}
