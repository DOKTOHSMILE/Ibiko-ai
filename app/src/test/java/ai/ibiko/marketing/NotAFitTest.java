package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import ai.ibiko.brain.MiniJson;

/** "Not a fit": the person leaves Leads and the follow-up list, stays among all customers, and the mark is saved. */
public class NotAFitTest {
    @Test
    public void leavesLeadsAndFollowUpsAndIsSaved() {
        long now = 1_800_000_000_000L;
        Customer far = new Customer();
        far.id = "far";
        far.name = "Tunde";
        far.heard("how much? I'm in Kano, can you deliver", now - 10 * 86_400_000L);
        Customer near = new Customer();
        near.id = "near";
        near.name = "Ada";
        near.heard("how much? it's too expensive", now - 10 * 86_400_000L);
        List<Customer> all = new ArrayList<Customer>(Arrays.asList(far, near));
        assertEquals(2, Inbox.list(all, Inbox.Tab.LEADS).size());
        assertEquals(2, Readiness.stalled(all, now, null).size());

        far.notFit = true;
        assertEquals(1, Inbox.list(all, Inbox.Tab.LEADS).size());
        assertEquals("Ada", Inbox.list(all, Inbox.Tab.LEADS).get(0).name);
        assertEquals(1, Readiness.stalled(all, now, null).size());
        assertEquals("still a customer card", 2, Inbox.list(all, Inbox.Tab.ALL).size());
        String card = Inbox.card(far);
        assertTrue(card, card.contains("\nNot a fit") && !card.contains("ready to buy"));

        Customer back = Customer.of(MiniJson.parse(MiniJson.write(far.json())));
        assertTrue("saved", back.notFit);
        assertEquals("an old card without the field is a fit", false, Customer.of(MiniJson.parse("{\"id\":\"x\"}")).notFit);
    }
}
