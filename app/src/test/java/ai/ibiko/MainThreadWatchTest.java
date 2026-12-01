package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The watch on the screen's thread: when it counts as blocked, and where the blocking code is. */
public class MainThreadWatchTest {
    @Test
    public void blockedOnlyWhenUnansweredPastTheLimit() {
        assertFalse(MainThreadWatch.blocked(1000, 1200, 9000)); // answered after it was asked
        assertFalse(MainThreadWatch.blocked(1000, 900, 1000 + MainThreadWatch.BLOCKED_MS - 1));
        assertTrue(MainThreadWatch.blocked(1000, 900, 1000 + MainThreadWatch.BLOCKED_MS));
    }

    @Test
    public void thePlaceIsTheAppsOwnFirstFrame() {
        StackTraceElement[] st = {
            new StackTraceElement("java.util.regex.Pattern", "compile", "Pattern.java", 1),
            new StackTraceElement("ai.ibiko.ibiko1.neural.IbikoTokenizer", "shared", "IbikoTokenizer.java", 2),
            new StackTraceElement("ai.ibiko.MainActivity", "send", "MainActivity.java", 3),
        };
        assertEquals("ai.ibiko.ibiko1.neural.IbikoTokenizer.shared", MainThreadWatch.place(st));
    }
}
