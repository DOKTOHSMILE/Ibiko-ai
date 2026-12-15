package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

/** The planner's sums: weeks, moving a post to another day at its own time, and late posts. */
public class PlannerTest {
    private static final TimeZone LAGOS = TimeZone.getTimeZone("Africa/Lagos");

    private static long at(int y, int m, int d, int h, int min) {
        Calendar c = Calendar.getInstance(LAGOS);
        c.clear();
        c.set(y, m - 1, d, h, min);
        return c.getTimeInMillis();
    }

    @Test
    public void aWeekStartsOnTheFirstWeekdayAndMoves() {
        long wed = at(2026, 12, 16, 15, 30);
        long start = ContentCalendar.weekStart(wed, 0, LAGOS);
        Calendar c = Calendar.getInstance(LAGOS);
        c.setTimeInMillis(start);
        assertEquals(c.getFirstDayOfWeek(), c.get(Calendar.DAY_OF_WEEK));
        assertEquals(0, c.get(Calendar.HOUR_OF_DAY));
        assertTrue(start <= wed && wed < start + 7L * 24 * 3600_000L);
        assertEquals(start + 7L * 24 * 3600_000L, ContentCalendar.weekStart(wed, 1, LAGOS));
    }

    @Test
    public void aDraggedPostKeepsItsTimeAndNeverGoesIntoThePast() {
        long now = at(2026, 12, 15, 10, 0);
        Campaign.Item it = new Campaign.Item();
        it.state = Campaign.State.PLANNED;
        it.at = at(2026, 12, 16, 18, 45);
        it.tries = 2;
        assertEquals("", ContentCalendar.moveTo(it, 20261219, LAGOS, now));
        assertEquals(at(2026, 12, 19, 18, 45), it.at);
        assertEquals(0, it.tries);
        assertEquals("That time has passed; pick today or a later day.", ContentCalendar.moveTo(it, 20261214, LAGOS, now));
        assertEquals(at(2026, 12, 19, 18, 45), it.at);
        Campaign.Item out = new Campaign.Item();
        out.state = Campaign.State.POSTED;
        out.at = it.at;
        assertEquals("Only a post still to go out can move.", ContentCalendar.moveTo(out, 20261220, LAGOS, now));
    }

    @Test
    public void latePostsAreTheActiveOnesPastTheirTime() {
        long now = at(2026, 12, 15, 10, 0);
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        Campaign.Item late = new Campaign.Item();
        late.state = Campaign.State.PLANNED;
        late.at = now - 3600_000L;
        Campaign.Item soon = new Campaign.Item();
        soon.state = Campaign.State.PLANNED;
        soon.at = now - 60_000L;
        Campaign.Item done = new Campaign.Item();
        done.state = Campaign.State.POSTED;
        done.at = now - 7200_000L;
        c.items.add(late);
        c.items.add(soon);
        c.items.add(done);
        List<ContentCalendar.Entry> found = ContentCalendar.late(Collections.singletonList(c), now, 15 * 60_000L);
        assertEquals(1, found.size());
        assertTrue(found.get(0).item == late);
        c.status = Campaign.Status.PAUSED;
        assertTrue("a paused campaign isn't late", ContentCalendar.late(Collections.singletonList(c), now, 15 * 60_000L).isEmpty());
    }
}
