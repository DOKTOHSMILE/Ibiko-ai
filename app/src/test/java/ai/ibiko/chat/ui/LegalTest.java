package ai.ibiko.chat.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;

public class LegalTest {
    private static String asset(String name) throws Exception {
        return new String(Files.readAllBytes(Paths.get("src/main/assets/legal/" + name + ".html")), StandardCharsets.UTF_8);
    }

    @Test
    public void everyDetailIsFilledIn() throws Exception {
        for (String n : new String[] {Legal.PRIVACY, Legal.TERMS}) {
            String page = Legal.fill(asset(n));
            assertFalse(n + " has a detail left unfilled", page.contains("{{"));
            assertTrue(page.contains(Legal.DATE));
            assertTrue(page.contains("Capital Oracle Projects"));
            assertTrue(page.contains("08114242536"));
        }
    }

    @Test
    public void theTermsCoverWhatAUserTakesOnByAutomatingTheirAccounts() throws Exception {
        String terms = asset(Legal.TERMS);
        assertTrue(terms.contains("not professional advice"));
        assertTrue(terms.contains("suspend or close"));
        assertTrue(terms.contains("not affiliated with"));
    }
}
