package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class MarketPriceTest {
    private static Deal.Offer o(String site, String title, long price) {
        Deal.Offer f = new Deal.Offer();
        f.site = site;
        f.title = title;
        f.price = price;
        return f;
    }

    private static List<Deal.Offer> listings() {
        List<Deal.Offer> l = new ArrayList<Deal.Offer>();
        l.add(o("Jiji", "iPhone 12 64GB", 340_000));
        l.add(o("Jiji", "iPhone 12 128GB", 360_000));
        l.add(o("Konga", "Apple iPhone 12", 395_000));
        l.add(o("Konga", "iPhone 12 case", 5_000)); // a case: far under the rest, left out
        l.add(o("Jumia", "iPhone 11", 250_000)); // another model
        return l;
    }

    @Test
    public void lowTypicalHighFromMatchingListings() {
        MarketPrice m = MarketPrice.of("iPhone 12", listings(), 7);
        assertEquals(340_000, m.low);
        assertEquals(360_000, m.typical);
        assertEquals(395_000, m.high);
        assertEquals(3, m.count);
        assertEquals("Jiji, Konga", m.sites);
        assertEquals("₦340,000 to ₦395,000, mostly ₦360,000 (3 listings on Jiji, Konga)", m.line());
    }

    @Test
    public void comparesTheOwnersPrice() {
        MarketPrice m = MarketPrice.of("iPhone 12", listings(), 7);
        assertEquals("Your price is about the market price.", m.compare("370,000"));
        assertEquals("Your price is 25% above the usual market price.", m.compare("₦450,000"));
        assertEquals("Your price is 17% below the usual market price.", m.compare("300000"));
        assertEquals("", m.compare(""));
    }

    @Test
    public void tooFewListingsIsNoPrice() {
        List<Deal.Offer> one = new ArrayList<Deal.Offer>();
        one.add(o("Jiji", "iPhone 12", 350_000));
        assertNull(MarketPrice.of("iPhone 12", one, 7));
    }

    @Test
    public void storeKeepsTheLastPriceWhenALookFindsTooLittle() throws Exception {
        File dir = Files.createTempDirectory("mp").toFile();
        MarketPrice.Store s = new MarketPrice.Store(new File(dir, "market-prices.json"));
        assertNull(s.get("p1"));
        assertEquals(0, s.checked("p1"));
        s.put("p1", MarketPrice.of("iPhone 12", listings(), 7), 100);
        s.put("p1", null, 200);
        assertEquals(360_000, s.get("p1").typical);
        assertEquals(200, s.checked("p1"));
    }
}
