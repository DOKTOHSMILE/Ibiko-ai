package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.TimeZone;

import org.junit.Test;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.Sales;

/** Client workspaces keep each client's records apart; the monthly report counts only that business's month. */
public class ClientReportTest {
    private static final TimeZone LAGOS = TimeZone.getTimeZone("Africa/Lagos");
    private static final long DAY = 86_400_000L;

    @Test
    public void aClientHasItsOwnFilesAndTheOwnerKeepsTheOldOnes() throws Exception {
        File files = new File("/data/files");
        Brand mine = new Brand();
        mine.id = "b1";
        Brand ada = new Brand();
        ada.id = "b2";
        ada.client = true;
        assertEquals(new File(files, "agent/customers.json"), Workspace.file(files, mine, "agent/customers.json"));
        assertEquals(new File(files, "agent/customers.json"), Workspace.file(files, null, "agent/customers.json"));
        assertEquals(new File(files, "clients/b2/customers.json"), Workspace.file(files, ada, "agent/customers.json"));
        assertNotEquals(Workspace.file(files, ada, "sales.json"), Workspace.file(files, mine, "sales.json"));
        Brand.Store store = new Brand.Store(java.nio.file.Files.createTempDirectory("brands").toFile());
        store.put(withFee(ada));
        Brand back = store.get("b2");
        assertTrue(back.client);
        assertEquals(30000, back.fee);
    }

    private static Brand withFee(Brand b) {
        b.fee = 30000;
        return b;
    }

    @Test
    public void theReportCountsOnlyThisBusinessAndThisMonth() {
        long dec = ClientReport.monthStart(1765800000000L, 0, LAGOS); // 1 Dec 2025, Lagos
        assertEquals("the month before", ClientReport.monthStart(dec + 3 * DAY, 1, LAGOS),
                ClientReport.monthStart(dec - DAY, 0, LAGOS));
        Brand ada = new Brand();
        ada.id = "ada";
        ada.client = true;
        Campaign hers = campaign("ada", dec + DAY, Campaign.State.POSTED);
        hers.items.add(item(dec + 2 * DAY, Campaign.State.FAILED));
        Campaign other = campaign("bola", dec + DAY, Campaign.State.POSTED);
        Campaign unowned = campaign("", dec + DAY, Campaign.State.POSTED);
        Sales.Sale in = sale(dec + 5 * DAY, 20000);
        Sales.Sale before = sale(dec - DAY, 99000);
        Customer newOne = new Customer();
        newOne.at = dec + 3 * DAY;
        Customer old = new Customer();
        old.at = dec - 40 * DAY;
        Deal d = new Deal();
        Deal.Offer o = new Deal.Offer();
        o.price = 10000;
        d.offers.add(o);
        d.step(Deal.Stage.PAID_IN, 12000, dec + 6 * DAY);
        d.step(Deal.Stage.SUPPLIER_PAID, 10000, dec + 6 * DAY);
        d.step(Deal.Stage.DELIVERED, 0, dec + 7 * DAY);
        ClientReport r = ClientReport.build(ada, Arrays.asList(hers, other, unowned), Arrays.asList(in, before),
                Arrays.asList(newOne, old), Collections.singletonList(d), dec, LAGOS);
        assertEquals("December 2025", r.month);
        assertEquals(2, r.planned);
        assertEquals(1, r.published);
        assertEquals(1, r.customers);
        assertEquals(1, r.sales);
        assertEquals(20000, r.salesTotal);
        assertEquals(1, r.deals);
        String text = r.text("Ada Shoes");
        assertTrue(text, text.startsWith("Ada Shoes: monthly report, December 2025\n\nPosts: 1 published of 2 planned (50%)\n"
                + "New customers: 1\nSales recorded: 1, ₦20,000\n"));
        assertTrue(text, text.contains("orders we sourced and delivered: 1, ₦12,000"));
        assertFalse("never the owner's margin or cost", text.contains("₦10,000") || text.contains("₦2,000") || text.contains("profit"));
        Brand mine = new Brand();
        mine.id = "me";
        assertEquals("the owner's own business also has its older campaigns", 1,
                ClientReport.of(mine, Arrays.asList(hers, other, unowned)).size());
    }

    private static Campaign campaign(String brand, long at, Campaign.State state) {
        Campaign c = new Campaign();
        c.brief.brandId = brand;
        c.items.add(item(at, state));
        return c;
    }

    private static Campaign.Item item(long at, Campaign.State state) {
        Campaign.Item it = new Campaign.Item();
        it.at = at;
        it.state = state;
        return it;
    }

    private static Sales.Sale sale(long at, long amount) {
        Sales.Sale s = new Sales.Sale();
        s.at = at;
        s.amount = amount;
        return s;
    }
}
