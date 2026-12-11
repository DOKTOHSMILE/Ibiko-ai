package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Audit findings 146, 148, 150: comments in strings, -ing verbs, and "not" in its own clause. */
public class AuditWordsTest {
    @Test
    public void ingBases() {
        assertEquals("close", ai.ibiko.ibiko1.language.Pragmatics.baseOf("closing"));
        assertEquals("run", ai.ibiko.ibiko1.language.Pragmatics.baseOf("running"));
        assertEquals("open", ai.ibiko.ibiko1.language.Pragmatics.baseOf("opening"));
        assertEquals("make", ai.ibiko.ibiko1.language.Pragmatics.baseOf("making"));
        assertEquals("help", ai.ibiko.ibiko1.language.Pragmatics.baseOf("helping"));
    }

    @Test
    public void commentsOutsideStrings() {
        assertEquals("SET x = \"http://example.com\" ", ai.ibiko.ibiko1.ibl.Ibl.withoutComment("SET x = \"http://example.com\" // note"));
    }

    @Test
    public void notInItsOwnClause() {
        String s = "It improves productivity but is not for everyone";
        assertFalse(ai.ibiko.ibiko1.ideas.Opinion.negatedAt(s, 3, 11));
        assertTrue(ai.ibiko.ibiko1.ideas.Opinion.negatedAt(s, 40, 48));
    }
}
