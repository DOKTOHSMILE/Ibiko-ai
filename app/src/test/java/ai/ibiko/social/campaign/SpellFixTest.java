package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** Mistakes fixed after a campaign is made: only in posts still to go, and the AI may fix spelling only. */
public class SpellFixTest {
    private static Campaign.Item post(String id, String text, String headline, Campaign.State state) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.text = text;
        it.headline = headline;
        it.state = state;
        return it;
    }

    @Test
    public void aRedrawnPictureKeepsThePostsOwnPhoto() {
        Campaign c = new Campaign();
        Product p = new Product();
        p.id = "gown";
        p.name = "Ankara gown";
        p.more.add("gown-1");
        p.more.add("gown-2");
        c.brief.products.add(p);
        Campaign.Item it = null;
        for (int i = 0; i < 50 && it == null; i++) { // a post that was given one of the extra photos
            if (!p.photoFor("post" + i).equals("gown")) {
                it = post("post" + i, "Ankara gown, new in.", "New in", Campaign.State.PLANNED);
            }
        }
        it.product = "gown";
        c.items.add(it);
        List<Campaign.Item> items = new ArrayList<Campaign.Item>();
        items.add(it);
        SpellFix.redraw(c, items);
        String own = Catalog.PHOTO + Catalog.safe(p.photoFor(it.id));
        org.junit.Assert.assertTrue(it.imageHtml, it.imageHtml.contains(own + "\"") || it.imageHtml.contains(own + "'") || it.imageHtml.contains(own + ")"));
    }

    @Test
    public void aMisspeltNameIsReplacedInPostsStillToGoOnly() {
        Campaign c = new Campaign();
        c.items.add(post("a", "New at adaa's shoes: sandals for ₦8,000.", "Adaa's Shoes sale", Campaign.State.PLANNED));
        c.items.add(post("b", "Adaa's Shoes is open.", "", Campaign.State.POSTED));
        c.items.add(post("c", "Shoes from Adaa's Shoesmith stay.", "", Campaign.State.PLANNED));
        List<Campaign.Item> redraw = new ArrayList<Campaign.Item>();
        assertEquals(1, SpellFix.replace(c, "Adaa's Shoes", "Ada's Shoes", redraw));
        assertEquals("New at Ada's Shoes: sandals for ₦8,000.", c.items.get(0).text);
        assertEquals("Ada's Shoes sale", c.items.get(0).headline);
        assertEquals("the post already out stays", "Adaa's Shoes is open.", c.items.get(1).text);
        assertEquals("only whole words", "Shoes from Adaa's Shoesmith stay.", c.items.get(2).text);
        assertEquals("its picture shows the headline, so it's drawn again", 1, redraw.size());
    }

    @Test
    public void theAiFixesSpellingButCantChangePricesOrLinks() {
        String post = "Our new sandels are here! Only ₦8,000. Order: wa.me/2348031234567";
        CampaignPlanner.Brain good = (s, p, t) -> "Our new sandals are here! Only ₦8,000. Order: wa.me/2348031234567";
        CampaignPlanner.Brain bad = (s, p, t) -> "Our new sandals are here! Only ₦6,000. Order: wa.me/2348031234567";
        CampaignPlanner.Brain chatty = (s, p, t) -> "Sure! Here is the corrected post with better wording and more energy: " + post;
        assertEquals("Our new sandals are here! Only ₦8,000. Order: wa.me/2348031234567", SpellFix.fix(good, post));
        assertEquals("a changed price is refused", post, SpellFix.fix(bad, post));
        assertEquals("more than spelling is refused", post, SpellFix.fix(chatty, post));
        assertEquals(post, SpellFix.fix((s, p, t) -> null, post));
    }
}
