package ai.ibiko.turn;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Ibiko's name as speech recognition hears it, and the ways people call for Ibiko. */
public class NamesTest {
    @Test
    public void hearsIbiko() {
        assertEquals("bring Ibiko", Names.normalize("bring ebiko"));
        assertEquals("ibiko", Names.switchTarget("talk to Ibiko"));
        assertNull(Names.switchTarget("what is the capital of France"));
        TurnRoute r = LocalTurn.route("switch to Ibiko", "create");
        assertTrue(r.switchOnly);
        assertEquals("ibiko", r.lines.get(0).agent);
    }

    @Test
    public void readsYesAndNo() {
        assertEquals(Boolean.TRUE, Names.yesNo("Yes, Ibiko"));
        assertEquals(Boolean.TRUE, Names.yesNo("that's right"));
        assertEquals(Boolean.FALSE, Names.yesNo("no, I meant my sister"));
        assertNull(Names.yesNo("okay tell me a joke"));
        assertNull(Names.yesNo("what is the time"));
    }
}
