package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.TimeZone;

import org.junit.Test;

/** The wizard checks a brief before planning and never invents a price, a network or an auto-sent pitch. */
public class CampaignWizardTest {
    private static CampaignWizard.Seat facebook() {
        return new CampaignWizard.Seat("facebook", "fb1", true);
    }

    private static CampaignWizard.Draft ready() {
        CampaignWizard.Draft d = new CampaignWizard.Draft();
        d.business = "Ada's Bakery, custom cakes in Lekki";
        d.offer = "Birthday cakes";
        d.audience = "Lagos parents";
        d.facts = "Cakes from ₦25,000";
        d.networks.add("facebook");
        d.networks.add("instagram");
        return d;
    }

    @Test
    public void aBriefNeedsABusinessOrAnOfferAndARealNetwork() {
        CampaignWizard.Draft d = new CampaignWizard.Draft();
        assertFalse(CampaignWizard.problems(d, Collections.singletonList(facebook())).isEmpty());
        d.offer = "Cakes";
        assertTrue(CampaignWizard.problems(d, Collections.singletonList(facebook())).stream()
                .noneMatch(p -> p.message.contains("business")));
        d.networks.add("facebook");
        assertTrue(CampaignWizard.problems(d, Collections.singletonList(facebook())).isEmpty());
        d.networks.clear();
        d.networks.add("tiktok");
        assertTrue(CampaignWizard.problems(d, Collections.singletonList(facebook())).stream()
                .anyMatch(p -> p.step == CampaignWizard.Step.PLAN));
    }

    @Test
    public void aLocalWhatsAppNumberAndABadLinkAreRefused() {
        CampaignWizard.Draft d = ready();
        d.whatsapp = "08031234567"; // a Nigerian mobile written the local way is taken as +234
        assertTrue(CampaignWizard.problems(d, Collections.singletonList(facebook())).stream()
                .noneMatch(p -> p.message.contains("country code")));
        d.whatsapp = "01 234 5678";
        assertTrue(CampaignWizard.problems(d, Collections.singletonList(facebook())).stream()
                .anyMatch(p -> p.message.contains("country code")));
        d.whatsapp = "+234 803 123 4567";
        d.link = "javascript:alert(1)";
        assertTrue(CampaignWizard.problems(d, Arrays.asList(facebook(), new CampaignWizard.Seat("instagram", "", false))).stream()
                .anyMatch(p -> p.message.contains("link")));
        d.link = "https://adasbakery.example/order";
        assertTrue(CampaignWizard.problems(d, Arrays.asList(facebook(), new CampaignWizard.Seat("instagram", "", false))).isEmpty());
    }

    @Test
    public void buildKeepsFactsProductsAndDoesNotAutoPitch() {
        Brand b = new Brand();
        b.id = "b1";
        b.name = "Ada's Bakery";
        b.about = "custom cakes in Lekki";
        b.facts = "Delivery ₦2,000";
        b.watch = "Rivals post studio photos";
        CampaignWizard.Draft d = ready();
        d.brandId = "b1";
        d.facts = "Cakes from ₦25,000";
        d.productIds.add("p1");
        d.explainer = true;
        d.format = Campaign.FORMAT_VIDEO;
        d.goalTarget = 40;
        d.goalKind = "customers";
        d.perDay = 2;
        d.days = 3;
        Product p = new Product();
        p.id = "p1";
        p.name = "Birthday cake";
        p.price = "₦25,000";
        Campaign c = CampaignWizard.build(d, Collections.singletonList(b), Collections.singletonList(p),
                Arrays.asList(facebook(), new CampaignWizard.Seat("instagram", "", false)), 1_700_000_000_000L);
        assertNotNull(c);
        assertEquals("Cakes from ₦25,000", c.brief.facts);
        assertEquals("Rivals post studio photos", c.brief.market);
        assertEquals("b1", c.brief.brandId);
        assertEquals(1, c.brief.products.size());
        assertEquals("₦25,000", c.brief.products.get(0).price);
        assertEquals("fb1", c.accounts.get(0));
        assertEquals("instagram", c.handoff.get(0));
        assertTrue(c.clips && c.explainer);
        assertFalse(c.autoPitch);
        assertEquals(40, c.goalTarget);
        assertEquals("customers", c.goalKind);
        assertEquals(12, CampaignWizard.estimate(c));
        assertTrue(CampaignWizard.review(c, TimeZone.getTimeZone("Africa/Lagos")).contains("Nothing is posted"));
        d.business = "";
        d.offer = "";
        assertNull(CampaignWizard.build(d, null, null, Collections.singletonList(facebook()), 1L));
    }

