package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The model chooses each video's music, colours and backdrops, and each poster's colours; Ibiko's own choice is the fallback. */
public class DirectedLookTest {
    static final String REPLY = "{\"title\":\"Land\",\"concept\":\"c\",\"mood\":\"upbeat\",\"cta\":\"Call us\","
            + "\"music\":{\"groove\":\"Highlife\",\"tempo\":\"104 bpm\"},\"colours\":[\"#0B1D12\",\"#2e7d32\",\"#f9a825\"],"
            + "\"scenes\":[{\"seconds\":5,\"picture\":\"a green estate\",\"text\":\"Own land\",\"backdrop\":\"rings\"},"
            + "{\"seconds\":5,\"picture\":\"a family\",\"backdrop\":\"lasers\"}]}";

    @Test
    public void theDirectorChoosesTheMusicColoursAndBackdrops() {
        Campaign.Brief b = AdPosterTest.land().brief;
        VideoPlan p = VideoPlan.of(REPLY, b, 20, VideoPlan.FORMATS[0]);
        assertEquals("highlife", p.groove);
        assertEquals(104, p.tempo);
        assertEquals(java.util.Arrays.asList("#0b1d12", "#2e7d32", "#f9a825"), p.colours);
        assertEquals("rings", p.scenes.get(0).backdrop);
        assertEquals("a backdrop Ibiko can't draw is left to Ibiko", "", p.scenes.get(1).backdrop);
        VideoPlan kept = VideoPlan.read(p.json());
        assertEquals("highlife", kept.groove);
        assertEquals(104, kept.tempo);
        assertEquals(p.colours, kept.colours);
        assertEquals("rings", kept.scenes.get(0).backdrop);
    }

    @Test
    public void aCalmGrooveMakesACalmVideoAndAnUnknownOneIsIgnored() {
        Campaign.Brief b = AdPosterTest.land().brief;
        VideoPlan calm = VideoPlan.of(REPLY.replace("Highlife", "piano"), b, 20, VideoPlan.FORMATS[0]);
        assertEquals("calm", calm.mood);
        VideoPlan odd = VideoPlan.of(REPLY.replace("Highlife", "opera"), b, 20, VideoPlan.FORMATS[0]);
        assertEquals("", odd.groove);
        assertEquals(0, odd.tempo);
        VideoPlan none = VideoPlan.of(REPLY.replace("\"colours\":[\"#0B1D12\",", "\"colours\":["), b, 20, VideoPlan.FORMATS[0]);
        assertTrue("two colours aren't a set of three", none.colours.isEmpty());
    }

    @Test
    public void theMusicPlaysTheChosenGrooveAndTempo() {
        ClipMusic.Tune t = new ClipMusic.Tune(false, 9, "afro", 110);
        assertEquals("afro", t.name(false));
        assertEquals(110, t.bpm, 0.01);
        ClipMusic.Tune seeded = new ClipMusic.Tune(false, 9, "", 0);
        assertTrue(seeded.bpm >= 98 && seeded.bpm < 126);
        short[] a = ClipMusic.compose(ClipMusic.UPBEAT, 2, 9, "log drum", 112), c = ClipMusic.compose(ClipMusic.UPBEAT, 2, 9, "pop", 112);
        assertFalse("a different groove is different music", java.util.Arrays.equals(a, c));
        assertTrue(java.util.Arrays.equals(a, ClipMusic.compose(ClipMusic.UPBEAT, 2, 9, "log drum", 112)));
    }

    static final String SCORE = "{\"tempo\":108,\"swing\":0.15,\"chords\":[\"Am7\",\"Fmaj9\",\"C/E\",\"G\"],"
            + "\"drums\":{\"kick\":\"x...x...x..x....\",\"talking drum\":\"..o..x....o..x..\",\"shekere\":\"oxoxoxoxoxoxoxox\"},"
            + "\"parts\":[{\"name\":\"bass\",\"play\":\"root\",\"octave\":2,\"pattern\":\"x--x..x.x--x....\",\"sound\":{\"wave\":\"saw\",\"bright\":0.2}},"
            + "{\"name\":\"keys\",\"play\":\"chord\",\"octave\":4,\"pattern\":\"..x...x...x...x.\",\"sound\":{\"wave\":\"organ\"}},"
            + "{\"name\":\"lead\",\"notes\":\"E5 - G5 . A5 - - . C6 B5 A5 . G5 - - .\",\"sound\":{\"wave\":\"pluck\",\"vibrato\":0.4}}]}";

