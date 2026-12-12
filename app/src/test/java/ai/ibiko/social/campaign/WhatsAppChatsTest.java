package ai.ibiko.social.campaign;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WhatsAppChatsTest {
    @Test
    public void theSameMessageShownAgainIsNotNew() {
        Funnel.Chat ch = new Funnel.Chat();
        long t = 1_000_000L;
        ch.log.add(new String[]{"them", "How much is the  blue one?", String.valueOf(t)});
        assertTrue(WhatsAppChats.again(ch, "How much is the blue one?", t + 60_000));
        assertFalse(WhatsAppChats.again(ch, "And the red one?", t + 60_000));
        assertFalse(WhatsAppChats.again(ch, "How much is the blue one?", t + WhatsAppChats.SAME_MESSAGE_MS + 1));
        ch.log.add(new String[]{"us", "It's ₦15,000.", String.valueOf(t + 1000)});
        assertFalse(WhatsAppChats.again(ch, "How much is the blue one?", t + 2000)); // answered: asked again
    }
}
