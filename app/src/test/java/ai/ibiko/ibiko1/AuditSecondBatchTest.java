package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/** Audit findings 95 and 97: measures keep their sign, names keep their s, and a bad JSON escape is the parser's own error. */
public class AuditSecondBatchTest {
    @Test
    public void measuresKeepTheirSign() {
        assertTrue(Facts.apart("-10 °C", "10 °C") > 1);
        assertEquals(0, Facts.apart("10 km", "10 km"), 1e-9);
    }

    @Test
    public void namesKeepTheirS() {
        assertFalse(Facts.same("James", "Jame"));
        assertTrue(Facts.same("the cats", "cat"));
    }

    @Test
    public void aBadUnicodeEscapeIsAParseError() {
        try {
            Json.parse("\"\\uZZZZ\"");
            fail();
        } catch (IllegalArgumentException expected) {
            assertFalse(expected instanceof NumberFormatException);
        }
    }
}