    @Test
    public void aTextExplainerIsRejectedAndTheCapIsEnforced() {
        CampaignWizard.Draft d = ready();
        d.format = Campaign.FORMAT_TEXT;
        d.explainer = true;
        assertTrue(CampaignWizard.problems(d, Arrays.asList(facebook(), new CampaignWizard.Seat("instagram", "", false))).stream()
                .anyMatch(p -> p.message.contains("Explainer") || p.message.contains("explainer")));
        d.explainer = false;
        d.days = 0;
        assertFalse(CampaignWizard.problems(d, Arrays.asList(facebook(), new CampaignWizard.Seat("instagram", "", false))).isEmpty());
        d.days = 90;
        d.perDay = 6;
        Campaign c = CampaignWizard.build(d, null, null, Arrays.asList(facebook(), new CampaignWizard.Seat("instagram", "", false)), 5L);
        assertNotNull(c);
        assertEquals(CampaignPlanner.MOST_POSTS, CampaignWizard.estimate(c));
    }

    @Test
    public void aSavedBusinessFillsOnlyBlankFields() {
        Brand b = new Brand();
        b.id = "b1";
        b.name = "Ada's Bakery";
        b.about = "cakes";
        b.voice = "warm";
        b.facts = "From ₦25,000";
        CampaignWizard.Draft d = new CampaignWizard.Draft();
        d.tone = "plain";
        CampaignWizard.applyBrand(d, b);
        assertEquals("b1", d.brandId);
        assertEquals("Ada's Bakery, cakes", d.business);
        assertEquals("plain", d.tone);
        assertEquals("From ₦25,000", d.facts);
        CampaignWizard.clearBrand(d);
        assertEquals("", d.brandId);
        assertEquals("plain", d.tone);
    }

    @Test
    public void tomorrowMorningIsNineAndAQueueKeepsBothBriefs() {
        java.util.Calendar cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("Africa/Lagos"));
        cal.set(2026, java.util.Calendar.DECEMBER, 10, 15, 0, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        long at = CampaignWizard.tomorrowMorning(cal.getTimeInMillis(), TimeZone.getTimeZone("Africa/Lagos"));
        java.util.Calendar next = java.util.Calendar.getInstance(TimeZone.getTimeZone("Africa/Lagos"));
        next.setTimeInMillis(at);
        assertEquals(9, next.get(java.util.Calendar.HOUR_OF_DAY));
        assertEquals(11, next.get(java.util.Calendar.DAY_OF_MONTH));
        while (CampaignDraft.take() != null) {
            // a brief left by another test must not sit in front of these two
        }
        Campaign first = new Campaign();
        first.id = "one";
        Campaign second = new Campaign();
        second.id = "two";
        CampaignDraft.offer(first);
        CampaignDraft.offer(second);
        assertEquals("one", CampaignDraft.take().id);
        assertEquals("two", CampaignDraft.take().id);
        assertNull(CampaignDraft.take());
    }

    @Test
    public void aChosenNameIsKeptAndTheStartMovesIntoThePostingWindow() {
        CampaignWizard.Draft d = ready();
        d.name = "December cakes";
        d.postFrom = 8 * 60;
        d.postTo = 12 * 60;
        TimeZone zone = TimeZone.getDefault();
        java.util.Calendar cal = java.util.Calendar.getInstance(zone);
        cal.set(2026, java.util.Calendar.DECEMBER, 10, 15, 0, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        long now = cal.getTimeInMillis();
        d.startAt = CampaignWizard.sameDayAt(now, zone, 16); // 16:00, outside a morning window
        Campaign c = CampaignWizard.build(d, null, null,
                Arrays.asList(facebook(), new CampaignWizard.Seat("instagram", "", false)), now);
        assertNotNull(c);
        assertTrue(c.nameSet);
        assertEquals("December cakes", c.name);
        assertEquals(CampaignPlanner.nextOpen(d.startAt, zone, 8 * 60), c.startAt);
        assertTrue(CampaignPlanner.inWindow(c.startAt, zone, 8 * 60, 12 * 60));
        Campaign back = Campaign.of(c.json());
        assertTrue(back.nameSet);
        assertEquals("December cakes", back.name);
        d.name = "";
        Campaign unnamed = CampaignWizard.build(d, null, null,
                Arrays.asList(facebook(), new CampaignWizard.Seat("instagram", "", false)), now);
        assertNotNull(unnamed);
        assertFalse(unnamed.nameSet);
    }
}
