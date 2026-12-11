package ai.ibiko.ibiko1;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.time.LocalDateTime;
import java.util.TimeZone;
import org.junit.Test;

/** A huge "in N days" is answered, not thrown; a learning window with the same start and end is open. */
public class AuditDatesTest {
    @Test
    public void hugeSpansDoNotThrow() {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 9, 0);
        String a = Everyday.answer("What's the date 999999999 days from now?", now);
        assertNotNull(a);
        String b = Everyday.answer("99999999999 days ago", now);
        assertTrue(b == null || !b.isEmpty());
    }

    @Test
    public void sameStartAndEndIsOpen() {
        LearningSchedule.Plan p = new LearningSchedule.Plan(true, 600, 600, false, false, 5);
        assertTrue(p.inWindow(System.currentTimeMillis(), TimeZone.getDefault()));
    }
}
