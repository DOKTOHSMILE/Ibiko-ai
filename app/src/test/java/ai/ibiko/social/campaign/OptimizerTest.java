package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.TimeZone;

import org.junit.Test;

/** A running campaign tunes itself from its results: times, the A/B style, and a theme that does worst. */
public class OptimizerTest {
    private static final TimeZone ZONE = TimeZone.getTimeZone("Africa/Lagos");

    private static long at(int day, int hour) {
        Calendar c = Calendar.getInstance(ZONE);
        c.clear();
        c.set(2026, Calendar.DECEMBER, day, hour, 0);
        return c.getTimeInMillis();
    }

    private static Campaign.Item item(Campaign c, String id, long at, String style, String theme, Campaign.State st) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.at = at;
        it.style = style;
        it.theme = theme;
        it.account = "fb1";
        it.network = "facebook";
        it.text = "Fresh cakes for your weekend, from ₦5,000. Chat with us: https://wa.me/2348000000000";
        it.state = st;
        c.items.add(it);
        return it;
    }

    private static void score(Results r, String id, int reactions, int talk) {
        Results.Count n = new Results.Count();
        n.reactions = reactions;
        n.talk = talk;
        r.counts.put(id, n);
    }

    @Test
    public void clearResultsMoveTimesPickTheWinningStyleAndDropTheWeakTheme() throws Exception {
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        Results r = new Results(java.nio.file.Files.createTempDirectory("res").toFile());
        // out so far: evenings and style B do clearly better; the theme "discounts" does worst
        score(r, item(c, "p1", at(1, 9), "A", "discounts", Campaign.State.POSTED).id, 1, 0);
        score(r, item(c, "p2", at(1, 19), "B", "baking stories", Campaign.State.POSTED).id, 6, 2);
        score(r, item(c, "p3", at(2, 9), "A", "discounts", Campaign.State.POSTED).id, 0, 0);
        score(r, item(c, "p4", at(2, 19), "B", "baking stories", Campaign.State.POSTED).id, 5, 3);
        // to come
        Campaign.Item n1 = item(c, "n1", at(5, 9), "A", "discounts", Campaign.State.PLANNED);
        Campaign.Item n2 = item(c, "n2", at(6, 10), "B", "baking stories", Campaign.State.PLANNED);
        Campaign.Item soon = item(c, "n3", at(3, 9), "A", "discounts", Campaign.State.PLANNED);
        long now = at(3, 8); // n3 is due within the hour: left as it is
        Optimizer.Change ch = Optimizer.tune(c, r, ZONE, now);
        assertTrue(ch.any());
        assertEquals(19, hour(n1.at));
        assertEquals(19, hour(n2.at));
        assertEquals(9, hour(soon.at));
        assertEquals("B", n1.style);
        assertEquals("baking stories", n1.theme);
        assertTrue(ch.rewrite.contains(n1));
        assertFalse(ch.rewrite.contains(soon));
        assertEquals(3, ch.notes.size());
        assertTrue(ch.notes.get(0), ch.notes.get(0).startsWith("Moved 2 posts to evenings"));
        // a day must pass before the next change
        assertFalse(Optimizer.tune(c, r, ZONE, now + 3_600_000L).any());
    }

    @Test
    public void aPostingWindowIsNotBrokenWhenEveningsDidBetter() throws Exception {
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        c.postFrom = 8 * 60;
        c.postTo = 12 * 60;
        Results r = new Results(java.nio.file.Files.createTempDirectory("res").toFile());
        score(r, item(c, "p1", at(1, 9), "A", "discounts", Campaign.State.POSTED).id, 1, 0);
        score(r, item(c, "p2", at(1, 19), "B", "baking stories", Campaign.State.POSTED).id, 6, 2);
        score(r, item(c, "p3", at(2, 9), "A", "discounts", Campaign.State.POSTED).id, 0, 0);
        score(r, item(c, "p4", at(2, 19), "B", "baking stories", Campaign.State.POSTED).id, 5, 3);
        Campaign.Item n1 = item(c, "n1", at(5, 9), "A", "discounts", Campaign.State.PLANNED);
        long now = at(3, 8);
        Optimizer.Change ch = Optimizer.tune(c, r, ZONE, now);
        assertEquals(9, hour(n1.at));
        assertTrue(CampaignPlanner.inWindow(n1.at, ZONE, c.postFrom, c.postTo));
        assertEquals("B", n1.style);
        assertTrue(ch.any());
        assertTrue(ch.notes.stream().noneMatch(s -> s.startsWith("Moved ")));
    }

    @Test
    public void tooLittleEvidenceChangesNothing() throws Exception {
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        Results r = new Results(java.nio.file.Files.createTempDirectory("res").toFile());
        score(r, item(c, "p1", at(1, 9), "A", "x", Campaign.State.POSTED).id, 1, 0);
        score(r, item(c, "p2", at(1, 19), "B", "x", Campaign.State.POSTED).id, 2, 0);
        item(c, "n1", at(5, 9), "A", "x", Campaign.State.PLANNED);
        assertFalse(Optimizer.tune(c, r, ZONE, at(3, 8)).any());
        c.optimize = false;
        assertFalse(Optimizer.tune(c, r, ZONE, at(3, 8)).any());
    }

    @Test
    public void aRewriteMustKeepEveryLinkAndPrice() {
        String original = "Fresh cakes from ₦5,000. Chat: https://wa.me/2348000000000";
        assertNull(Optimizer.checked(original, "Our cakes are the best in town, come and see us today!", 1200));
        assertEquals("Ever wanted cake on a Tuesday? From ₦5,000 — chat: https://wa.me/2348000000000",
                Optimizer.checked(original, "\"Ever wanted cake on a Tuesday? From ₦5,000 — chat: https://wa.me/2348000000000\"", 1200));
        assertNull(Optimizer.checked(original, "x".repeat(300) + " ₦5,000 https://wa.me/2348000000000", 280));
    }

    @Test
    public void everyOtherPostIsInTheOtherStyle() {
        assertEquals("A", Optimizer.styleFor(0));
        assertEquals("B", Optimizer.styleFor(1));
        assertTrue(Optimizer.describe("B").contains("story"));
    }

    private static int hour(long at) {
        Calendar c = Calendar.getInstance(ZONE);
        c.setTimeInMillis(at);
        return c.get(Calendar.HOUR_OF_DAY);
    }
}
