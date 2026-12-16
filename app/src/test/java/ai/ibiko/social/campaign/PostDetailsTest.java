package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.TimeZone;
import org.junit.Test;

public class PostDetailsTest {
    private static String all(List<String[]> rows) {
        StringBuilder b = new StringBuilder();
        for (String[] r : rows) {
            b.append(r[0]).append(": ").append(r[1]).append('\n');
        }
        return b.toString();
    }

    @Test
    public void postedPostShowsItsLinkAccountAndLateness() {
        Campaign c = new Campaign();
        c.name = "December gas sales";
        Campaign.Item it = new Campaign.Item();
        it.network = "x";
        it.state = Campaign.State.POSTED;
        it.checked = 1;
        it.url = "https://x.com/pgs/status/1";
        it.firstAt = 1_000_000L;
        it.postedAt = it.firstAt + 12 * 60_000L;
        it.text = "Buy the cylinder size that matches your cooking.";
        it.theme = "Right size";
        String s = all(PostDetails.of(c, it, "PGS", "12.5kg cylinder", TimeZone.getTimeZone("UTC")));
        assertTrue(s, s.contains("Where: X · PGS\n"));
        assertTrue(s, s.contains("State: Posted and checked\n"));
        assertTrue(s, s.contains("(12 min late)"));
        assertTrue(s, s.contains("Link: https://x.com/pgs/status/1\n"));
        assertTrue(s, s.contains("Campaign: December gas sales\n") && s.contains("Product: 12.5kg cylinder\n") && s.contains("Theme: Right size\n"));
    }

    @Test
    public void unconfirmedPostSaysTheLinkIsBeingLookedFor() {
        Campaign c = new Campaign();
        Campaign.Item it = new Campaign.Item();
        it.network = "facebook";
        it.state = Campaign.State.POSTED;
        String s = all(PostDetails.of(c, it, "", "", TimeZone.getTimeZone("UTC")));
        assertTrue(s, s.contains("State: Posted, not confirmed yet\n") && s.contains("Link: Not found yet"));
        assertEquals("on time", PostDetails.late(timed(60_000L)));
        assertEquals("3 h late", PostDetails.late(timed(3 * 3_600_000L)));
    }

    private static Campaign.Item timed(long lateBy) {
        Campaign.Item it = new Campaign.Item();
        it.firstAt = 1;
        it.postedAt = 1 + lateBy;
        return it;
    }
}
