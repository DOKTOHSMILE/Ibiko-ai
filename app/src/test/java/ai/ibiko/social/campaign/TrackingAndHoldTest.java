package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The owner's link is tagged with where a visit came from; one network that keeps failing is held, not the campaign. */
@RunWith(RobolectricTestRunner.class)
public class TrackingAndHoldTest {
    @Test
    public void theOwnersLinkIsTaggedAndNothingElse() {
        String t = Utm.tag("Fresh cakes! Order at https://cakes.example/shop today. See also https://other.example",
                "https://cakes.example/shop", "facebook", "Cakes Week 2026");
        assertTrue(t, t.contains("https://cakes.example/shop?utm_source=facebook&utm_medium=social&utm_campaign=cakes-week-2026 today."));
        assertTrue(t, t.contains("https://other.example") && !t.contains("other.example?"));
        assertEquals("https://a.example/p?id=3&utm_source=x&utm_medium=social&utm_campaign=c#top",
                Utm.tagged("https://a.example/p?id=3#top", "x", "C"));
        // a link already tagged, a chat link, a longer link that starts the same, or no link: unchanged
        assertEquals("go https://a.example?utm_source=me", Utm.tag("go https://a.example?utm_source=me", "https://a.example?utm_source=me", "x", "c"));
        assertEquals("chat https://wa.me/2348000000", Utm.tag("chat https://wa.me/2348000000", "https://wa.me/2348000000", "x", "c"));
        assertEquals("https://a.example/shop2", Utm.tag("https://a.example/shop2", "https://a.example/shop", "x", "c"));
        assertEquals("no link here", Utm.tag("no link here", "", "x", "c"));

        Campaign camp = new Campaign();
        camp.name = "Cakes";
        camp.brief.link = "https://cakes.example";
        camp.aiLabel = true;
        Campaign.Item it = new Campaign.Item();
        it.network = "reddit";
        it.text = "Try https://cakes.example";
        String out = CampaignRunner.outgoing(camp, it);
        assertTrue(out, out.contains("utm_source=reddit") && out.contains(CampaignRunner.AI_LABEL));
        assertEquals("the saved words stay clean", "Try https://cakes.example", it.text);
    }

    private static Campaign.Item item(String id, String net, long at, Campaign.State s) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.network = net;
        it.at = at;
        it.state = s;
        it.text = id;
        return it;
    }

    @Test
    public void aNetworkThatKeepsFailingIsHeldWhileTheOthersPost() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        Campaign camp = new Campaign();
        camp.id = "hold";
        camp.name = "Cakes";
        camp.status = Campaign.Status.ACTIVE;
        camp.items.add(item("x1", "x", now - 5000, Campaign.State.FAILED));
        camp.items.add(item("f1", "facebook", now - 4000, Campaign.State.POSTED));
        camp.items.add(item("x2", "x", now - 3000, Campaign.State.FAILED));
        camp.items.add(item("x3", "x", now - 2000, Campaign.State.FAILED));
        camp.items.add(item("x4", "x", now + 3_600_000, Campaign.State.PLANNED));
        camp.items.add(item("f2", "facebook", now + 3_600_000, Campaign.State.PLANNED));
        CampaignRunner.store(c).put(camp);
        try {
            assertEquals(3, CampaignRunner.failingInARow(camp, "x"));
            assertEquals(2, CampaignRunner.failingInARow(camp)); // across networks the streak was broken by facebook
            CampaignRunner.holdNetwork(c, camp, "x", "signed out");
            Campaign after = CampaignRunner.store(c).get("hold");
            assertEquals(Campaign.Status.ACTIVE, after.status);
            Campaign.Item x4 = CampaignRunner.item(after, "x4"), f2 = CampaignRunner.item(after, "f2");
            assertTrue(x4.result, ContentCalendar.held(x4) && x4.result.contains("signed out"));
            assertEquals(Campaign.State.PLANNED, f2.state);
            ContentCalendar.letGo(after, x4, now); // Today's "Let it go out" puts it back
            assertEquals(Campaign.State.PLANNED, x4.state);
        } finally {
            CampaignRunner.store(c).remove("hold");
        }
    }
}
