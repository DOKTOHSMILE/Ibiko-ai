package ai.ibiko.scribe;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** "Continue" in a finished summary is not a request to go on. */
public class AsksToContinueTest {
    @Test
    public void onlyARealAsk() {
        assertFalse(Scribe.asksToContinue("Done. Users can continue shopping after checkout."));
        assertTrue(Scribe.asksToContinue("I wrote two of five files. Shall I continue?"));
        assertTrue(Scribe.asksToContinue("Not finished: say continue and I'll go on."));
    }
}
