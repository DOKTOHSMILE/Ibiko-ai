package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import ai.ibiko.net.WebSearch;
import ai.ibiko.social.campaign.Product;

/** The Prospector's four methods: demand, competitors, insight and alerts. */
public class ProspectorTest {
    private static final long DAY = 86_400_000L;

    @Test
    public void demandKeepsOnlyPeopleAskingToBuy() {
        ResearchAgent.Search s = (q, most) -> Arrays.asList(
                new WebSearch.Hit("Where can I buy leather sandals in Lagos?", "https://www.nairaland.com/1", "Pls help"),
                new WebSearch.Hit("Leather sandals history", "https://example.com/h", "How sandals are made"),
                new WebSearch.Hit("Who sells good sandals in Yaba", "https://x.com/a/1", "I need two pairs"));
        List<Prospector.Find> f = Prospector.demand("leather sandals", "Lagos", s);
        assertEquals(2, f.size());
        assertEquals("https://www.nairaland.com/1", f.get(0).url);
    }

    @Test
    public void competitorsShowPricesAgainstOurs() {
        ResearchAgent.Search s = (q, most) -> Arrays.asList(
                new WebSearch.Hit("Sandals", "https://www.jumia.com.ng/s", "Now ₦12,000"),
                new WebSearch.Hit("Sandals", "https://shop.ng/s", "From N20k"));
        List<Prospector.Find> f = Prospector.competitors("sandals", "Lagos", 15000, s);
        assertEquals(2, f.size());
        assertEquals("jumia.com.ng", f.get(0).title);
        assertTrue(f.get(0).detail, f.get(0).detail.contains("cheaper than your ₦15,000"));
        assertTrue(f.get(1).detail, f.get(1).detail.contains("dearer"));
    }

    @Test
    public void insightAndAlertsComeFromOurCustomers() {
        long now = 100 * DAY;
        List<Customer> all = new ArrayList<Customer>();
        Customer ready = new Customer();
        ready.name = "Ada";
        ready.area = "Yaba";
        ready.product = "Sandals";
        ready.heard("how much? i want it, send account number", now - DAY);
        all.add(ready);
        Customer back = new Customer();
        back.name = "Bayo";
        back.area = "yaba";
        back.heard("it's too expensive", now - 40 * DAY);
        back.bought(15000, now - 40 * DAY);
        all.add(back);

        String ins = "";
        for (Prospector.Find f : Prospector.insight(all)) {
            ins += f.title + ": " + f.detail + "\n";
        }
        assertTrue(ins, ins.contains("1 of 2 customers have paid (50%), ₦15,000 each"));
        assertTrue(ins, ins.contains("Where they are: Yaba (2)"));
        assertTrue(ins, ins.contains("1 said the price is high"));

        Product p = new Product();
        p.name = "Sandals";
        p.stock = "2";
        String al = "";
        for (Prospector.Find f : Prospector.alerts(all, Arrays.asList(p), now)) {
            al += f.title + "\n";
        }
        assertTrue(al, al.contains("Ready to buy: Ada") && al.contains("Buy again: Bayo") && al.contains("Only 2 Sandals left"));
        assertTrue(Prospector.funnel(all).startsWith("Found: 2\n"));
    }
}
