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
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * Cuts a product out of a photo with a busy background, free, on the phone: MediaPipe's Interactive Segmenter
 * (Apache 2.0) is pointed at the middle of the photo, where the product is, and finds its outline ({@link MaskCut}).
 * Its model (about 6 MB) is fetched once, the first time a photo needs it, and kept.
 */
final class SmartCut {
    static final String MODEL_URL =
            "https://storage.googleapis.com/mediapipe-models/interactive_segmenter/magic_touch/float32/1/magic_touch.tflite";
    static final long MODEL_BYTES = 6_227_884L;

    private SmartCut() {
    }

    /** The product in {@code b} (ARGB) cut out, or null when it couldn't be found. */
    static PlainCut.Cut cut(Context c, Bitmap b, int[] px) {
        File model = model(c);
        if (model == null) {
            return null;
        }
        InteractiveSegmenter seg = null;
        try {
            ByteBuffer buf = read(model);
            seg = InteractiveSegmenter.createFromOptions(c.getApplicationContext(),
                    InteractiveSegmenter.InteractiveSegmenterOptions.builder()
                            .setBaseOptions(BaseOptions.builder().setModelAssetBuffer(buf).build())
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
        } catch (IOException | RuntimeException | UnsatisfiedLinkError | OutOfMemoryError e) {
            return null;
        } finally {
            if (seg != null) {
                seg.close();
            }
        }
    }

    /** The model, fetched the first time; null when it isn't here and couldn't be fetched. */
    static synchronized File model(Context c) {
        File f = new File(c.getFilesDir(), "models/magic_touch.tflite");
        if (f.isFile() && f.length() == MODEL_BYTES) {
            return f;
        }
        File part = new File(f.getPath() + ".part");
        f.getParentFile().mkdirs();
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(MODEL_URL).openConnection();
            h.setConnectTimeout(20_000);
            h.setReadTimeout(30_000);
            if (h.getResponseCode() != 200) {
                return null;
            }
            try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                }
            }
            return part.length() == MODEL_BYTES && part.renameTo(f) ? f : null;
        } catch (IOException | RuntimeException e) {
            return null;
        } finally {
            part.delete();
            if (h != null) {
                h.disconnect();
            }
        }
    }

    private static ByteBuffer read(File f) throws IOException {
        ByteBuffer buf = ByteBuffer.allocateDirect((int) f.length()).order(ByteOrder.nativeOrder());
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[64 * 1024];
            for (int n; (n = in.read(b)) > 0; ) {
                buf.put(b, 0, n);
            }
        }
        buf.rewind();
        return buf;
    }
}
