package ai.ibiko.ibiko1.formulas;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Audit finding 84: "twenty twenty-four" is a year, "twenty one" is twenty-one. */
public class AuditNumbersTest {
    @Test
    public void yearPairs() {
        assertEquals(2024, NumberSense.words("twenty twenty-four"), 0);
        assertEquals(1960, NumberSense.words("nineteen sixty"), 0);
        assertEquals(21, NumberSense.words("twenty one"), 0);
    }
}
