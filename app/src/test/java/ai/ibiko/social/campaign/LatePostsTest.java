package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LatePostsTest {
    private static Campaign.Item due(long at) {
        Campaign.Item it = new Campaign.Item();
        it.at = at;
        it.state = Campaign.State.PLANNED;
        return it;
    }

    @Test
    public void aPostOnTimeGoesWhateverTheChoice() {
        long now = 10 * LatePosts.DAY_MS;
        LatePosts.Found f = new LatePosts.Found();
        assertTrue(LatePosts.go(due(now - 5 * 60_000L), LatePosts.SKIP, now, f));
        assertEquals(0, f.count);
    }

    @Test
    public void aLatePostIsSkippedMovedOrPostedAsChosen() {
        long now = 10 * LatePosts.DAY_MS + 15 * 3_600_000L; // mid-afternoon, so two hours earlier is still today
        long at = now - 2 * 3_600_000L;
        LatePosts.Found f = new LatePosts.Found();
        Campaign.Item skip = due(at);
        assertFalse(LatePosts.go(skip, LatePosts.SKIP, now, f));
        assertEquals(Campaign.State.SKIPPED, skip.state);
        assertTrue(skip.result, skip.result.contains("2 hours"));
        Campaign.Item moved = due(at);
        assertFalse(LatePosts.go(moved, LatePosts.TOMORROW, now, f));
        assertEquals(Campaign.State.PLANNED, moved.state);
        assertEquals(at + LatePosts.DAY_MS, moved.at);
        assertTrue(LatePosts.go(due(at), LatePosts.POST, now, f));
        assertEquals(3, f.count);
        assertEquals(2 * 3_600_000L, f.most);
        assertTrue(LatePosts.said(f), LatePosts.said(f).startsWith("3 posts came due up to 2 hours late"));
    }

    @Test
    public void anUnsetChoicePosts() {
        Campaign c = new Campaign();
        c.latePosts = "";
        assertEquals(LatePosts.POST, LatePosts.mode(c));
        c.latePosts = LatePosts.SKIP;
        assertEquals(LatePosts.SKIP, LatePosts.mode(Campaign.of(c.json())));
    }

    @Test
    public void aMissedDayPostsNowInsteadOfHidingOnALaterDay() {
        java.util.TimeZone was = java.util.TimeZone.getDefault();
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
        try {
            long now = 10 * LatePosts.DAY_MS + 12 * 3_600_000L;
            long yesterday = now - LatePosts.DAY_MS;
            Campaign.Item it = due(yesterday);
            assertTrue(LatePosts.go(it, LatePosts.TOMORROW, now, new LatePosts.Found()));
            assertEquals(yesterday, it.at);
            assertEquals(Campaign.State.PLANNED, it.state);
        } finally {
            java.util.TimeZone.setDefault(was);
        }
    }

    @Test
    public void postsLeftOnTheNextDayAfterAGapComeDueNow() {
        java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
        long day = LatePosts.DAY_MS;
        long start = 10 * day + 9 * 3_600_000L;
        long now = start + 3 * day + 3 * 3_600_000L; // afternoon of the fourth day
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        for (int d = 0; d < 6; d++) {
            if (d == 2) {
                continue; // the missed day
            }
            int n = d == 3 ? 4 : 2;
            for (int i = 0; i < n; i++) {
                Campaign.Item it = new Campaign.Item();
                it.state = d < 3 ? Campaign.State.POSTED : Campaign.State.PLANNED;
                it.at = start + d * day + i * 3_600_000L;
                if (d == 3 && i >= 2) {
                    it.state = Campaign.State.PLANNED;
                    it.at = now + (i - 1) * 3_600_000L; // still waiting, later today
                }
                c.items.add(it);
            }
        }
        assertEquals(2, LatePosts.pullMissedDays(c, now, utc));
        int due = 0;
        for (Campaign.Item it : c.items) {
            if (it.at == now && it.result != null && it.result.contains("goes out now")) {
                due++;
            }
        }
        assertEquals(2, due);
    }
}
