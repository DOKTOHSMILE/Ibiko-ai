package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Deal;
import ai.ibiko.marketing.DealStore;

/** A customer's wish becomes a deal: find it on the marketplaces, add listings, send an offer without the supplier. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w360dp-h740dp-xhdpi")
public class DealsScreenTest {
    @Test
    public void aCustomersWishBecomesAnOffer() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Customer bola = new Customer();
        bola.id = "k1";
        bola.name = "Bola Ahmed";
        bola.phone = "08031234567";
        bola.product = "iPhone 12";
        CustomerStore.of(c).put(bola);

        DealsActivity a = Robolectric.buildActivity(DealsActivity.class, DealsActivity.forCustomer(c, "k1", "iPhone 12"))
                .create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        View jiji = root.findViewWithTag("site_jiji");
        assertNotNull("the marketplaces to look on", jiji);
        assertNull("no offer before a price is found", root.findViewWithTag("deal_pitch"));
        jiji.performClick();
        Intent browse = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(SourceBrowserActivity.class.getName(), browse.getComponent().getClassName());

        String dealId = DealStore.of(c).all().get(0).id;
        Deal.Offer o = new Deal.Offer();
        o.site = "Jiji";
        o.price = 300000;
        o.seller = "Ade Gadgets";
        o.url = "https://jiji.ng/ikeja/iphone-12.html";
        o.condition = "Foreign Used";
        assertEquals("Added ₦300,000 from Jiji", SourceBrowserActivity.added(c, dealId, o));
        a.draw();

        View pitch = root.findViewWithTag("deal_pitch");
        assertNotNull(pitch);
        pitch.performClick();
        Intent wa = Shadows.shadowOf(a).getNextStartedActivity();
        String link = String.valueOf(wa.getData());
        assertTrue(link, link.startsWith("https://wa.me/2348031234567"));
        String sent = java.net.URLDecoder.decode(link, "UTF-8");
        assertTrue(sent, sent.contains("₦330,000"));
        assertFalse("the supplier stays private", sent.contains("Jiji") || sent.contains("Ade") || sent.contains("300,000"));
        Deal d = DealStore.of(c).get(dealId);
        assertEquals(Deal.Stage.QUOTED, d.stage);
        assertEquals(330000, d.quoted);
    }

    @Test
    public void theListStartsEmptyWithAWayIn() {
        DealsActivity a = Robolectric.buildActivity(DealsActivity.class).create().start().resume().visible().get();
        assertNotNull(a.getWindow().getDecorView().findViewWithTag("deal_new"));
    }

    @Test
    public void aDeliveryCountsOnceAsASale() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        DealsActivity a = Robolectric.buildActivity(DealsActivity.class).create().start().resume().visible().get();
        Deal d = DealStore.of(c).get(a.start("Leather bag", null));
        Deal.Offer o = new Deal.Offer();
        o.price = 10000;
        d.offers.add(o);
        d.step(Deal.Stage.PAID_IN, 12000, 1);
        a.stepped(d, Deal.Stage.SUPPLIER_PAID, 10000);
        a.stepped(d, Deal.Stage.DELIVERED, 0);
        a.stepped(d, Deal.Stage.DELIVERED, 0);
        int counted = 0;
        for (ai.ibiko.social.campaign.Sales.Sale s : ai.ibiko.social.campaign.CampaignRunner.sales(c).all()) {
            if (s.item.equals("deal:" + d.id)) {
                counted++;
                assertEquals(12000, s.amount);
            }
        }
        assertEquals(1, counted);
        assertEquals(2000, DealStore.of(c).get(d.id).realProfit());
    }

    @Test
    public void aQuietDealShowsOnHomeAndOffersAReminder() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Deal d = new Deal();
        d.id = "quiet1";
        d.product = "Leather bag";
        Deal.Offer o = new Deal.Offer();
        o.price = 10000;
        d.offers.add(o);
        d.step(Deal.Stage.QUOTED, 0, System.currentTimeMillis() - 3 * 86_400_000L);
        DealStore.of(c).put(d);
        HomeActivity home = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        View line = home.getWindow().getDecorView().findViewWithTag("home_deal_quiet1");
        assertNotNull("the quiet deal is on Home", line);
        line.performClick();
        Intent opened = Shadows.shadowOf(home).getNextStartedActivity();
        assertEquals("quiet1", opened.getStringExtra(DealsActivity.DEAL));
        DealsActivity a = Robolectric.buildActivity(DealsActivity.class, opened).create().start().resume().visible().get();
        assertNotNull(a.getWindow().getDecorView().findViewWithTag("deal_nudge"));
        View remind = a.getWindow().getDecorView().findViewWithTag("deal_remind");
        assertNotNull(remind);
        remind.performClick();
        assertFalse("a reminder counts as touching the deal", DealStore.of(c).get("quiet1").quiet(System.currentTimeMillis()));
        DealStore.of(c).remove("quiet1");
    }

    @Test
    public void aPaidDealOffersAReceipt() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Deal d = new Deal();
        d.id = "paid1";
        d.product = "Leather bag";
        Deal.Offer o = new Deal.Offer();
        o.price = 10000;
        d.offers.add(o);
        DealStore.of(c).put(d);
        DealsActivity a = Robolectric.buildActivity(DealsActivity.class, DealsActivity.open(c, "paid1")).create().start().resume().visible().get();
        assertNull("no receipt before the customer pays", a.getWindow().getDecorView().findViewWithTag("deal_receipt"));
        a.stepped(DealStore.of(c).get("paid1"), Deal.Stage.QUOTED, 0);
        a.stepped(DealStore.of(c).get("paid1"), Deal.Stage.AGREED, 0);
        a.stepped(DealStore.of(c).get("paid1"), Deal.Stage.PAID_IN, 12000);
        View receipt = a.getWindow().getDecorView().findViewWithTag("deal_receipt");
        assertNotNull(receipt);
        receipt.performClick();
        Intent sent = Shadows.shadowOf(a).getNextStartedActivity();
        String text = ((Intent) sent.getParcelableExtra(Intent.EXTRA_INTENT)).getStringExtra(Intent.EXTRA_TEXT);
        assertTrue(text, text.contains("Amount paid: ₦12,000"));
        DealStore.of(c).remove("paid1");
    }
}
