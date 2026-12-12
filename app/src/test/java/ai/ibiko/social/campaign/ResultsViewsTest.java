package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.TimeZone;

import org.junit.Test;

/** Views read from each post's own page: the post's count, in any of the forms the networks write it. */
public class ResultsViewsTest {
    @Test
    public void readsTheFormsTheNetworksUse() {
        assertEquals(1200, Results.viewsOn("Ada's Bakery\nFresh cakes today\n1.2K Views\nReply 45 views"));
        assertEquals(2431, Results.viewsOn("2,431 plays"));
        assertEquals(350, Results.viewsOn("350 impressions"));
        assertEquals(3_000_000, Results.viewsOn("3M views"));
        assertEquals(87, Results.viewsOn("87 people reached"));
        assertEquals(-1, Results.viewsOn("12 likes · 3 comments"));
        assertEquals(-1, Results.viewsOn(null));
    }

    @Test
    public void viewsOnlyGrowAreSavedAndSummed() throws Exception {
        File dir = Files.createTempDirectory("views").toFile();
        Results r = new Results(dir);
        assertTrue(r.viewsDue("p1", 1000));
        assertTrue(r.views("p1", "540 views", 1000));
        assertFalse(r.views("p1", "12 views", 2000)); // a reply's count, misread: kept at 540
        assertFalse(r.viewsDue("p1", 3000));
        assertTrue(r.viewsDue("p1", 2000 + Results.VIEWS_EVERY_MS));
        r.save();
        Results again = new Results(dir);
        assertEquals(540, again.of("p1").views);

        Campaign c = new Campaign();
        Campaign.Item it = new Campaign.Item();
        it.id = "p1";
        it.state = Campaign.State.POSTED;
        it.text = "Fresh cakes";
        c.items.add(it);
        assertTrue(again.summary(c, TimeZone.getTimeZone("UTC")), again.summary(c, TimeZone.getTimeZone("UTC")).contains("Seen 540 times"));
    }

    /** A long number joined to "views" (an id, a time) is not a count: the weekly report showed 2,147,483,647 views. */
    @Test
    public void longNumbersAreNotViews() {
        assertEquals(-1, Results.viewsOn("post 17339876543210987 views"));
        assertEquals(-1, Results.viewsOn("id1733987654321 views"));
        assertEquals(-1, Results.viewsOn("4B views"));
        assertEquals(1200, Results.viewsOn("1.2K Views"));
        assertEquals(2431, Results.viewsOn("2,431 plays"));
        assertEquals(350, Results.viewsOn("350 impressions"));
    }
}
