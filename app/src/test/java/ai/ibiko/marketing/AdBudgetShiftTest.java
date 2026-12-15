package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.Sales;

/** Autopilot proposes moving money from an ad that brings no sales to the one that sells, keeping the total. */
public class AdBudgetShiftTest {
    private static final long NOW = 1_800_000_000_000L;

    private static PaidCampaign running() {
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals";
        p.price = "15000";
        p.about = "Handmade leather sandals with soft soles.";
        PaidCampaign a = PaidCampaign.of(p, "08031234567", "Lagos: Yaba", "", 50_000, 7, PaidCampaign.Goal.MESSAGES,
                "Problem-led", NOW - 86_400_000L, 42);
        a.status = PaidCampaign.Status.LAUNCHED;
        return a;
    }

    private static List<Customer> people(PaidCampaign a, int strongEnq, int strongPaid, int weakEnq) {
        List<Customer> out = new ArrayList<Customer>();
        for (int i = 0; i < strongEnq + weakEnq; i++) {
            Customer c = new Customer();
            boolean strong = i < strongEnq;
            c.source = "ref " + (strong ? a.ads.get(0) : a.ads.get(1)).code;
            if (strong && i < strongPaid) {
                c.stage = Customer.Stage.PAID;
                c.paid = 15_000;
            }
            out.add(c);
        }
        return out;
    }

    private static Autopilot.Review review(PaidCampaign a, List<Customer> people) {
        return Autopilot.review(null, new ArrayList<Campaign>(), new ArrayList<Sales.Sale>(), people,
                new ArrayList<Experiment>(), Arrays.asList(a), NOW);
    }

    @Test
    public void movesTheWeakAdsMoneyAndKeepsTheTotal() {
        PaidCampaign a = running();
        assertEquals(70, a.ads.get(0).share);
        List<Customer> people = people(a, 6, 2, 5);
        Autopilot.Review r = review(a, people);
        assertEquals(1, r.proposals.size());
        Autopilot.Proposal p = r.proposals.get(0);
        assertEquals("shift:" + a.id, p.action);
        assertEquals("Move ₦10,000 of the Leather sandals ads from the price-led ad to the problem-led ad", p.what);
        assertTrue(p.why, p.why.contains("made 2 sales") && p.why.contains("5 enquiries and no sale") && p.why.contains("₦50,000"));

        a.count(people);
        PaidCampaign.Ad[] two = a.shiftable();
        assertEquals(20, PaidCampaign.shift(two[0], two[1]));
        assertEquals(90, a.ads.get(0).share);
        assertEquals(PaidCampaign.FLOOR, a.ads.get(1).share);
        assertNull("already at the floor: nothing more to move", a.shiftable());
    }

    @Test
    public void waitsForEnoughDataAndForASale() {
        PaidCampaign a = running();
        assertTrue("too few enquiries", review(a, people(a, 4, 2, 3)).proposals.isEmpty());
        assertTrue("no ad has sold", review(a, people(a, 8, 0, 5)).proposals.isEmpty());
        PaidCampaign ready = running();
        ready.status = PaidCampaign.Status.READY;
        assertTrue("not launched", review(ready, people(ready, 6, 2, 5)).proposals.isEmpty());
    }
}
