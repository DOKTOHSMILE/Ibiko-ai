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

    @Test
    public void theSellerIsAskedToBeatTheCheapestOther() {
        Deal d = new Deal();
        d.product = "iPhone 12";
        d.customerId = "k1";
        d.offers.add(offer("Jiji", 320000, "Ade", "https://jiji.ng/a"));
        d.offers.add(offer("Konga", 300000, "Konga", "https://www.konga.com/b"));
        d.marginPercent = 10;
        String ask = d.ask(d.offers.get(0));
        assertTrue(ask, ask.startsWith("Hello, is your iPhone 12 128GB still available?"));
        assertTrue(ask, ask.contains("I've seen it for ₦300,000 elsewhere. Can you do ₦300,000?"));
        for (String secret : new String[] {"330,000", "Bola", "Konga"}) {
            assertFalse("the ask shows " + secret, ask.contains(secret));
        }
        String cheapest = d.ask(d.offers.get(1));
        assertTrue("no cheaper other: about 5% off, " + cheapest, cheapest.contains("Can you do ₦285,000? What's your best price?"));
        assertEquals(9500, Deal.target(10000));
    }

    @Test
    public void anAgreedPriceBecomesTheCost() {
        Deal d = new Deal();
        d.offers.add(offer("Jiji", 320000, "Ade", "https://jiji.ng/a"));
        d.marginPercent = 10;
        d.quoted = 352000;
        d.agreed(d.offers.get(0), 290000);
        assertEquals(290000, d.cost());
        assertEquals(320000, d.offers.get(0).listed);
        assertEquals("the old offer no longer holds", 0, d.quoted);
        assertEquals(319000, d.price());
        d.agreed(d.offers.get(0), 280000);
        assertEquals("the listing's own price is kept", 320000, d.offers.get(0).listed);
    }

    @Test
    public void theTradeIsSafeStepByStepAndCountsItsProfit() {
        Deal d = new Deal();
        d.offers.add(offer("Jiji", 300000, "Ade", "https://jiji.ng/a"));
        d.marginPercent = 10;
        assertEquals(Deal.Stage.QUOTED, d.next());
        d.step(d.next(), 0, 1);
        assertEquals("sending the offer fixes the price", 330000, d.quoted);
        d.step(Deal.Stage.AGREED, 0, 2);
        assertEquals(Deal.Stage.PAID_IN, d.next());
        assertEquals(330000, d.expected(Deal.Stage.PAID_IN));
        assertTrue("check the bank, not a screenshot", String.join(" ", Deal.checks(Deal.Stage.PAID_IN)).contains("not a screenshot"));
        d.step(Deal.Stage.PAID_IN, 330000, 3);
        assertTrue("see the item before paying the seller",
                String.join(" ", Deal.checks(Deal.Stage.SUPPLIER_PAID)).contains("seen the item working"));
        assertEquals(300000, d.expected(Deal.Stage.SUPPLIER_PAID));
        d.step(Deal.Stage.SUPPLIER_PAID, 295000, 4);
        assertEquals(35000, d.realProfit());
        d.step(Deal.Stage.DELIVERED, 0, 5);
        assertEquals(5, d.soldAt);
        assertNull("nothing after delivery", d.next());
        d.step(Deal.Stage.DELIVERED, 0, 9);
        assertEquals("counted once", 5, d.soldAt);
    }

    private static Customer who(String id, String product, String interest) {
        Customer c = new Customer();
        c.id = id;
        c.name = "Customer " + id;
        c.phone = "0803123456" + id.length();
        c.product = product;
        c.interest = interest;
        return c;
    }

    @Test
    public void othersWhoAskedForItAreFound() {
        Deal d = new Deal();
        d.product = "iPhone 12 128GB";
        d.customerId = "own";
        Customer close = who("a", "iphone 12", "");
        Customer closer = who("bb", "iPhone 12 128GB blue", "");
        Customer other = who("c", "Samsung A54", "phones");
        Customer notFit = who("d", "iPhone 12", "");
        notFit.notFit = true;
        Customer own = who("own", "iPhone 12", "");
        java.util.List<Customer> got = d.prospects(java.util.Arrays.asList(close, closer, other, notFit, own));
        assertEquals(2, got.size());
        assertEquals("the closest first", "bb", got.get(0).id);
        assertEquals("a", got.get(1).id);
        d.pitchedTo.add("bb");
        assertEquals("sent once", 1, d.prospects(java.util.Arrays.asList(close, closer)).size());
    }

    @Test
    public void thePostNamesNoSupplier() {
        Deal d = new Deal();
        d.product = "Leather bag";
        d.offers.add(offer("Jiji", 10000, "Ade", "https://jiji.ng/a"));
        d.marginPercent = 20;
        String post = d.post("Bola Bags");
        assertTrue(post, post.startsWith("Available now: Leather bag (foreign used) for ₦12,000."));
        assertFalse(post.contains("Jiji") || post.contains("Ade") || post.contains("10,000"));
    }

    @Test
    public void aDealThatSitsTooLongNeedsANudge() {
        long day = 86_400_000L;
        Deal d = new Deal();
        d.product = "iPhone 12";
        d.offers.add(offer("Jiji", 300000, "Ade Gadgets", "https://jiji.ng/a"));
        d.step(Deal.Stage.QUOTED, 0, 10 * day);
        assertFalse("an offer gets two days", d.quiet(11 * day));
        assertTrue(d.quiet(12 * day + 1));
        assertEquals("Ask the customer if they still want it", d.nudge());
        String hi = d.followUp("Bola Ade");
        assertTrue(hi, hi.startsWith("Hello Bola, just checking in on the iPhone 12 at ₦330,000."));
        assertFalse("never the supplier, the site or the cost", hi.contains("Jiji") || hi.contains("Ade Gadgets")
                || hi.contains("300,000"));
        d.step(Deal.Stage.PAID_IN, 330000, 20 * day);
        assertTrue("the customer's money waits a day at most", d.quiet(21 * day + 1));
        assertNull("no message to the customer while the owner pays the seller", d.followUp("Bola"));
        d.step(Deal.Stage.DELIVERED, 0, 22 * day);
        assertFalse("a delivered deal is done", d.quiet(100 * day));
        Deal off = new Deal();
        off.step(Deal.Stage.CANCELLED, 0, day);
        assertFalse(off.quiet(100 * day));
        assertTrue(Deal.quiet(java.util.Arrays.asList(d, off), 100 * day).isEmpty());
    }

    @Test
    public void resultsCountProfitOpenDealsAndMoneyHeld() {
        long day = 86_400_000L;
        Deal sold = new Deal();
        sold.offers.add(offer("Jiji", 10000, "A", ""));
        sold.step(Deal.Stage.PAID_IN, 12000, day);
        sold.step(Deal.Stage.SUPPLIER_PAID, 10000, day);
        sold.step(Deal.Stage.DELIVERED, 0, 40 * day);
        Deal old = new Deal();
        old.offers.add(offer("Jiji", 10000, "A", ""));
        old.step(Deal.Stage.DELIVERED, 0, 2 * day);
        Deal paid = new Deal();
        paid.offers.add(offer("Jiji", 20000, "A", ""));
        paid.step(Deal.Stage.PAID_IN, 25000, 41 * day);
        Deal off = new Deal();
        off.step(Deal.Stage.CANCELLED, 0, 41 * day);
        Deal.Summary s = Deal.summary(java.util.Arrays.asList(sold, old, paid, off), 30 * day);
        assertEquals("delivered before the period doesn't count", 1, s.delivered);
        assertEquals(2000, s.profit);
        assertEquals(1, s.open);
        assertEquals("paid in, seller not paid yet", 25000, s.held);
    }

    @Test
    public void theReceiptShowsWhatTheCustomerPaidAndNothingOfTheSupplier() {
        java.util.TimeZone lagos = java.util.TimeZone.getTimeZone("Africa/Lagos");
        Deal d = new Deal();
        d.id = "d-1765800000-abc123";
        d.product = "iPhone 12 128GB";
        d.offers.add(offer("Jiji", 300000, "Ade Gadgets", "https://jiji.ng/a"));
        assertNull("no receipt before payment", d.receipt("Bola Ade", "Bola Phones", lagos));
        long paid = 1765800000000L; // 15 Dec 2025, Lagos
        d.step(Deal.Stage.PAID_IN, 330000, paid);
        String r = d.receipt("Bola Ade", "Bola Phones", lagos);
        assertTrue(r, r.startsWith("RECEIPT from Bola Phones\nNo. IB-ABC123\nDate paid: 15 Dec 2025\n"));
        assertTrue(r, r.contains("Customer: Bola Ade\nItem: iPhone 12 128GB (foreign used)\nAmount paid: ₦330,000\n"));
        assertTrue(r, r.contains("Status: Paid, delivery being arranged"));
        assertFalse("never the supplier, the site, the link or the cost", r.contains("Jiji") || r.contains("Ade Gadgets")
                || r.contains("jiji.ng") || r.contains("300,000"));
        d.step(Deal.Stage.SUPPLIER_PAID, 300000, paid + 3_600_000L);
        d.step(Deal.Stage.DELIVERED, 0, paid + 86_400_000L);
        assertTrue(d.receipt("", "", lagos).contains("Status: Delivered 16 Dec 2025"));
        Deal back = Deal.of(d.json());
        assertEquals("the payment date is kept", paid, back.paidAt);
    }
}
