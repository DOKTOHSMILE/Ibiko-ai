package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MaskCutTest {
    private static float[] box(int w, int h, int x0, int y0, int x1, int y1, float in, float out) {
        float[] m = new float[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                m[y * w + x] = x >= x0 && x <= x1 && y >= y0 && y <= y1 ? in : out;
            }
        }
        return m;
    }

    private static int[] photo(int w, int h) {
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) {
            px[i] = 0xFF000000 | (i * 2654435761L % 0xFFFFFF > 0 ? (int) (i * 2654435761L % 0xFFFFFF) : 1);
        }
        return px;
    }

    @Test
    public void theProductIsCutOutAndCroppedToIt() {
        PlainCut.Cut c = MaskCut.cut(photo(100, 100), 100, 100, box(100, 100, 30, 20, 69, 79, 1, 0), 100, 100);
        assertNotNull(c);
        assertEquals(40 + 2 * 2, c.width);
        assertEquals(60 + 2 * 2, c.height);
        assertEquals(0, c.pixels[0] >>> 24); // the corner is see-through
        assertEquals(255, c.pixels[(c.height / 2) * c.width + c.width / 2] >>> 24);
    }

    @Test
    public void aMaskTheOtherWayRoundIsTurnedAndASmallerMaskIsScaled() {
        PlainCut.Cut c = MaskCut.cut(photo(100, 100), 100, 100, box(50, 50, 15, 10, 34, 39, 0, 1), 50, 50);
        assertNotNull(c);
        assertTrue(c.width < 100 && c.height < 100);
    }

    @Test
    public void masksThatAreNotOneProductAreRefused() {
        assertNull(MaskCut.cut(photo(100, 100), 100, 100, box(100, 100, 0, 0, 99, 99, 1, 0), 100, 100)); // everything
        assertNull(MaskCut.cut(photo(100, 100), 100, 100, box(100, 100, 49, 49, 51, 51, 1, 0), 100, 100)); // a speck
        assertNull(MaskCut.cut(photo(100, 100), 100, 100, box(100, 100, 0, 30, 99, 69, 1, 0), 100, 100)); // runs off the sides
        assertNull(MaskCut.cut(photo(100, 100), 100, 100, null, 0, 0));
    }
}
