package ai.ibiko;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

/** Only confirmed, impersonal facts on the subject leave the phone. */
public class MeshTurnsTest {
    @Test
    public void personalFactsAreNeverShared() throws Exception {
        java.io.File f = java.io.File.createTempFile("knowledge", ".tsv");
        f.delete();
        ai.ibiko.ibiko1.Knowledge k = new ai.ibiko.ibiko1.Knowledge(f);
        k.confirm("When is cassava planted?", "At the start of the rains.");
        k.confirm("What is my wife's name for cassava?", "Ada");
        k.confirm("What is the capital of Ghana?", "Accra");
        k.learnUnchecked("How long does cassava take to grow?", "Nine months.");
        List<String[]> out = MeshTurns.sharable(k.confirmed(), "cassava");
        assertEquals(1, out.size());
        assertEquals("At the start of the rains.", out.get(0)[1]);
        assertEquals(0, MeshTurns.sharable(k.confirmed(), "it").size());
        f.delete();
    }
}
