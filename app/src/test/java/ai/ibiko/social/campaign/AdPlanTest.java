package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/** Ads Studio: one ad per network within its limits, and the budget shared out by what each network drew. */
public class AdPlanTest {
    @Test
    public void eachNetworksAdKeepsToItsLimits() {
        List<AdPlan.Network> nets = Arrays.asList(AdPlan.Network.META, AdPlan.Network.GOOGLE);
        String answer = "{\"ads\":[{\"network\":\"META\",\"headlines\":[\"Cakes for every party in Lekki\",\"" + "x".repeat(60)
                + "\"],\"text\":\"Fresh custom cakes, baked to order. " + "Very tasty indeed. ".repeat(10)
                + "\",\"action\":\"Send message\",\"audience\":\"Lagos, 25-45, parties and birthdays\"},"
                + "{\"network\":\"GOOGLE\",\"headlines\":[\"Custom Cakes in Lagos\",\"Order Birthday Cakes\"],\"text\":\"Baked fresh."
                + "\",\"description\":\"Delivered in Lekki and VI.\",\"action\":\"Order now\",\"audience\":\"searches: birthday cake Lagos\"},"
                + "{\"network\":\"MYSPACE\",\"headlines\":[\"no\"],\"text\":\"no\"}]}";
        List<AdPlan.Ad> ads = AdPlan.read(answer, nets);
        assertEquals(2, ads.size());
        AdPlan.Ad meta = ads.get(0);
        assertEquals(1, meta.headlines.size()); // the one past 40 characters is left out
        assertTrue(meta.text, meta.text.length() <= AdPlan.Network.META.text && meta.text.endsWith("…"));
        assertEquals("", meta.description); // shown when the network has one: Meta's is the headline's line
        assertEquals("Delivered in Lekki and VI.", ads.get(1).description);
        assertTrue(AdPlan.prompt(new Campaign.Brief(), nets).contains("headlines at most 30 characters each (give 5)"));
    }

    @Test
    public void theBudgetIsSharedByWhatEachNetworkDrewElseByDefault() {
        AdPlan.Ad a = new AdPlan.Ad(AdPlan.Network.META), b = new AdPlan.Ad(AdPlan.Network.X);
        List<AdPlan.Ad> ads = Arrays.asList(a, b);
        AdPlan.split(ads, 10_000, null); // defaults: Meta 3, X 1
        assertEquals(7_500, a.budget);
        assertEquals(2_500, b.budget);
        Map<AdPlan.Network, Integer> drew = new EnumMap<AdPlan.Network, Integer>(AdPlan.Network.class);
        drew.put(AdPlan.Network.X, 19); // X's posts drew far more
        AdPlan.split(ads, 10_000, drew);
        assertTrue(b.budget > a.budget);
        assertEquals(10_000, a.budget + b.budget);
    }

    @Test
    public void aHeadlineALittleTooLongIsCutNotLost() {
        List<AdPlan.Ad> ads = AdPlan.read("{\"ads\":[{\"network\":\"GOOGLE\",\"headlines\":[\"Fresh birthday cakes delivered in Lekki\"],"
                + "\"text\":\"Baked fresh.\"}]}", java.util.Arrays.asList(AdPlan.Network.GOOGLE));
        assertEquals(1, ads.size());
        org.junit.Assert.assertTrue(ads.get(0).headlines.get(0), ads.get(0).headlines.get(0).length() <= 30);
    }
}
