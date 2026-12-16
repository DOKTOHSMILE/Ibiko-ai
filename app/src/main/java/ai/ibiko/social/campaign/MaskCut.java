package ai.ibiko.social.campaign;

/**
 * Turns a segmentation mask (how sure the model is that each pixel is the product, 0 to 1) into a cut-out: soft edges,
 * see-through around the product, cropped to it. A mask that doesn't look like one product in a photo (almost all of
 * it, almost none of it, running along the photo's edges or from side to side) gives null, and the photo is used as it is.
 */
final class MaskCut {
    /** The least and most of the photo the product may cover. */
    static final double LEAST = 0.03, MOST = 0.85;
    /** How sure the model may be, on average, that the photo's edge is the product. */
    static final double EDGE = 0.35;

    private MaskCut() {
    }

    /** {@code px} is ARGB, {@code w}×{@code h}; {@code mask} is {@code mw}×{@code mh}, the product's likelihood. */
    static PlainCut.Cut cut(int[] px, int w, int h, float[] mask, int mw, int mh) {
        if (px == null || mask == null || w < 8 || h < 8 || mw < 2 || mh < 2 || mask.length < mw * mh) {
            return null;
        }
        float[] a = new float[w * h];
        for (int y = 0; y < h; y++) {
            int my = Math.min(mh - 1, y * mh / h);
            for (int x = 0; x < w; x++) {
                a[y * w + x] = mask[my * mw + Math.min(mw - 1, x * mw / w)];
            }
        }
        if (a[(h / 2) * w + w / 2] < 0.5f) { // the product is what is under the middle: a mask the other way round is turned
            for (int i = 0; i < a.length; i++) {
                a[i] = 1 - a[i];
            }
        }
        double edge = 0;
        int ring = 0, on = 0, x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float v = a[y * w + x];
                if (x < 2 || y < 2 || x >= w - 2 || y >= h - 2) {
                    edge += v;
                    ring++;
                }
                if (v >= 0.5f) {
                    on++;
                    x0 = Math.min(x0, x);
                    y0 = Math.min(y0, y);
                    x1 = Math.max(x1, x);
                    y1 = Math.max(y1, y);
                }
            }
        }
        double share = on / (double) (w * h);
        if (share < LEAST || share > MOST || edge / ring > EDGE || across(a, w, h)) {
            return null;
        }
        int m = Math.max(2, Math.max(w, h) / 50);
        x0 = Math.max(0, x0 - m);
        y0 = Math.max(0, y0 - m);
        x1 = Math.min(w - 1, x1 + m);
        y1 = Math.min(h - 1, y1 + m);
        int cw = x1 - x0 + 1, ch = y1 - y0 + 1;
        int[] out = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                int i = (y + y0) * w + x + x0;
                double t = Math.max(0, Math.min(1, (a[i] - 0.3) / 0.4)); // a soft edge between 0.3 and 0.7
                int alpha = (int) Math.round(t * t * (3 - 2 * t) * 255);
                out[y * cw + x] = (alpha << 24) | (px[i] & 0xFFFFFF);
            }
        }
        return new PlainCut.Cut(out, cw, ch);
    }

    /** True when the mask runs from one side of the photo to the other (a table top, a floor, a wall), not one thing. */
    static boolean across(float[] a, int w, int h) {
        int left = 0, right = 0, top = 0, bottom = 0;
        for (int y = 0; y < h; y++) {
            left += a[y * w] >= 0.5f ? 1 : 0;
            right += a[y * w + w - 1] >= 0.5f ? 1 : 0;
        }
        for (int x = 0; x < w; x++) {
            top += a[x] >= 0.5f ? 1 : 0;
            bottom += a[(h - 1) * w + x] >= 0.5f ? 1 : 0;
        }
        return left > h / 10 && right > h / 10 || top > w / 10 && bottom > w / 10;
    }
}
