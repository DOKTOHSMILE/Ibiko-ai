package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import ai.ibiko.social.campaign.Product;

/**
 * The plan's flow test "a lead goes from New to Customer", end to end with no network: a WhatsApp enquiry from an
 * experiment's tracking link becomes a lead, goes quiet, gets a follow-up to approve, buys, leaves the Leads tab, is
 * kept by the store, and the sale counts for the version that brought it.
 */
public class LeadToCustomerFlowTest {
    private static final long DAY = 24 * 3600_000L;

    private static Customer enquiry(String name, String phone, String firstMessage, long now) {
        Customer c = new Customer();
        c.id = Inbox.newId(now, phone);
        c.name = name;
        c.phone = phone;
        c.source = "WhatsApp";
        c.at = now;
        c.heard(firstMessage, now);
        return c;
    }

    @Test
    public void anEnquiryBecomesAPayingCustomerAndTheWinningVersionIsFound() throws Exception {
        Product p = new Product();
        p.name = "Leather sandals";
        p.price = "15000";
        p.about = "Handmade in Aba. Soft sole.";
        long t0 = 1_800_000_000_000L;
        Experiment e = Experiment.of(p, "2348011111111", t0, 42);
        assertEquals(3, e.versions.size());
        String winning = e.versions.get(0).code;
        assertTrue("the link carries its code", e.versions.get(0).text.contains(winning));

        // 1. an enquiry arrives from the first version's link
        Customer ada = enquiry("Ada", "2348022222222", "Hello, I'm interested in the Leather sandals (ref " + winning + ")", t0);
        assertEquals("ref " + winning, ada.source);
        assertEquals(Customer.Stage.INTEREST, ada.stage);
        List<Customer> all = new ArrayList<Customer>();
        all.add(ada);
        assertTrue(Inbox.list(all, Inbox.Tab.LEADS).contains(ada));

        // 2. she goes quiet: Ibiko drafts a follow-up for the owner to approve
        long later = t0 + 3 * DAY;
        List<Readiness.Stalled> stalled = Readiness.stalled(all, later, p.line());
        assertEquals(1, stalled.size());
        String followUp = stalled.get(0).followUp;
        assertFalse(followUp.trim().isEmpty());

        // 3. the owner approves and sends it; she answers ready to buy
        ada.said(followUp, later);
        assertEquals(Customer.Stage.ENGAGED, ada.stage);
        ada.heard("Ok I want it. Send account number", later + 60_000);
        assertEquals(Customer.Stage.READY, ada.stage);
        assertTrue(Inbox.list(all, Inbox.Tab.LEADS).contains(ada));

        // 4. she pays: a customer now, no longer a lead
        ada.bought(15000, later + 3_600_000);
        assertEquals(Customer.Stage.PAID, ada.stage);
        assertFalse("paid customers leave Leads", Inbox.list(all, Inbox.Tab.LEADS).contains(ada));

        // 5. the store keeps her as she is
        File file = new File(Files.createTempDirectory("customers").toFile(), "customers.json");
        CustomerStore store = new CustomerStore(file);
        store.put(ada);
        Customer kept = new CustomerStore(file).byPhone("2348022222222");
        assertNotNull(kept);
        assertEquals(Customer.Stage.PAID, kept.stage);
        assertEquals(15000, kept.paid);
        assertEquals("ref " + winning, kept.source);

        // 6. with enough enquiries on every version, the sales pick the winner
        for (int v = 0; v < 3; v++) {
            String code = e.versions.get(v).code;
            for (int i = 0; i < 4; i++) {
                Customer c = enquiry("C" + v + i, "23480300000" + v + i, "Hi (ref " + code + ")", t0 + i);
                if (v == 0 && i < 2) {
                    c.bought(15000, t0 + DAY);
                }
                all.add(c);
            }
        }
        e.count(all);
        assertEquals(5, e.versions.get(0).enquiries);
        assertEquals(3, e.versions.get(0).sales);
        assertEquals(45000, e.versions.get(0).revenue);
        assertNotNull(e.winner());
        assertEquals(winning, e.winner().code);
    }
}