    @Test
    public void theModelsOwnScoreIsPlayed() {
        MusicScore s = MusicScore.of(ai.ibiko.brain.MiniJson.parse(SCORE));
        assertEquals(108, s.tempo);
        assertEquals(4, s.chords.size());
        assertEquals(3, s.drums.size());
        assertEquals(3, s.parts.size());
        short[] a = s.play(3, 1);
        assertEquals(3 * ClipMusic.RATE * 2, a.length);
        int peak = 0;
        for (short v : a) {
            peak = Math.max(peak, Math.abs(v));
        }
        assertTrue("heard, not too loud: " + peak, peak > 15000 && peak < 30000);
        assertEquals("fades in from silence", 0, a[0]);
        short[] other = MusicScore.of(ai.ibiko.brain.MiniJson.parse(SCORE.replace("\"tempo\":108", "\"tempo\":84"))).play(3, 1);
        assertFalse("another score, other music", java.util.Arrays.equals(a, other));
        assertEquals(Integer.valueOf(69), MusicScore.note("A4"));
        assertEquals(Integer.valueOf(61), MusicScore.note("Db4"));
        assertEquals("[9, 0, 3, 7, 10]", java.util.Arrays.toString(MusicScore.chord("Am7")));
        assertEquals("[5, 0, 4, 7, 11, 14]", java.util.Arrays.toString(MusicScore.chord("Fmaj9")));
        assertEquals(null, MusicScore.of(ai.ibiko.brain.MiniJson.parse("{\"tempo\":100}")));
    }

    @Test
    public void theModelsOwnDesignIsDrawn() {
        String json = "{\"background\":[\"#0B132B\",\"#3a506b\"],\"angle\":160,\"shapes\":[{\"shape\":\"star\",\"x\":80,\"y\":12,"
                + "\"size\":6,\"color\":\"#ffd166\",\"opacity\":0.8,\"motion\":\"spin\",\"count\":3},{\"shape\":\"ring\",\"color\":\"#5bc0be\"}]}";
        SceneDesign d = SceneDesign.of(ai.ibiko.brain.MiniJson.parse(json));
        assertEquals("linear-gradient(160deg,#0b132b,#3a506b)", d.css());
        String svg = d.svg(1080, 1350);
        assertTrue(svg.startsWith("<svg"));
        assertEquals("three stars and a ring", 4, svg.split("<g ").length - 1);
        assertTrue(svg.contains("<polygon") && svg.contains("<circle") && svg.contains("stroke='#5bc0be'"));
        float[] start = SceneDesign.at(d.shapes.get(0), 0, 0), later = SceneDesign.at(d.shapes.get(0), 0, 1);
        assertTrue("it spins", later[3] > start[3]);
        VideoPlan p = VideoPlan.of(REPLY.replace("\"scenes\"", "\"sound\":" + SCORE + ",\"design\":" + json + ",\"scenes\""),
                AdPosterTest.land().brief, 20, VideoPlan.FORMATS[0]);
        assertFalse(p.sound.isEmpty());
        assertFalse(p.design.isEmpty());
        VideoPlan kept = VideoPlan.read(p.json());
        assertEquals(108, MusicScore.of(ai.ibiko.brain.MiniJson.parse(kept.sound)).tempo);
        assertEquals(2, SceneDesign.of(ai.ibiko.brain.MiniJson.parse(kept.design)).shapes.size());
        assertTrue(VideoPlan.SYSTEM.contains("\"sound\":{\"tempo\"") && VideoPlan.SYSTEM.contains("\"design\":{\"background\""));
    }

