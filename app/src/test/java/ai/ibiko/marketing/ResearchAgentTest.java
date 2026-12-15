package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import ai.ibiko.net.WebSearch;

public class ResearchAgentTest {
    @Test
    public void readsNairaPricesButNotWeights() {
        assertEquals(Arrays.asList(15_000L, 25_000L, 18_000L), ResearchAgent.prices("₦15,000, N25k and NGN 18000; 2kg; 500kg"));
        assertTrue(ResearchAgent.prices("no prices here, 3 days").isEmpty());
    }

    @Test
    public void findsPricesAndComplaintsAndKeepsThemAssumed() {
        final List<String> asked = new ArrayList<String>();
        ResearchAgent.Search web = (q, most) -> {
            asked.add(q);
            return Arrays.asList(
                    new WebSearch.Hit("Ankara gown - ₦15,000", "https://www.jumia.com.ng/ankara", "Buy now for N25k"),
                    new WebSearch.Hit("Reviews", "https://nairaland.com/topic", "Delivery was late and it was not as pictured. NGN 18000"));
        };
        ResearchAgent.Findings f = ResearchAgent.run("Ankara gown", "Lekki, Lagos", web, 5L);
        assertEquals(3, asked.size());
        assertTrue(asked.get(0), asked.get(0).contains("Lekki, Lagos"));
        assertEquals(2, f.facts.size());
        MarketingMemory.Fact prices = f.facts.get(0);
        assertTrue(prices.text, prices.text.contains("₦15,000 to ₦25,000") && prices.text.contains("3 prices seen"));
        assertEquals("jumia.com.ng, nairaland.com", prices.source);
        MarketingMemory.Fact talk = f.facts.get(1);
        assertTrue(talk.text, talk.text.contains("late delivery") && talk.text.contains("not as pictured"));
        for (MarketingMemory.Fact x : f.facts) {
            assertFalse("the web is never verified", x.verified);
            assertEquals(ResearchAgent.TOPIC, x.topic);
            assertEquals(5L, x.at);
        }
        String brief = RegionBrief.text(RegionBrief.of("Lekki, Lagos", 0L, f.facts));
        assertTrue("research shows in the brief as assumed", brief.contains("Online, Ankara gown is listed"));
    }

    @Test
    public void aFailingSearchFindsNothingQuietly() {
        ResearchAgent.Findings f = ResearchAgent.run("Ankara gown", "", (q, most) -> {
            throw new RuntimeException("offline");
        }, 0L);
        assertTrue(f.facts.isEmpty());
        assertEquals("Nothing useful found on the web this time.", f.text());
        assertTrue(ResearchAgent.run("", "", (q, most) -> Collections.<WebSearch.Hit>emptyList(), 0L).facts.isEmpty());
    }
}
