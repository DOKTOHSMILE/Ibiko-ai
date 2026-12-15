package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ReleaseOneTest {
    @Test
    public void testPostCarriesTheWhatsAppLink() {
        String c = TestPost.caption("Ada Shoes", "0803 123 4567");
        assertTrue(c, c.contains("Ada Shoes"));
        assertTrue(c, c.contains("https://wa.me/2348031234567"));
        assertFalse(TestPost.caption("", "").contains("wa.me"));
        assertTrue(TestPost.usable("+234 803 123 4567"));
        assertFalse(TestPost.usable("12"));
    }

    @Test
    public void passingFailuresAreRetriedThreeTimesThenFail() {
        Campaign.Item it = new Campaign.Item();
        it.at = 1000;
        long now = 10_000;
        String why = "the Facebook API couldn't be reached (SocketTimeoutException)";
        assertTrue(CampaignRunner.ladder(it, why, now));
        assertEquals(now + 5 * 60_000L, it.at);
        assertEquals(1000, it.firstAt);
        assertTrue(CampaignRunner.ladder(it, why, now));
        assertEquals(now + 30 * 60_000L, it.at);
        assertTrue(CampaignRunner.ladder(it, why, now));
        assertEquals(now + 120 * 60_000L, it.at);
        assertFalse(CampaignRunner.ladder(it, why, now));
        assertFalse(CampaignRunner.ladder(new Campaign.Item(), "Facebook said: Error validating access token", now));
    }

    @Test
    public void failuresComeWithAFix() {
        assertTrue(Fix.hint("Facebook said: Error validating access token: Session has expired").contains("Page token"));
        assertTrue(Fix.hint("the sign-in for Ada wasn't kept; sign in again under Social accounts").contains("sign in again"));
        assertEquals("", Fix.hint(""));
    }

    @Test
    public void onTimeCountsPostsAndDelay() {
        Campaign c = new Campaign();
        long h = 3600_000L;
        c.items.add(item(Campaign.State.POSTED, 1 * h, 1 * h + 2 * 60_000L));
        c.items.add(item(Campaign.State.POSTED, 2 * h, 2 * h + 40 * 60_000L));
        c.items.add(item(Campaign.State.FAILED, 3 * h, 0));
        c.items.add(item(Campaign.State.PLANNED, 50 * h, 0)); // not due yet
        List<Campaign> all = new ArrayList<Campaign>();
        all.add(c);
        OnTime t = OnTime.of(all, 0, 10 * h);
        assertEquals(3, t.due);
        assertEquals(2, t.posted);
        assertEquals(1, t.failed);
        assertEquals(1, t.within10);
        assertEquals(40, t.worstLate);
        assertTrue(t.words(14), t.words(14).contains("67%"));
    }

    @Test
    public void newFieldsSurviveSaving() {
        Campaign.Item it = item(Campaign.State.POSTED, 5, 9);
        it.tries = 2;
        Campaign.Item back = Campaign.Item.of(it.json());
        assertEquals(2, back.tries);
        assertEquals(5, back.firstAt);
        assertEquals(9, back.postedAt);
    }

    @Test
    public void productPostersShowTheRealPhotoAndPrice() {
        Campaign c = new Campaign();
        Product p = new Product();
        p.id = "shoe";
        p.name = "Leather loafers";
        p.price = "18000";
        c.brief.products.add(p);
        Campaign.Item it = new Campaign.Item();
        it.product = "shoe";
        it.headline = "Step out sharp";
        it.seed = 7;
        assertEquals("\u20A618,000", AdPoster.priceOf(c, it));
        assertEquals("\u20A65,000 only", AdPoster.naira("\u20A65,000 only"));
        String html = CampaignPlanner.picture(c, it, "file:///photo.jpg");
        assertTrue(html.contains("file:///photo.jpg"));
        assertTrue(html.contains("\u20A618,000"));
        assertTrue(CampaignPlanner.realPhoto(it, "file:///photo.jpg"));
        assertFalse(CampaignPlanner.realPhoto(new Campaign.Item(), "file:///photo.jpg"));
    }

    @Test
    public void postsAreNeverInPidgin() {
        assertFalse(CampaignPlanner.language("Friendly, in Pidgin").contains("Pidgin"));
        assertTrue(CampaignPlanner.language("Nigerian English").contains("Nigerian English"));
        assertEquals("", CampaignPlanner.language("playful"));
    }

    @Test
    public void replyDraftUsesRealProductsAndNeverSends() {
        Brand b = new Brand();
        b.name = "Ada Shoes";
        b.voice = "Nigerian English";
        Product p = new Product();
        p.id = "p1";
        p.name = "Loafers";
        p.price = "\u20A618,000";
        List<Product> ps = new ArrayList<Product>();
        ps.add(p);
        String pr = ReplyDraft.prompt(b, ps, "", "How much are the loafers?");
        assertTrue(pr, pr.contains("Loafers, \u20A618,000"));
        assertTrue(pr, pr.contains("How much are the loafers?"));
        assertTrue(ReplyDraft.system(b).contains("Nigerian English") && !ReplyDraft.system(b).contains("Pidgin"));
        SalesBot.Draft d = ReplyDraft.draft((sys, ask, t) -> "{\"reply\":\"It is \u20A618,000\",\"kind\":\"price\",\"handover\":false}",
                b, ps, "p1", "How much?");
        assertEquals("It is \u20A618,000", d.reply);
        assertEquals(null, ReplyDraft.draft((sys, ask, t) -> "x", b, ps, "", ""));
    }

    private static Campaign.Item item(Campaign.State s, long planned, long posted) {
        Campaign.Item it = new Campaign.Item();
        it.state = s;
        it.at = planned;
        it.firstAt = planned;
        it.postedAt = posted;
        return it;
    }
}
