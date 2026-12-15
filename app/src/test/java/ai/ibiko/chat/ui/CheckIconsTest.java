package ai.ibiko.chat.ui;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Checks are image icons (Ui.mark, ic_check, ic_circle_empty), never a check or ring character in the app's words. */
public class CheckIconsTest {
    private static final String MARKS = "✓✔✅☑☐○◉";

    @Test
    public void noTextChecksInCodeOrLayouts() throws Exception {
        List<String> found = new ArrayList<>();
        scan(new File("src/main/java"), found);
        scan(new File("src/main/res"), found);
        assertTrue("text checks left: " + found, found.isEmpty());
    }

    private static void scan(File f, List<String> found) throws Exception {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                scan(k, found);
            }
            return;
        }
        String name = f.getName();
        if (!name.endsWith(".java") && !name.endsWith(".xml")) {
            return;
        }
        int n = 0;
        for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            n++;
            String t = line.trim();
            if (t.startsWith("*") || t.startsWith("/*") || t.startsWith("//") || t.startsWith("<!--")) {
                continue; // a comment may name the characters
            }
            int cut = line.indexOf("//");
            String code = cut >= 0 && !line.substring(0, cut).contains("\"") ? line.substring(0, cut) : line;
            String lower = code.toLowerCase(java.util.Locale.ROOT);
            boolean escaped = lower.contains("\\u2713") || lower.contains("\\u2714") || lower.contains("\\u2705")
                    || lower.contains("\\u25cb") || lower.contains("\\u2611") || lower.contains("&#x2713;") || lower.contains("&#10003;");
            boolean raw = false;
            for (char ch : MARKS.toCharArray()) {
                raw |= code.indexOf(ch) >= 0;
            }
            if (escaped || raw) {
                found.add(name + ":" + n);
            }
        }
    }
}
