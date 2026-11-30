package ai.ibiko.ibiko1;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** "I'm good thanks," after "How about you?" is answered like a person, not with "Noted." */
public class SmallTalkTest {
    @Test
    public void howThePilotIsAndThanksAreAnswered() {
        for (String s : new String[]{"I'm good thanks,", "I'm fine", "Doing well, thank you!", "not bad", "I dey kampe", "Great thanks"}) {
            String r = SmallTalk.statement(s);
            assertTrue(s + " → " + r, r != null && (r.startsWith("Glad to hear it") || r.startsWith("Correct")));
        }
        assertTrue(SmallTalk.statement("I'm so tired today").startsWith("Sorry to hear that"));
        assertTrue(SmallTalk.statement("Thank you so much").startsWith("You're welcome"));
        assertTrue(SmallTalk.statement("not so good").startsWith("Sorry"));
        // statements of fact still go on to be learned
        assertNull(SmallTalk.statement("Abuja is the capital of Nigeria"));
        assertNull(SmallTalk.statement("Good morning, what is the capital of Ghana?"));
        assertNull(SmallTalk.statement("The film was good"));
    }
}
