package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A post shared by hand is looked for within five minutes, then no longer. */
public class HandCheckTest {
    @Test
    public void looksForFiveMinutes() {
        long at = 1_000_000L;
        assertTrue(HandCheck.stillLooking(at, at + HandCheck.EVERY_MS));
        assertTrue(HandCheck.stillLooking(at, at + 4 * 60_000L));
        assertFalse(HandCheck.stillLooking(at, at + 5 * 60_000L));
        assertTrue("looks at least three times", HandCheck.WITHIN_MS / HandCheck.EVERY_MS >= 3);
        assertEquals("c1\ti2\t5", HandCheck.entry("c1", "i2", 5));
    }
}
