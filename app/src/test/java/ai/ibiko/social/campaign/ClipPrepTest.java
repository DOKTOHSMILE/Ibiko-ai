package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ClipPrepTest {
    @Test
    public void scenesWithoutAClipKeepWhatTheyHad() {
        VideoPlan plan = VideoPlan.of(DirectedLookTest.REPLY, AdPosterTest.land().brief, 20, VideoPlan.FORMATS[0]);
        File missing = new File("no-such-clip.mp4");
        List<File> out = ClipPrep.ready(null, plan, Arrays.asList(null, missing), new File("prep"));
        assertEquals(2, out.size());
        assertNull(out.get(0));
        assertSame(missing, out.get(1)); // nothing to prepare: the original is used as it is
        assertNull(ClipPrep.ready(null, plan, null, null));
    }

    @Test
    public void sizesAreEvenForTheEncoder() {
        assertEquals(1080, ClipPrep.even(1081));
        assertEquals(1920, ClipPrep.even(1920));
        assertEquals(2, ClipPrep.even(1));
    }
}
