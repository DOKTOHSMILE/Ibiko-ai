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
        long now = 10 * LatePosts.DAY_MS;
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
}
