package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

/** The best posts across campaigns, ranked, and one put out again at its good hour. */
public class BestPostsTest {
    private static Campaign.Item post(String id, String text, long at) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.network = "facebook";
        it.text = text;
        it.state = Campaign.State.POSTED;
        it.at = at;
        return it;
    }

    @Test
    public void rankedAndPostedAgain() throws Exception {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        long day = 86_400_000L, now = 20 * day + 12 * 3_600_000L; // noon
        Results r = new Results(Files.createTempDirectory("best").toFile());
        Campaign a = new Campaign();
        a.id = "a";
        a.status = Campaign.Status.DONE;
        a.items.add(post("a1", "Phones at fair prices", 2 * day + 18 * 3_600_000L)); // 6 pm
        a.items.add(post("a2", "Quiet one", 3 * day));
        Campaign b = new Campaign();
        b.id = "b";
        b.items.add(post("b1", "Cars this week", 4 * day));
        r.views("a1", "900 views", now);
        r.views("b1", "100 views", now);
        List<BestPosts.Pick> top = BestPosts.top(Arrays.asList(a, b), r, 10);
        assertEquals(2, top.size()); // a post with no response is left out
        assertEquals("a1", top.get(0).item.id);

        Campaign.Item n = BestPosts.postAgain(a, top.get(0).item, now, utc);
        assertEquals(Campaign.State.PLANNED, n.state);
        assertEquals("today at 6 pm, the hour it did well", 20 * day + 18 * 3_600_000L, n.at);
        assertEquals("Phones at fair prices", n.text);
        assertEquals(Campaign.Status.ACTIVE, a.status);
        assertTrue(BestPosts.newVersion(top.get(0)).contains("Phones at fair prices"));
    }
}
