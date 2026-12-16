package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import ai.ibiko.brain.MiniJson;
import org.junit.Test;

public class ToneSongTest {
    private static final String SONG = "{\"bpm\":96,\"instruments\":{\"keys\":{\"type\":\"PolySynth\",\"voice\":\"FMSynth\"}},"
            + "\"tracks\":[{\"instrument\":\"keys\",\"loop\":\"1m\",\"notes\":[[\"0:0:0\",[\"A3\",\"C4\"],\"2n\"]]}]}";

    @Test
    public void aSongWithAToneInstrumentAndNotesIsPlayable() {
        assertTrue(ToneSong.playable(MiniJson.parse(SONG)));
    }

    @Test
    public void unknownInstrumentsOrNoNotesAreNotPlayable() {
        assertFalse(ToneSong.playable(MiniJson.parse(SONG.replace("PolySynth", "eval"))));
        assertFalse(ToneSong.playable(MiniJson.parse(SONG.replace("[[\"0:0:0\",[\"A3\",\"C4\"],\"2n\"]]", "[]"))));
        assertFalse(ToneSong.playable(MiniJson.parse("{\"tempo\":100,\"parts\":[]}")));
    }

    @Test
    public void thePageCarriesTheSongAsDataAndCannotBeClosedEarly() {
        String page = ToneSong.page(SONG.replace("\"keys\":{", "\"keys\":{\"x\":\"</script><script>alert(1)</script>\","), 500);
        assertFalse(page.contains("</script><script>alert(1)"));
        assertTrue(page.contains(ToneSong.LIBRARY));
        assertTrue(page.contains("secs=180.0;")); // capped
        assertEquals(1, page.split("id=\"song\"").length - 1);
    }

    @Test
    public void aDirectorsToneSongIsKeptOnThePlan() {
        String reply = DirectedLookTest.REPLY.replace("\"scenes\":", "\"sound\":" + SONG + ",\"scenes\":");
        VideoPlan p = VideoPlan.of(reply, AdPosterTest.land().brief, 20, VideoPlan.FORMATS[0]);
        assertTrue(p.sound.contains("PolySynth"));
        assertTrue(VideoPlan.read(p.json()).sound.contains("PolySynth"));
    }
}
