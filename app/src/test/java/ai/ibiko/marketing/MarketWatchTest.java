package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import ai.ibiko.brain.MiniJson;

public class MarketWatchTest {
    private static String page(String... urlAndText) {
        List<Object> items = new ArrayList<Object>();
        for (int i = 0; i < urlAndText.length; i += 2) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
            m.put("url", urlAndText[i]);
            m.put("text", urlAndText[i + 1]);
            items.add(m);
        }
        java.util.Map<String, Object> p = new java.util.LinkedHashMap<String, Object>();
        p.put("url", "https://jiji.ng/search?query=iphone+12");
        p.put("items", items);
        return MiniJson.write(MiniJson.write(p)); // the browser hands it back as a quoted string
    }

    private static Deal deal(String product) {
        Deal d = new Deal();
        d.id = "d1";
        d.product = product;
        return d;
    }

    @Test
    public void readsListingsFromSearchCards() {
        List<Deal.Offer> got = MarketWatch.listings(page(
                "https://jiji.ng/ikeja/iphone-12-a.html", "₦ 350,000\nApple iPhone 12 128 GB Blue\nForeign Used\nLagos, Ikeja",
                "https://jiji.ng/help", "Help centre"), "Jiji");
        assertEquals(1, got.size());
        assertEquals(350_000, got.get(0).price);
        assertEquals("Apple iPhone 12 128 GB Blue", got.get(0).title);
        assertEquals("Foreign Used", got.get(0).condition);
        assertEquals("Jiji", got.get(0).site);
    }

    @Test
    public void aCheckStillRunningIsWaiting() {
        assertTrue(MarketWatch.waiting(MiniJson.write("{\"wait\":true}")));
        assertFalse(MarketWatch.read(MiniJson.write("{\"wait\":true}")));
        assertTrue(MarketWatch.read(page()));
    }

    @Test
    public void numbersInTheNameMustMatch() {
        assertTrue(MarketWatch.fits("iPhone 12", "Apple iPhone 12 128GB"));
        assertFalse(MarketWatch.fits("iPhone 12", "Apple iPhone 11 128GB"));
        assertFalse(MarketWatch.fits("Samsung fridge", "Samsung TV 43 inch"));
        assertTrue("one word may be missing from a long name",
                MarketWatch.fits("HP EliteBook 840 laptop silver", "HP EliteBook 840 G5 laptop"));
    }

    @Test
    public void addsTheCheapestFewSkippingKnownAndRemoved() {
        Deal d = deal("iPhone 12");
        d.dismissed.add("https://jiji.ng/b");
        Deal.Offer mine = new Deal.Offer();
        mine.url = "https://jiji.ng/a";
        mine.price = 400_000;
        mine.title = "iPhone 12";
        d.offers.add(mine);
        List<Deal.Offer> found = MarketWatch.listings(page(
                "https://jiji.ng/a", "₦ 380,000\niPhone 12 64GB",
                "https://jiji.ng/b", "₦ 300,000\niPhone 12 64GB",
                "https://jiji.ng/c", "₦ 390,000\niPhone 12 Pro",
                "https://jiji.ng/d", "₦ 370,000\niPhone 12 Black",
                "https://jiji.ng/e", "₦ 375,000\niPhone 12 White",
                "https://jiji.ng/f", "₦ 385,000\niPhone 12 Red",
                "https://jiji.ng/g", "₦ 200,000\niPhone 11"), "Jiji");
        long before = MarketWatch.best(d);
        List<Deal.Offer> added = MarketWatch.merge(d, "Jiji", found, 1000);
        assertEquals(MarketWatch.PER_SITE, added.size());
        assertEquals("https://jiji.ng/d", added.get(0).url);
        assertTrue(added.get(0).found);
        assertEquals(4, d.offers.size());
        String news = MarketWatch.news(d, before, added.size());
        assertTrue(news, news.startsWith("Cheaper on Jiji") && news.contains("₦370,000") && news.contains("was ₦400,000"));
        assertNull("nothing new, nothing said", MarketWatch.news(d, MarketWatch.best(d), 0));
    }

    @Test
    public void onlyDealsBeingSourcedAndNotLookedAtLately() {
        Deal a = deal("Fan");
        Deal b = deal("Generator");
        b.watched = 10;
        Deal c = deal("Laptop");
        c.stage = Deal.Stage.DELIVERED;
        long now = MarketWatch.EVERY + 5;
        List<Deal> due = MarketWatch.due(java.util.Arrays.asList(b, a, c), now);
        assertEquals(1, due.size());
        assertEquals("Fan", due.get(0).product);
    }

    @Test
    public void watchFieldsSurviveSaving() {
        Deal d = deal("Fan");
        d.watched = 42;
        d.dismissed.add("https://jiji.ng/x");
        Deal.Offer o = new Deal.Offer();
        o.found = true;
        d.offers.add(o);
        Deal back = Deal.of(MiniJson.parse(MiniJson.write(d.json())));
        assertEquals(42, back.watched);
        assertEquals("https://jiji.ng/x", back.dismissed.get(0));
        assertTrue(back.offers.get(0).found);
    }

    @Test
    public void readsFacebookMarketplaceListingsOnly() {
        List<Deal.Offer> got = MarketWatch.listings(page(
                "https://www.facebook.com/marketplace/item/1234567890/?ref=search&tracking=x", "NGN350,000\niPhone 12 128GB\nIkeja, LA",
                "https://www.facebook.com/marketplace/lagos/electronics/", "Electronics\nfrom \u20a65,000"), MarketWatch.FACEBOOK);
        assertEquals(1, got.size());
        assertEquals("https://www.facebook.com/marketplace/item/1234567890/", got.get(0).url);
        assertEquals(350_000, got.get(0).price);
        assertEquals("iPhone 12 128GB", got.get(0).title);
        assertEquals(MarketWatch.FACEBOOK, got.get(0).site);
    }
}
