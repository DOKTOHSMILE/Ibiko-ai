package ai.ibiko.ibiko1;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ai.ibiko.ibiko1.formulas.Premises;

/** Deep thinking re-reads the question: statements about the days that can't both be true are caught. */
public class PremisesTest {
    @Test
    public void theScreenshotsTrickQuestion() {
        String a = Premises.clash("If today is Monday, and tomorrow is Sunday, what day is 3 days ago?");
        assertTrue(a, a.startsWith("Those can't both be true: if today is Monday, then tomorrow is Tuesday, not Sunday."));
        assertTrue(a, a.contains("Going by \"today is monday\", 3 days ago was Friday."));
        assertTrue(a, a.contains("(so today is Saturday), 3 days ago was Wednesday."));
    }

    @Test
    public void statementsThatAgreeAreLeftAlone() {
        assertNull(Premises.clash("If today is Monday and tomorrow is Tuesday, what day was yesterday?"));
        assertNull(Premises.clash("Today is Friday. What day is it in 3 days?"));
        assertNull(Premises.clash("What is the capital of France?"));
    }

    @Test
    public void yesterdayAndTomorrowToo() {
        String a = Premises.clash("Yesterday was Sunday and tomorrow is Friday. What day is today?");
        assertTrue(a, a.contains("Those can't both be true"));
        assertTrue(a, a.contains("today is Monday") || a.contains("Monday"));
    }
}
