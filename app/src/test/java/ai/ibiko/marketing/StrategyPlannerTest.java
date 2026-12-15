package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.Sales;

public class StrategyPlannerTest {
    @Test
    public void readsTheGoalInTheOwnersWords() {
        StrategyPlanner.Goal g = StrategyPlanner.goal("get 30 new customers this month");
        assertEquals(30, g.target);
        assertEquals("customers", g.kind);
        g = StrategyPlanner.goal("sell ₦500,000");
        assertEquals(500_000, g.target);
        assertEquals("naira", g.kind);
        g = StrategyPlanner.goal("make 2m");
        assertEquals(2_000_000, g.target);
        assertEquals("naira", g.kind);
        g = StrategyPlanner.goal("50 chats in 30 more days");
        assertEquals(50, g.target);
        assertEquals("chats", g.kind);
        g = StrategyPlanner.goal("make 30 sales");
        assertEquals("a small number is a count, not naira", "customers", g.kind);
        assertEquals("More customers", StrategyPlanner.goal("").line());
    }

    private static Product product(String id, String name, String price, String cost, String stock) {
        Product p = new Product();
        p.id = id;
        p.name = name;
        p.price = price;
        p.cost = cost;
        p.stock = stock;
        return p;
    }

    @Test
    public void pushesWhatSoldThenTheBestMarginAndNeverSoldOut() {
        Product gown = product("a", "Ankara gown", "18000", "11000", "");
        Product wrap = product("b", "Head wrap", "5000", "", "");
        Product bag = product("c", "Beaded bag", "9000", "", "0");
        Sales.Sale s = new Sales.Sale();
        s.product = "Head wrap";
        StrategyPlanner.Strategy st = StrategyPlanner.plan("30 customers", 50_000, Arrays.asList(gown, wrap, bag),
                Collections.singletonList(s), Collections.singletonList("Facebook Page"), null);
        assertEquals(2, st.push.size());
        assertEquals("Head wrap", st.push.get(0).product.name);
        assertTrue(st.push.get(0).why, st.push.get(0).why.contains("sold 1 time"));
        assertEquals("Ankara gown", st.push.get(1).product.name);
        assertTrue(st.push.get(1).why, st.push.get(1).why.contains("margin"));
        assertEquals(Arrays.asList("Facebook Page", "WhatsApp"), st.channels);
        long sum = 0;
        for (long v : st.budget.values()) {
            sum += v;
        }
        assertEquals("the split adds up to the budget", 50_000, sum);
        assertTrue(st.budget.containsKey("Boost Head wrap"));
        String card = st.card();
        assertTrue(card, card.startsWith("Goal: 30 customers"));
        assertTrue(card, card.contains("naira spent per sale"));
        assertFalse("cost is never shown as a price", card.contains("11,000"));
    }

    @Test
    public void noBudgetMeansNoSpendAndAssumedFactsAreFlagged() {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Africa/Lagos"));
        c.set(2026, Calendar.DECEMBER, 10, 12, 0);
        List<MarketingMemory.Fact> region = RegionBrief.of("Lekki, Lagos", c.getTimeInMillis(), null);
        String brief = RegionBrief.text(region);
        assertTrue(brief, brief.startsWith("Assumed (please check):"));
        assertTrue(brief, brief.contains("festive season"));
        assertTrue(brief, brief.contains("dispatch riders"));
        MarketingMemory.Fact told = new MarketingMemory.Fact();
        told.topic = RegionBrief.TOPIC;
        told.text = "Our buyers are mostly in Ajah.";
        told.verified = true;
        brief = RegionBrief.text(RegionBrief.of("Lekki, Lagos", c.getTimeInMillis(), Collections.singletonList(told)));
        assertTrue(brief, brief.startsWith("Verified:\n- Our buyers are mostly in Ajah."));

        StrategyPlanner.Strategy st = StrategyPlanner.plan("sell 200k", 0, Collections.<Product>emptyList(),
                null, null, region);
        assertTrue(st.budget.isEmpty());
        String card = st.card();
        assertTrue(card, card.contains("Goal: Sell ₦200,000"));
        assertTrue(card, card.contains("no ad spend"));
        assertTrue(card, card.contains("Assumed, please check:"));
        assertFalse(card, card.contains("naira spent per sale"));
    }
}
