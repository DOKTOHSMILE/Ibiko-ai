package ai.ibiko.main;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A steer note a blank reply couldn't take is kept, ahead of newer notes. */
public class SteerPutBackTest {
    @Test
    public void putBackGoesFirst() {
        SteerInbox s = new SteerInbox();
        s.add("first");
        String taken = s.drain();
        s.add("later");
        s.putBack(taken);
        assertEquals("first\n\nlater", s.drain());
    }
}
