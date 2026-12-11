package ai.ibiko.brain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.TimeZone;

import org.junit.Before;
import org.junit.Test;

import ai.ibiko.turn.TurnLine;

public class ThoughtsAndLearningTest {
    private File dir;
    private OfflineBrain brain;

    private static KnowledgePack withDictionary() throws Exception {
        String dict = new String(Files.readAllBytes(ai.ibiko.PlainAsset.of("knowledge/shards/dictionary_en.json").toPath()),
                StandardCharsets.UTF_8);
        return TestPack.load().merge(KnowledgePack.parse(dict));
    }

    @Before
    public void setUp() throws Exception {
        dir = TestPack.tempDir();
        brain = new OfflineBrain(withDictionary(), new LearningJournal(dir), () -> 1793007000000L, TimeZone.getTimeZone("UTC"));
    }

    private static String thought(BrainAnswer a) {
        for (TurnLine l : a.lines) {
            if ("THINK".equals(l.cue) && l.text != null) {
                return l.text;
            }
        }
        return null;
    }

    @Test
    public void dictionaryIsLarge() throws Exception {
        KnowledgePack p = withDictionary();
        assertTrue(p.wordCount() > 20000);
        assertNotNull(p.word("beautiful"));
    }

    @Test
    public void definesWordsWithEndingsAndSynonyms() {
        BrainAnswer a = brain.respond("what does beautiful mean", "create");
        assertTrue(a.spoken(), a.spoken().startsWith("Beautiful means "));
        assertEquals("Let me check my dictionary.", thought(a));
        assertTrue(brain.respond("define running", "talk").spoken().startsWith("Run"));
        assertTrue(brain.respond("another word for quickly", "talk").spoken().contains("rapidly"));
    }

    @Test
    public void thinksAloudAndCanStop() {
        BrainAnswer a = brain.respond("what is the capital of Nigeria", "talk");
        assertEquals("Let me look through what I know.", thought(a));
        assertNotNull(thought(brain.respond("what is 6 times 7", "talk")));
        assertEquals("THOUGHTS_OFF", brain.respond("stop thinking aloud", "talk").command);
        assertEquals(null, thought(brain.respond("what is 6 times 7", "talk")));
    }

    @Test
    public void learnsGeneralFactsAndAnswersToUnknownQuestions() throws Exception {
        assertTrue(brain.respond("remember that the speed limit in town is 50 km per hour", "talk").spoken().startsWith("Noted"));
        BrainAnswer r = brain.respond("what is the speed limit in town", "talk");
        assertEquals("50 km per hour.", r.spoken());
        assertEquals("I remember you taught me this.", thought(r));

        BrainAnswer unknown = brain.respond("who won the 2026 town football cup", "talk");
        assertTrue(unknown.needsOnline);
        brain.respond("the answer is Sapele United", "talk");
        OfflineBrain again = new OfflineBrain(withDictionary(), new LearningJournal(dir), () -> 1L, TimeZone.getTimeZone("UTC"));
        assertEquals("Sapele United.", again.respond("who won the 2026 town football cup", "talk").spoken());
    }

    @Test
    public void correctionsOverrideThePack() {
        assertTrue(brain.respond("what is the largest ocean", "talk").spoken().contains("Pacific"));
        brain.respond("no, it's the Pacific Ocean, covering about a third of the planet", "talk");
        assertTrue(brain.respond("what is the largest ocean", "talk").spoken().contains("third of the planet"));
    }

    @Test
    public void nearestMeaningPivot() {
        // "biggest" is not a key; the dictionary links it to "largest"
        BrainAnswer a = brain.respond("which is the biggest planet", "talk");
        assertTrue(a.spoken(), a.spoken().contains("Jupiter"));
    }

    @Test
    public void syncCommands() {
        BrainAnswer set = brain.respond("connect to server https://ibiko.example.com", "talk");
        assertEquals("SERVER_SET", set.command);
        assertEquals("https://ibiko.example.com", set.commandValue);
        assertEquals(null, brain.respond("connect to server http://insecure.example.com", "talk").command);
        brain.respond("remember that the market opens at 7", "talk");
        BrainAnswer up = brain.respond("upload what you learned", "talk");
        assertEquals("SYNC_NOW", up.command);
        assertTrue(up.spoken().contains("1 thing"));
        assertTrue(brain.respond("sync status", "talk").spoken().contains("waiting to upload"));
        brain.respond("stop sharing", "talk");
        assertTrue(brain.respond("sync status", "talk").spoken().contains("Sharing is off"));
    }
}
