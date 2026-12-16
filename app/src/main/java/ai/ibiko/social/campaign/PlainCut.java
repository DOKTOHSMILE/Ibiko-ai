package ai.ibiko.social.campaign;

/**
 * Takes a product out of its photo on the phone, free, when the photo has a plain background (a wall, a sheet, a
 * table top: the way most product photos are taken). The background's colour is read from the photo's edges; every
 * pixel of that colour joined to an edge becomes see-through, the product's own edge is softened, and the picture is
 * cropped to the product. A busy background (a street, a room) is left alone: null, and the photo is used as it is.
 * Pure Java over ARGB pixels.
 */
public final class PlainCut {
    /** How far (in RGB) a pixel may be from the background's colour and still be background. */
    static final double NEAR = 40;
    /** The share of the edge that must be the background's colour for the background to count as plain. */
    static final double PLAIN_EDGE = 0.85;

    /** A cut-out: its pixels (ARGB, see-through around the product) and its size. */
    public static final class Cut {
        public final int[] pixels;
        public final int width, height;

        Cut(int[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    private PlainCut() {
    }

    /** The product cut out of {@code px} ({@code w}×{@code h}, ARGB), or null when the background isn't plain. */
    public static Cut cut(int[] px, int w, int h) {
        if (px == null || w < 16 || h < 16 || px.length < w * h) {
            return null;
        }
        // the background's colour: the edge's average, then only the edge pixels near it (a product touching the edge
        // doesn't pull it off)
        long[] sum = new long[3];
        int n = 0;
        for (int i : edge(w, h)) {
            add(sum, px[i]);
            n++;
        }
        int bg = avg(sum, n);
        sum = new long[3];
        int near = 0;
        for (int i : edge(w, h)) {
            if (dist(px[i], bg) < NEAR * 1.5) {
                add(sum, px[i]);
                near++;
            }
        }
        if (near == 0) {
            return null;
        }
        bg = avg(sum, near);
        int plain = 0;
        for (int i : edge(w, h)) {
            plain += dist(px[i], bg) < NEAR ? 1 : 0;
        }
        if (plain < PLAIN_EDGE * n) {
            return null; // a busy background: the photo stays as it is
        }
        // the background: every pixel of its colour joined to the edge
        boolean[] back = new boolean[w * h];
        int[] queue = new int[w * h];
        int head = 0, tail = 0;
        for (int i : edge(w, h)) {
            if (!back[i] && dist(px[i], bg) < NEAR) {
                back[i] = true;
                queue[tail++] = i;
            }
        }
        while (head < tail) {
            int i = queue[head++], x = i % w, y = i / w;
            int[] next = {x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, y > 0 ? i - w : -1, y < h - 1 ? i + w : -1};
            for (int j : next) {
                if (j >= 0 && !back[j] && dist(px[j], bg) < NEAR) {
                    back[j] = true;
                    queue[tail++] = j;
                }
            }
        }
        int kept = w * h - tail;
        if (kept < 0.06 * w * h || kept > 0.92 * w * h) {
            return null; // nothing left, or nothing taken away: not a product on a plain background
        }
        // the product's box, with a little room
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int i = 0; i < w * h; i++) {
            if (!back[i]) {
                int x = i % w, y = i / w;
                x0 = Math.min(x0, x);
                y0 = Math.min(y0, y);
                x1 = Math.max(x1, x);
                y1 = Math.max(y1, y);
            }
        }
        int pad = Math.max(2, Math.min(w, h) / 50);
        x0 = Math.max(0, x0 - pad);
        y0 = Math.max(0, y0 - pad);
        x1 = Math.min(w - 1, x1 + pad);
        y1 = Math.min(h - 1, y1 + pad);
        int cw = x1 - x0 + 1, ch = y1 - y0 + 1;
        int[] out = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                int i = (y + y0) * w + (x + x0);
                int c = px[i];
                int a;
                if (back[i]) {
                    a = 0;
                } else if (touches(back, i, w, h)) {
                    // the product's own edge: the closer to the background's colour, the softer
                    double d = dist(c, bg);
                    a = (int) Math.round(255 * Math.max(0.35, Math.min(1, (d - NEAR) / NEAR + 0.35)));
                } else {
                    a = 255;
                }
                out[y * cw + x] = (a << 24) | (c & 0x00FFFFFF);
            }
        }
        return new Cut(out, cw, ch);
    }

    private static boolean touches(boolean[] back, int i, int w, int h) {
        int x = i % w, y = i / w;
        return (x > 0 && back[i - 1]) || (x < w - 1 && back[i + 1]) || (y > 0 && back[i - w]) || (y < h - 1 && back[i + w]);
    }

    /** The edge's pixels: the outer ring, two pixels deep. */
    private static int[] edge(int w, int h) {
        int[] out = new int[4 * (w + h)];
        int k = 0;
        for (int d = 0; d < 2; d++) {
            for (int x = 0; x < w; x++) {
                out[k++] = d * w + x;
                out[k++] = (h - 1 - d) * w + x;
            }
            for (int y = 2; y < h - 2; y++) {
                out[k++] = y * w + d;
                out[k++] = y * w + (w - 1 - d);
            }
        }
        return java.util.Arrays.copyOf(out, k);
    }

    private static void add(long[] sum, int c) {
        sum[0] += (c >> 16) & 255;
        sum[1] += (c >> 8) & 255;
        sum[2] += c & 255;
    }

    private static int avg(long[] sum, int n) {
        return 0xFF000000 | (int) (sum[0] / n) << 16 | (int) (sum[1] / n) << 8 | (int) (sum[2] / n);
    }

    static double dist(int a, int b) {
        int dr = ((a >> 16) & 255) - ((b >> 16) & 255), dg = ((a >> 8) & 255) - ((b >> 8) & 255), db = (a & 255) - (b & 255);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }
}
