package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class CustomerTest {
    private static final long DAY = 24 * 3600_000L;

    @Test
    public void readinessRisesWithBuyingWords() {
        Customer c = new Customer();
        c.heard("Good evening", 0);
        assertEquals(10, Readiness.score(c));
        assertEquals(Customer.Stage.INTEREST, c.stage);
        c.heard("How much is this one?", 1);
        assertEquals(25, Readiness.score(c));
        c.heard("Can you deliver to Ikeja? I want size 42", 2);
        assertEquals(55, Readiness.score(c));
        c.heard("Please send your account number", 3);
        assertTrue(Readiness.score(c) >= Readiness.READY);
        assertEquals(Customer.Stage.READY, c.stage);

        Customer slow = new Customer();
        slow.heard("How much? It's too expensive, I'll call you next week", 0);
        assertEquals(0, Readiness.score(slow));
        assertTrue("a post or purpose isn't POS", Readiness.score(withWords("I saw your post")) < 20);
    }

    private static Customer withWords(String w) {
        Customer c = new Customer();
        c.heard(w, 0);
        return c;
    }

    @Test
    public void stagesOnlyMoveForwardAndPayingIsReady() {
        Customer c = new Customer();
        c.said("Thanks for asking! The sandals are ₦15,000.", 1);
        assertEquals(Customer.Stage.ENGAGED, c.stage);
        c.heard("ok", 2);
        assertEquals("a reply doesn't move it back", Customer.Stage.ENGAGED, c.stage);
        c.bought(15000, 3);
        assertEquals(Customer.Stage.PAID, c.stage);
        assertEquals(100, Readiness.score(c));
        assertEquals(Arrays.asList("us: Thanks for asking! The sandals are ₦15,000.", "them: ok"), c.chat);
    }

    @Test
    public void stalledCustomersGetTheLikelyObjectionAndAFollowUpToApprove() {
        long now = 10 * DAY;
        Customer price = new Customer();
        price.name = "Chidi Okafor";
        price.product = "leather sandals";
        price.heard("How much? It's too expensive", now - 3 * DAY);
        Customer asked = new Customer();
        asked.heard("How much is it?", now - 5 * DAY);
        Customer fresh = new Customer();
        fresh.heard("How much?", now - DAY);
        Customer paid = new Customer();
        paid.heard("I have paid", now - 9 * DAY);
        paid.bought(1000, now - 9 * DAY);
        List<Readiness.Stalled> s = Readiness.stalled(Arrays.asList(price, asked, fresh, paid), now, "Ankara gown");
        assertEquals(2, s.size());
        assertTrue("the longest quiet first", s.get(0).customer == asked);
        assertEquals("Asked the price, then went quiet", s.get(0).objection);
        assertTrue(s.get(0).followUp, s.get(0).followUp.contains("about the Ankara gown"));
        assertEquals("The price", s.get(1).objection);
        assertTrue(s.get(1).followUp, s.get(1).followUp.startsWith("Hello Chidi, about the leather sandals"));
        assertTrue("nothing invented", !s.get(1).followUp.contains("%") && !s.get(1).followUp.toLowerCase().contains("discount"));

        int[] f = Readiness.funnel(Arrays.asList(price, asked, fresh, paid));
        assertEquals(4, f[Customer.Stage.FOUND.ordinal()]);
        assertEquals(4, f[Customer.Stage.INTEREST.ordinal()]);
        assertEquals(1, f[Customer.Stage.PAID.ordinal()]);
        assertEquals(0, f[Customer.Stage.RETAINED.ordinal()]);
    }

    @Test
    public void theStoreKeepsCustomersAndFindsThemByPhone() throws Exception {
        File dir = Files.createTempDirectory("customers").toFile();
        CustomerStore store = new CustomerStore(new File(dir, "agent/customers.json"));
        Customer c = new Customer();
        c.id = "c1";
        c.name = "Ada";
        c.phone = "+234 803 123 4567";
        c.heard("Please, how much?", 5);
        store.put(c);
        c.said("₦18,000", 6);
        store.put(c);
        assertEquals(1, store.all().size());
        Customer back = store.byPhone("08031234567");
        assertNotNull(back);
        assertEquals(Customer.Stage.ENGAGED, back.stage);
        assertEquals(2, back.chat.size());
        assertEquals(null, store.byPhone("0809 999 0000"));
    }
}
