package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** The Inbox's lists: leads readiest first, paid customers out of Leads, messages newest first. */
public class InboxTest {
    private static Customer c(String name, long at, String... said) {
        Customer c = new Customer();
        c.id = name;
        c.name = name;
        for (String s : said) {
            c.heard(s, at);
        }
        c.lastAt = at;
        return c;
    }

    @Test
    public void leadsAreReadiestFirstAndPaidOnesLeave() {
        List<Customer> all = new ArrayList<Customer>();
        all.add(c("Ada", 1000, "how much?"));
        all.add(c("Bayo", 500, "how much? I want it, send account number"));
        Customer paid = c("Chi", 2000, "i have paid");
        paid.bought(15000, 2000);
        all.add(paid);
        all.add(c("Dele", 3000));

        List<Customer> leads = Inbox.list(all, Inbox.Tab.LEADS);
        assertEquals(3, leads.size());
        assertEquals("Bayo", leads.get(0).name);
        assertEquals("Ada", leads.get(1).name);

        List<Customer> messages = Inbox.list(all, Inbox.Tab.MESSAGES);
        assertEquals(3, messages.size());
        assertEquals("Chi", messages.get(0).name);

        assertEquals("Dele", Inbox.list(all, Inbox.Tab.ALL).get(0).name);
        assertEquals(0, Inbox.list(all, Inbox.Tab.COMMENTS).size());
    }

    @Test
    public void theCardShowsStageReadinessAndTheLastWords() {
        Customer a = c("Ada Obi", 1000, "how much be the black one? deliver to Yaba");
        a.area = "Yaba";
        String card = Inbox.card(a);
        assertTrue(card, card.startsWith("Ada Obi · Yaba\n"));
        assertTrue(card, card.contains("ready to buy 55%"));
        assertTrue(card, card.endsWith("They said: how much be the black one? deliver to Yaba"));
        assertTrue(Inbox.newId(1000, "0803 123 4567").endsWith("4567"));
    }
}
