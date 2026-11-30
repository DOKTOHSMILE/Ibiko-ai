package ai.ibiko;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Android's regular expressions (ICU) reject some flags the desktop JVM accepts; a pattern compiled in a class's
 * static fields with one crashed 0.99.726 at start-up on every phone, and no JVM test could see it. Every source file
 * is read for them here.
 */
public class AndroidRegexTest {
    @Test
    public void noRegexFlagAndroidRejects() throws IOException {
        Path root = Paths.get("src/main/java");
        if (!Files.isDirectory(root)) {
            root = Paths.get("app/src/main/java");
        }
        List<String> found = new ArrayList<String>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                if (s.contains("UNICODE_CHARACTER_CLASS") || s.contains("(?U)")) {
                    found.add(p.toString());
                }
            }
        }
        assertTrue("UNICODE_CHARACTER_CLASS / (?U) throws on Android: " + found, found.isEmpty());
    }
}
