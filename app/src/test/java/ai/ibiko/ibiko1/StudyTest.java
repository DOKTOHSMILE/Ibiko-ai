package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/** Three thousand facts, studied and recalled on the phone's own storage. No weights are trained. */
public class StudyTest {
    @Test
    public void threeThousandCapitalsAreRecalledAndACorrectionWins() throws Exception {
        File dir = Files.createTempDirectory("study").toFile();
        Study study = Study.of(dir);
        int n = 3000;
        StringBuilder book = new StringBuilder();
        for (int i = 0; i < n; i++) {
            book.append("The capital of City").append(i).append(" is Name").append(i).append(". ");
        }
        long start = System.nanoTime();
        int kept = study.take(book.toString(), Study.LOCAL);
        long studiedMs = (System.nanoTime() - start) / 1_000_000L;
        assertEquals(n, kept);
        int hit = 0;
        start = System.nanoTime();
        for (int i = 0; i < n; i++) {
            String said = study.recall("What is the capital of City" + i + "?");
            if (said != null && said.matches("(?s).*\\bName" + i + "\\b.*") && !said.matches("(?s).*\\bName" + i + "\\d\\b.*")) {
                hit++;
            }
        }
        long recalledMs = (System.nanoTime() - start) / 1_000_000L;
        assertEquals("studied " + n + " in " + studiedMs + " ms and recalled them in " + recalledMs + " ms, hit " + hit, n, hit);
        assertNull(study.recall("What is the capital of Nowhere?"));
        study.take("The capital of City0 is RightName.", Study.USER);
        String corrected = study.recall("What is the capital of City0?");
        assertTrue(corrected, corrected != null && corrected.contains("RightName"));
        assertTrue("a phone studies this without a training machine", studiedMs < 5000 && recalledMs < 15000);

        File air = new File(dir, "air");
        air.mkdirs();
        Files.write(new File(air, "broadcast.txt").toPath(),
                "Ada left the town because the farm had failed.\n".getBytes(StandardCharsets.UTF_8));
        assertEquals(1, study.listen(air));
        assertEquals(0, study.listen(air)); // the same file is not studied twice
        String why = study.recall("Why did the farm fail?");
        assertTrue(why, why != null && why.toLowerCase().contains("farm") && why.toLowerCase().contains("fail"));
        String page = "Lagos is a city. The capital of Ghana is Accra. Accra is on the coast.";
        assertNull(study.keep("What is the capital of Ghana?", "Lagos is a city on the coast."));
        String fromWeb = study.keep("What is the capital of Ghana?", page);
        assertTrue(fromWeb, fromWeb != null && fromWeb.contains("Accra") && !fromWeb.contains("Lagos"));
        study.take("The capital of Ghana is Kumasi.", Study.USER);
        String yours = study.recall("What is the capital of Ghana?");
        assertTrue(yours, yours != null && yours.contains("Kumasi"));
    }

    @Test
    public void twoPagesThatDisagreeAreBothSaidAndACurrentFactExpires() throws Exception {
        File dir = Files.createTempDirectory("disagree").toFile();
        Study study = Study.of(dir);
        study.take("The capital of Ghana is Accra.", Study.WEB);
        study.take("The capital of Ghana is Kumasi.", Study.WEB);
        String both = study.recall("What is the capital of Ghana?");
        assertTrue(both, both != null && both.contains("disagree") && both.contains("Accra") && both.contains("Kumasi"));
        study.take("The capital of Ghana is Accra.", Study.USER);
        String yours = study.recall("What is the capital of Ghana?");
        assertTrue(yours, yours != null && yours.contains("Accra") && !yours.toLowerCase().contains("disagree"));

        File oldDir = Files.createTempDirectory("stale").toFile();
        Study old = Study.of(oldDir);
        long today = java.time.LocalDate.now().toEpochDay();
        old.studied("Bola Tinubu is the president of Nigeria.", Study.WEB, today - 400);
        assertNull(old.recall("Who is the current president of Nigeria?", today));
        String still = old.recall("Who is the president of Nigeria?", today);
        assertTrue(still, still != null && still.toLowerCase().contains("tinubu"));
        old.studied("Bola Tinubu is the president of Nigeria.", Study.WEB, today);
        String fresh = old.recall("Who is the current president of Nigeria?", today);
        assertTrue(fresh, fresh != null && fresh.toLowerCase().contains("tinubu"));
    }

    @Test
    public void aReasonInTheNextSentenceIsKeptAndAnUnrelatedOneIsNot() throws Exception {
        File dir = Files.createTempDirectory("reason").toFile();
        Study study = Study.of(dir);
        study.take("The harvest failed. The rain had stopped for that harvest.", Study.LOCAL);
        String why = study.recall("Why did the harvest fail?");
        assertTrue(why, why != null && why.toLowerCase().contains("rain") && why.toLowerCase().contains("harvest"));
        String what = study.recall("What failed in the harvest?");
        assertTrue(what, what != null && !what.toLowerCase().contains("rain"));

        File other = Files.createTempDirectory("unrelated").toFile();
        Study loose = Study.of(other);
        loose.take("The harvest failed. Lagos is a coastal city.", Study.LOCAL);
        String alone = loose.recall("Why did the harvest fail?");
        assertTrue(alone, alone != null && alone.toLowerCase().contains("harvest") && !alone.toLowerCase().contains("lagos"));
    }
}
