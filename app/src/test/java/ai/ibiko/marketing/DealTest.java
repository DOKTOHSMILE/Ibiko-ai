package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ai.ibiko.brain.MiniJson;

/** Brokered deals: listings read from a marketplace page, the margin, and an offer that never shows the supplier. */
public class DealTest {
    private static Deal.Offer offer(String site, long price, String seller, String url) {
        Deal.Offer o = new Deal.Offer();
        o.site = site;
        o.price = price;
        o.seller = seller;
        o.url = url;
        o.title = "iPhone 12 128GB";
        o.condition = "Foreign Used";
        return o;
    }

    @Test
    public void marginIsAddedAndRoundedUp() {
        assertEquals(330000, Deal.sellPrice(300000, 10, 0));
        assertEquals(335100, Deal.sellPrice(300001, 10, 5000)); // 335001.1 up to the next ₦100
        assertEquals(5550, Deal.sellPrice(5000, 10, 1)); // under ₦10,000: to the next ₦50
        assertEquals(0, Deal.sellPrice(0, 10, 500));
    }

    @Test
    public void theCheapestBelievableListingIsTheSource() {
        Deal d = new Deal();
        d.offers.add(offer("Jiji", 320000, "Ade Gadgets", "https://jiji.ng/a"));
        d.offers.add(offer("Jumia", 300000, "Jumia", "https://www.jumia.com.ng/b"));
        d.offers.add(offer("Konga", 310000, "Konga", "https://www.konga.com/c"));
        d.offers.add(offer("Jiji", 90000, "Too Good", "https://jiji.ng/d"));
        assertEquals("the middle of four: (300,000 + 310,000) / 2", 305000, d.typical());
        assertTrue("far under the typical price", d.tooCheap(d.offers.get(3)));
        assertEquals(300000, d.cost());
        d.chosen = 0;
        assertEquals("the owner's pick wins", 320000, d.cost());
        d.marginPercent = 10;
        assertEquals(352000, d.price());
        assertEquals(32000, d.profit());
    }

    @Test
    public void theOfferNeverShowsTheSupplier() {
        Deal d = new Deal();
        d.product = "iPhone 12 128GB";
        d.offers.add(offer("Jiji", 300000, "Ade Gadgets Ikeja", "https://jiji.ng/ikeja/mobile-phones/iphone-12.html"));
        d.marginPercent = 10;
        String p = d.pitch("Bola Ahmed", "Capital Oracle Projects");
        assertTrue(p, p.startsWith("Hello Bola, good news: I can get you iPhone 12 128GB (foreign used) for ₦330,000."));
        assertTrue(p.contains("Capital Oracle Projects"));
        for (String secret : new String[] {"Jiji", "jiji", "Ade", "http", "300,000", "300000"}) {
            assertFalse("the offer shows " + secret + ": " + p, p.contains(secret));
        }
    }

    @Test
    public void aListingIsReadFromItsProductData() {
        String ld = "{\"@context\":\"https://schema.org\",\"@type\":\"Product\",\"name\":\"Apple iPhone 12 128GB Blue\","
                + "\"offers\":{\"@type\":\"Offer\",\"price\":\"345000\",\"priceCurrency\":\"NGN\","
                + "\"itemCondition\":\"https://schema.org/UsedCondition\",\"seller\":{\"@type\":\"Organization\",\"name\":\"Ade Gadgets\"}}}";
        String page = MiniJson.write(java.util.Map.of("url", "https://jiji.ng/ikeja/iphone-12.html", "title", "iPhone 12 | Jiji.ng",
                "ld", java.util.List.of(ld), "meta", java.util.Map.of(), "text", "Call seller"));
        Deal.Offer f = PriceSites.read(MiniJson.write(page)); // the browser hands it back as a quoted string
        assertNotNull(f);
        assertEquals("Jiji", f.site);
        assertEquals(345000, f.price);
        assertEquals("Apple iPhone 12 128GB Blue", f.title);
        assertEquals("Ade Gadgets", f.seller);
        assertEquals("Used", f.condition);
    }

    @Test
    public void aListingFallsBackToItsPriceTagsThenItsWords() {
        String meta = MiniJson.write(java.util.Map.of("url", "https://www.konga.com/product/x", "title", "Bag - Konga Online Shopping",
                "ld", java.util.List.of(), "meta", java.util.Map.of("product:price:amount", "12500.00"), "text", ""));
        Deal.Offer a = PriceSites.read(meta);
        assertEquals(12500, a.price);
        assertEquals("Bag", a.title);
        String words = MiniJson.write(java.util.Map.of("url", "https://www.facebook.com/marketplace/item/1", "title", "Marketplace",
                "ld", java.util.List.of(), "meta", java.util.Map.of(), "text", "Leather bag\n₦ 18,000\nBrand New · Lagos"));
        Deal.Offer b = PriceSites.read(words);
        assertEquals(18000, b.price);
        assertEquals("Brand New", b.condition);
        assertEquals("Facebook Marketplace", b.site);
        assertNull("no price, no listing", PriceSites.read(MiniJson.write(java.util.Map.of("url", "https://jiji.ng/", "text", "Search"))));
    }

    @Test
    public void searchLinksCarryTheProduct() {
        assertEquals("https://jiji.ng/search?query=iPhone+12", PriceSites.search("Jiji", "iPhone 12"));
        assertEquals("https://www.jumia.com.ng/catalog/?q=iPhone+12", PriceSites.search("Jumia", " iPhone 12 "));
        assertNull(PriceSites.search("Nowhere", "x"));
    }

    @Test
    public void dealsAreKeptOnThePhone() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("deals").toFile();
        DealStore s = new DealStore(new java.io.File(dir, "deals.json"));
        Deal d = new Deal();
        d.id = "d1";
        d.product = "Bag";
        d.offers.add(offer("Jiji", 10000, "A", "https://jiji.ng/a"));
        d.stage = Deal.Stage.AGREED;
        d.marginFixed = 2000;
        s.put(d);
        Deal back = s.get("d1");
        assertEquals("Bag", back.product);
        assertEquals(1, back.offers.size());
        assertEquals(Deal.Stage.AGREED, back.stage);
        assertEquals(13000, back.price());
        s.remove("d1");
        assertNull(s.get("d1"));
    }
}