    @Test
    public void aPosterTheModelWroteGoesOutOnlyWithTheBusinesssOwnWords() {
        String good = "<html><head><link href='https://fonts.googleapis.com/css2?family=Anton'><style>h1{color:#fff}</style></head>"
                + "<body><h1>Own Land In Lekki</h1><p>Call or WhatsApp: 0803 123 4567</p></body></html>";
        assertTrue(AdDirector.honestPoster(good, "Own land in Lekki", "0803 123 4567"));
        assertFalse("a web address", AdDirector.honestPoster(good.replace("</p>", " www.lekkiland.com</p>"), "Own land in Lekki", "08031234567"));
        assertFalse("an email", AdDirector.honestPoster(good.replace("</p>", " sales@lekki.ng</p>"), "Own land in Lekki", "08031234567"));
        assertFalse("a wrong number", AdDirector.honestPoster(good, "Own land in Lekki", "0809 999 0000"));
        assertFalse("the headline changed", AdDirector.honestPoster(good, "Buy land in Lekki", "08031234567"));
        assertFalse(AdDirector.honestPoster("", "x", ""));
        assertTrue(AdDirector.FOR_POSTERS.contains("No web address"));
    }

    @Test
    public void thePhotosFillTheBoxesTheModelLeftForThem() {
        String page = "<body><div data-photo=\"1\" style=\"position:absolute;left:40px;width:500px;height:600px;border-radius:50%\"></div>"
                + "<figure class='tilt' data-photo='2'> </figure><div data-photo=\"3\"></div><h1>Own land</h1></body>";
        String filled = AdDirector.fillSlots(page, java.util.Arrays.asList("/a/one.jpg", "/a/two.jpg"));
        assertTrue(filled.contains("style=\"overflow:hidden;position:absolute;left:40px"));
        assertTrue(filled.contains("<img src=\"/a/one.jpg\" style=\"width:100%;height:100%;object-fit:cover;display:block\"></div>"));
        assertTrue(filled.contains("data-photo='2' style=\"overflow:hidden\"><img src=\"/a/two.jpg\""));
        assertFalse("a box with no photo for it is taken out", filled.contains("data-photo=\"3\""));
        assertTrue(filled.contains("<h1>Own land</h1>"));
        assertTrue(AdDirector.slotsHow(2).contains("data-photo=\"2\""));
        assertEquals("", AdDirector.slotsHow(0));
    }

    @Test
    public void theDirectorIsAskedAgainForWhatItLeftOut() {
        final java.util.List<String> asks = new java.util.ArrayList<String>();
        final String[] replies = {"sorry", REPLY, REPLY.replace("\"scenes\"", "\"sound\":" + SCORE + ",\"design\":{\"background\":[\"#000000\"]},\"scenes\"")};
        VideoPlan p = VideoPlan.direct((sys, prompt, tokens) -> {
            asks.add(prompt);
            return replies[asks.size() - 1];
        }, "Make the video.", AdPosterTest.land().brief, 20, VideoPlan.FORMATS[0]);
        assertEquals(3, asks.size());
        assertTrue(asks.get(1).contains("No storyboard JSON came back"));
        assertTrue(asks.get(2).contains("no \"sound\" score") && asks.get(2).contains("no \"design\""));
        assertFalse(p.sound.isEmpty());
        assertFalse(p.design.isEmpty());
        assertEquals(null, VideoPlan.direct((sys, prompt, tokens) -> "no", "x", AdPosterTest.land().brief, 20, VideoPlan.FORMATS[0]));
        assertTrue(AdDirector.posterProblem("<body><h1>Other</h1></body>", "Own land", "").startsWith("The headline"));
    }

    @Test
    public void aPostersColoursComeFromThePlannerWhenTheBrandHasNone() {
        java.util.Map<String, Object> asked = ai.ibiko.brain.MiniJson.obj(ai.ibiko.brain.MiniJson.parse(
                "{\"style\":\"bold\",\"colors\":[\"#1B5E20\",\"#FFC107\"]}"));
        assertEquals(java.util.Arrays.asList("#1b5e20", "#ffc107"), AdPoster.askedColours(asked));
        assertTrue(AdPoster.askedColours(ai.ibiko.brain.MiniJson.obj(ai.ibiko.brain.MiniJson.parse("{\"colors\":[\"red\",\"#ffc107\"]}"))).isEmpty());
    }
}
