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
        Customer a = c("Ada Obi", 1000, "how much is the black one? deliver to Yaba");
        a.area = "Yaba";
        String card = Inbox.card(a);
        assertTrue(card, card.startsWith("Ada Obi · Yaba\n"));
        assertTrue(card, card.contains("ready to buy 55%"));
        assertTrue(card, card.endsWith("They said: how much is the black one? deliver to Yaba"));
        assertTrue(Inbox.newId(1000, "0803 123 4567").endsWith("4567"));
    }

    @Test
    public void filtersByWhereTheyCameFrom() {
        Customer wa = c("Ada", 1000, "how much?");
        Customer post = c("Bayo", 2000, "is it available?");
        post.source = "ref P-4K2Z9A";
        Customer ad = c("Chi", 3000, "price?");
        ad.source = "ref K3MA";
        Customer friend = c("Dele", 4000);
        friend.source = "ref F12AB";
        Customer odd = c("Eze", 5000);
        odd.source = "market day";
        assertEquals(Inbox.WHATSAPP, Inbox.channel(wa));
        assertEquals(Inbox.POSTS, Inbox.channel(post));
        assertEquals(Inbox.ADS, Inbox.channel(ad));
        assertEquals(Inbox.REFERRALS, Inbox.channel(friend));
        assertEquals(Inbox.OTHER, Inbox.channel(odd));
        List<Customer> all = new ArrayList<Customer>(java.util.Arrays.asList(odd, friend, ad, post, wa));
        assertEquals(java.util.Arrays.asList("WhatsApp", "Posts", "Ads and tests", "Referrals", "Other"), Inbox.channels(all));
        List<Customer> posts = Inbox.list(all, Inbox.Tab.ALL, Inbox.POSTS);
        assertEquals(1, posts.size());
        assertEquals("Bayo", posts.get(0).name);
        assertEquals(5, Inbox.list(all, Inbox.Tab.ALL, "").size());
        assertEquals("leads from ads only", 1, Inbox.list(all, Inbox.Tab.LEADS, Inbox.ADS).size());
    }
}
