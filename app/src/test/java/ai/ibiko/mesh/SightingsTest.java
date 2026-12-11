package ai.ibiko.mesh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import ai.ibiko.agent.CodingLessons;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.junit.Test;

/** Facts from other Ibikos are counted once per installation; coding lessons pass between them, never passed on twice. */
public class SightingsTest {
    @Test
    public void oneIbikoSayingItTwiceCountsOnce() throws Exception {
        File f = new File(Files.createTempDirectory("sight").toFile(), "s.tsv");
        Sightings s = new Sightings(f);
        assertEquals(1, s.saw("Capital of Delta State?", "Asaba", "aaaa"));
        assertEquals(1, s.saw("capital of delta state", "Asaba.", "aaaa"));
        assertEquals(2, s.saw("Capital of Delta State?", "Asaba", "bbbb"));
        assertEquals(1, s.saw("Capital of Delta State?", "Warri", "cccc"));
        assertEquals(2, new Sightings(f).count("capital of delta state", "asaba"));
    }

    @Test
    public void lessonsShareOnlyTheirOwnFixes() throws Exception {
        CodingLessons l = new CodingLessons(null);
        l.learn("gradle: Could not resolve androidx.core", "added google() to repositories");
        l.learn("javac: cannot find symbol Foo", "imported a.b.Foo" + CodingLessons.FROM + "Warri");
        List<String[]> all = l.about("", 10);
        assertEquals(1, all.size());
        assertEquals("added google() to repositories", all.get(0)[1]);
        assertEquals(1, l.about("gradle", 10).size());
        assertTrue(l.about("kotlin", 10).isEmpty());
        assertNull(l.recall("nothing"));
    }
}
