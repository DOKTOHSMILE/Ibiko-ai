package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.Test;

public class MemoryTrailTest {
    @Test
    public void keepsOnlyTheLastLines() throws Exception {
        File f = File.createTempFile("trail", ".txt");
        f.delete();
        for (int i = 0; i < MemoryTrail.KEEP + 5; i++) {
            MemoryTrail.add(f, "line " + i);
        }
        List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
        assertEquals(MemoryTrail.KEEP, lines.size());
        assertEquals("line " + (MemoryTrail.KEEP + 4), lines.get(lines.size() - 1));
        assertTrue(lines.get(0).equals("line 5"));
        f.delete();
    }

    @Test
    public void namesTheAppsOwnThreads() throws Exception {
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(2000);
            } catch (InterruptedException ignored) {
                // done
            }
        }, "ibiko-campaign-work");
        t.start();
        try {
            assertTrue(MemoryTrail.threads().contains("ibiko-campaign-work"));
        } finally {
            t.interrupt();
        }
    }
}
