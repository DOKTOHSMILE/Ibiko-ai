package ai.ibiko.brain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class ActionsAndOnboardingTest {
    private OfflineBrain brain;

    @Before
    public void setUp() throws Exception {
        brain = TestPack.brain(TestPack.tempDir());
    }

    @Test
    public void shareAsksThenHandsOffOnYes() {
        BrainAnswer ask = brain.respond("post this on WhatsApp: Good morning everyone", "talk");
        assertTrue(ask.listenAfter);
        assertNull(ask.action);
        assertTrue(ask.spoken().contains("Shall I open WhatsApp"));
        assertTrue(ask.spoken().contains("Good morning everyone"));
        BrainAnswer yes = brain.respond("yes", "talk");
        assertNotNull(yes.action);
        assertEquals(PendingAction.Kind.SHARE, yes.action.kind);
        assertEquals("whatsapp", yes.action.app);
        assertEquals("Good morning everyone", yes.action.content);
        assertTrue(yes.spoken().contains("press send"));
    }

    @Test
    public void copyThatUsesLastAnswer() {
        brain.respond("what is the capital of Nigeria", "talk");
        BrainAnswer ask = brain.respond("copy that", "talk");
        assertTrue(ask.spoken().contains("Abuja"));
        BrainAnswer yes = brain.respond("go ahead", "talk");
        assertEquals(PendingAction.Kind.COPY, yes.action.kind);
        assertEquals("Copied. It's on your clipboard.", yes.spoken());
    }

    @Test
    public void noCancels() {
        brain.respond("share this: hello world", "create");
        BrainAnswer no = brain.respond("no", "create");
        assertNull(no.action);
        assertTrue(no.spoken().contains("Cancelled"));
        assertNull(brain.respond("yes", "create").action);
    }

    @Test
    public void moneyIsStillRefused() {
        BrainAnswer a = brain.respond("send 5000 naira to Tunde", "talk");
        assertNull(a.action);
        assertTrue(a.spoken().contains("Nothing was sent"));
    }

    @Test
    public void names() {
        assertEquals("Valentine", Onboarding.parseName("my name is valentine"));
        assertEquals("Val", Onboarding.parseName("I'm Val."));
        assertEquals("Ada Talk", Onboarding.parseName("Ada Talk"));
        assertNull(Onboarding.parseName("what is the weather today in Lagos"));
        assertNull(Onboarding.parseName("yes"));
        BrainAnswer r = brain.respond("call me Doktoh", "talk");
        assertEquals("Doktoh", r.newName);
        assertTrue(brain.respond("hello", "talk").spoken().contains("Doktoh"));
    }

    @Test
    public void drawingsMovesAndSettings() {
        BrainAnswer d = brain.respond("explain 3 plus 4", "create");
        assertNotNull(d.sketch);
        assertTrue(d.spoken().contains("7"));
        assertNotNull(brain.respond("draw a triangle", "talk").sketch);
        assertEquals("MUSIC_OFF", brain.respond("music off", "talk").command);
        // the movement engine: moves for a body Ibiko designs, in everyday words
        BrainAnswer pose = brain.respond("do a t-pose", "talk");
        assertEquals("POSE", pose.command);
        assertEquals("tpose", pose.commandValue);
        String[][] moves = {{"make it walk", "walk"}, {"can it dance", "dance"}, {"do 10 push ups", "pushups"},
                {"do a cartwheel", "cartwheel"}, {"make the robot jump", "jump"}, {"can you do a backflip?", "backflip"}};
        for (String[] m : moves) {
            BrainAnswer a = brain.respond(m[0], "talk");
            assertEquals(m[0], "POSE", a.command);
            assertEquals(m[0], m[1], a.commandValue);
        }
        assertTrue(!"POSE".equals(brain.respond("can you walk me through the steps", "talk").command));
        assertTrue(!"POSE".equals(brain.respond("can you run the numbers", "talk").command));
        assertTrue(!"POSE".equals(brain.respond("how do I run a business", "talk").command));
        assertNull(brain.respond("stop", "talk").command);
        assertNull(brain.respond("that's enough", "create").command);
        assertEquals("SELF_REPORT", brain.respond("what are you doing", "talk").command);
        assertEquals("FAVOURITES", brain.respond("what do I like", "talk").command);
        // a named picture is a photograph lookup, not a stored shape
        assertEquals("LOOKUP_PHOTO", brain.respond("draw the globe", "talk").command);
        assertEquals("globe", brain.respond("draw the globe", "talk").commandValue);
        assertEquals(null, brain.respond("can you draw a galaxy?", "talk").sketch);
        assertEquals("LOOKUP_PHOTO", brain.respond("draw a black hole", "create").command);
        assertEquals("LOOKUP_PHOTO", brain.respond("please draw the eiffel tower", "talk").command);
        // no face: the old face and body commands are gone
        for (String gone : new String[]{"show your face", "show your full body", "smile", "show me your skeleton", "make your skin darker"}) {
            BrainAnswer a = brain.respond(gone, "talk");
            assertTrue(gone, a.command == null || !a.command.matches("FACE_ON|BODY_ON|EXPRESSION|ANATOMY|LOOK"));
        }
    }
}
