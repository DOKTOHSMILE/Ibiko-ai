package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** Replies to comments: each labelled with what it answers; simple ones go out alone, the rest wait for a tap. */
public class InboxRepliesTest {
    @Test
    public void eachReplyIsLabelledAndTheModeDecidesWhatGoesAlone() {
        Campaign.Brief brief = new Campaign.Brief();
        brief.business = "Ada's Bakery";
        List<Prospector.Found> posts = Arrays.asList(new Prospector.Found("Tolu commented: how much is the red velvet?", "https://fb/1"),
                new Prospector.Found("Kemi commented: my cake arrived late and cold", "https://fb/2"),
                new Prospector.Found("Bayo commented: thank you, it was lovely!", "https://fb/3"));
        String reply = "{\"replies\":[{\"n\":1,\"reply\":\"The red velvet is \\u20a615,000. Chat with us to order!\",\"kind\":\"price\"},"
                + "{\"n\":2,\"reply\":\"We're so sorry, Kemi. Please message us so we can make it right.\",\"kind\":\"complaint\"},"
                + "{\"n\":3,\"reply\":\"Thank you, Bayo! See you again soon.\",\"kind\":\"Thanks\"}]}";
        List<Lead> got = Prospector.picks(reply, "replies", posts, brief, "facebook", false);
        assertEquals(3, got.size());
        assertEquals("price", got.get(0).topic);
        assertEquals("complaint", got.get(1).topic);
        assertEquals("thanks", got.get(2).topic);

        Campaign c = new Campaign();
        c.replyMode = "simple";
        assertFalse("a price the brief doesn't give waits for the person", Prospector.sendsAlone(c, got.get(0)));
        c.brief.offer = "Red velvet cake, \u20a615,000";
        assertTrue(Prospector.sendsAlone(c, got.get(0)));
        assertFalse(Prospector.sendsAlone(c, got.get(1))); // a complaint waits for the person
        assertTrue(Prospector.sendsAlone(c, got.get(2)));
        c.replyMode = "ask";
        assertFalse(Prospector.sendsAlone(c, got.get(0)));
        c.replyMode = "all";
        assertTrue(Prospector.sendsAlone(c, got.get(1)));
        assertEquals("other", Prospector.topic("gossip"));
    }
}
