package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A product on a plain background is cut out on the phone; a busy photo is left as it is. */
public class PlainCutTest {
    private static int[] photo(int w, int h, int back, int x0, int y0, int x1, int y1, int thing) {
        int[] px = new int[w * h];
        java.util.Random r = new java.util.Random(7);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int noise = r.nextInt(9) - 4; // a real wall is never one exact colour
                int c = x >= x0 && x <= x1 && y >= y0 && y <= y1 ? thing : back;
                int rr = Math.max(0, Math.min(255, ((c >> 16) & 255) + noise));
                int gg = Math.max(0, Math.min(255, ((c >> 8) & 255) + noise));
                int bb = Math.max(0, Math.min(255, (c & 255) + noise));
                px[y * w + x] = 0xFF000000 | rr << 16 | gg << 8 | bb;
            }
        }
        return px;
    }

    @Test
    public void aProductOnAPlainWallIsCutOut() {
        int w = 200, h = 160;
        PlainCut.Cut c = PlainCut.cut(photo(w, h, 0xFFF2F2F2, 60, 40, 139, 119, 0xFFB0302A), w, h);
        assertNotNull(c);
        assertTrue("cropped to the product: " + c.width + "x" + c.height, c.width < 100 && c.height < 100 && c.width >= 80);
        assertEquals("see-through corner", 0, c.pixels[0] >>> 24);
        int mid = c.pixels[(c.height / 2) * c.width + c.width / 2];
        assertEquals("the product stays solid", 255, mid >>> 24);
        assertEquals(0xB0, (mid >> 16) & 255, 6);
    }

    @Test
    public void aBusyPhotoIsLeftAlone() {
        int w = 120, h = 120;
        int[] px = new int[w * h];
        java.util.Random r = new java.util.Random(3);
        for (int i = 0; i < px.length; i++) {
            px[i] = 0xFF000000 | r.nextInt(0xFFFFFF); // a street, a room: no one background colour
        }
        assertNull(PlainCut.cut(px, w, h));
    }

    @Test
    public void aPlainPhotoWithNothingOnItIsLeftAlone() {
        int w = 100, h = 100;
        assertNull("nothing to cut out", PlainCut.cut(photo(w, h, 0xFF202020, -1, -1, -1, -1, 0), w, h));
        assertNull("the product fills the photo", PlainCut.cut(photo(w, h, 0xFFFFFFFF, 1, 1, 98, 98, 0xFF0000FF), w, h));
    }
}
