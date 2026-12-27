package ai.ibiko.ibiko1.neural;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

/** Ibiko's own generator: it writes only from sentences it was given, and it stops before a clause that does not answer. */
public class OwnVoiceTest {
    @Test
    public void itWritesTheClauseThatAnswersAndDoesNotInvent() {
        String known = "Ada left the town because the farm had failed. The road out of the town was long and the sun was hot.";
        String said = OwnVoice.write("Why did the farm fail?", Arrays.asList(known), 40);
        assertTrue(said, said != null && said.toLowerCase().contains("farm") && said.toLowerCase().contains("because"));
        assertTrue(said, !said.toLowerCase().contains("sun"));
        assertNull(OwnVoice.write("What is the capital of Ghana?", Arrays.asList(known), 40));
        assertNull(OwnVoice.write("Why?", Collections.<String>emptyList(), 40));
    }

    @Test
    public void itStopsAtTheWordLimit() {
        String said = OwnVoice.write("Where is the market?", Arrays.asList("The market sits beside the river and the old bridge."), 3);
        assertEquals("The market sits", said);
        String framed = OwnVoice.write("Why did the farm fail?", Arrays.asList("because the farm had failed."), 20);
        assertEquals("Because the farm had failed.", framed);
        String when = OwnVoice.write("When was FarmLink started?",
                Arrays.asList("After working at a bank, she started FarmLink in 2014. The road was long."), 40);
        assertTrue(when, when != null && when.contains("2014") && !when.toLowerCase().contains("bank"));
        assertEquals("In 2014.", OwnVoice.write("When was 2014?", Arrays.asList("2014, and the road was long."), 8));
        assertEquals("At the market.", OwnVoice.write("Where is the market?", Arrays.asList("the market, and the road was long."), 8));
        assertEquals("The text does not say.", OwnVoice.speak("What did she eat?", "The text does not say."));
        String husband = OwnVoice.speak("Who is her husband?", "She lives in Lagos with her husband, Tunde, and their two children.");
        assertTrue(husband, husband.contains("Tunde") && !husband.toLowerCase().contains("children"));
    }
}
