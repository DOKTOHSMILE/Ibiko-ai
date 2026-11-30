package ai.ibiko.ibiko1;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** "I'm good thanks," after "How about you?" is answered like a person, not with "Noted." */
public class SmallTalkTest {
    @Test
    public void howThePilotIsAndThanksAreAnswered() {
        for (String s : new String[]{"I'm good thanks,", "I'm fine", "Doing well, thank you!", "not bad", "I dey kampe", "Great thanks"}) {
            String r = Ibiko1.smallTalk(s);
            assertTrue(s + " → " + r, r != null && r.startsWith("Glad to hear it"));
        }
        assertTrue(Ibiko1.smallTalk("I'm so tired today").startsWith("Sorry to hear that"));
        assertTrue(Ibiko1.smallTalk("Thank you so much").startsWith("You're welcome"));
        assertTrue(Ibiko1.smallTalk("not so good").startsWith("Sorry"));
        // statements of fact still go on to be learned
        assertNull(Ibiko1.smallTalk("Abuja is the capital of Nigeria"));
        assertNull(Ibiko1.smallTalk("Good morning, what is the capital of Ghana?"));
        assertNull(Ibiko1.smallTalk("The film was good"));
    }
}
