package ai.ibiko.brain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/** Parsed once until the file changes; each reader gets its own copy. */
public class JsonCacheTest {
    private static void write(File f, String s) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), s.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING); // as the stores save
    }

    @Test
    @SuppressWarnings("unchecked")
    public void readsAgainOnlyWhenTheFileChanges() throws Exception {
        File f = new File(Files.createTempDirectory("jc").toFile(), "a.json");
        write(f, "{\"n\":[1,2]}");
        int[] reads = {0};
        JsonCache.Bytes counting = x -> {
            reads[0]++;
            return Files.readAllBytes(x.toPath());
        };
        Map<String, Object> a = (Map<String, Object>) JsonCache.parse(f, counting);
        Map<String, Object> b = (Map<String, Object>) JsonCache.parse(f, counting);
        assertEquals(1, reads[0]);
        assertNotSame(a, b);
        ((List<Object>) a.get("n")).add(3); // a reader changing its copy
        assertEquals(2, ((List<Object>) ((Map<String, Object>) JsonCache.parse(f, counting)).get("n")).size());

        write(f, "{\"n\":[9,8]}"); // same size, new file
        Map<String, Object> c = (Map<String, Object>) JsonCache.parse(f, counting);
        assertEquals(2, reads[0]);
        assertEquals(9.0, ((Number) ((List<Object>) c.get("n")).get(0)).doubleValue(), 0);
    }
}
