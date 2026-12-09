package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import org.junit.Test;

/** Every campaign's posts on one calendar, by day and kind; a held post stays off until it is let go. */
public class ContentCalendarTest {
    private static final TimeZone ZONE = TimeZone.getTimeZone("Africa/Lagos");

    private static long at(int day, int hour) {
        Calendar c = Calendar.getInstance(ZONE);
        c.clear();
        c.set(2026, Calendar.DECEMBER, day, hour, 0);
        return c.getTimeInMillis();
    }

    private static Campaign.Item item(Campaign c, String id, long at, Campaign.State st) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.at = at;
        it.state = st;
        c.items.add(it);
        return it;
    }

    @Test
    public void postsAreGroupedByDayInTimeOrderWithTheirKind() {
        Campaign run = new Campaign();
        run.status = Campaign.Status.ACTIVE;
        item(run, "a", at(9, 18), Campaign.State.PLANNED);
        item(run, "b", at(9, 8), Campaign.State.POSTED);
        item(run, "c", at(10, 9), Campaign.State.FAILED);
        item(run, "x", at(2, 9), Campaign.State.POSTED); // outside the range asked
        Campaign draft = new Campaign();
        draft.status = Campaign.Status.DRAFT;
        item(draft, "d", at(10, 12), Campaign.State.PLANNED);
        Map<Integer, List<ContentCalendar.Entry>> days = ContentCalendar.days(Arrays.asList(run, draft), at(5, 0), at(20, 0), ZONE);
        assertEquals(2, days.size());
        List<ContentCalendar.Entry> ninth = days.get(20261209);
        assertEquals("b", ninth.get(0).item.id);
        assertEquals(ContentCalendar.Kind.POSTED, ninth.get(0).kind);
        assertEquals(ContentCalendar.Kind.PLANNED, ninth.get(1).kind);
        List<ContentCalendar.Entry> tenth = days.get(20261210);
        assertEquals(ContentCalendar.Kind.FAILED, tenth.get(0).kind);
        assertEquals(ContentCalendar.Kind.DRAFT, tenth.get(1).kind);
    }

    @Test
    public void aHeldPostIsOffTheScheduleUntilLetGo() {
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        Campaign.Item it = item(c, "a", at(9, 8), Campaign.State.PLANNED);
        ContentCalendar.hold(it);
        assertEquals(ContentCalendar.Kind.HELD, ContentCalendar.kind(c, it));
        assertTrue(c.planned().isEmpty()); // the runner won't post it
        c.status = Campaign.Status.DONE; // only held posts were left, so the campaign ended
        ContentCalendar.letGo(c, it, at(12, 10));
        assertEquals(Campaign.State.PLANNED, it.state);
        assertEquals(at(12, 10), it.at); // its time had passed: it goes at the next run
        assertEquals(Campaign.Status.ACTIVE, c.status);
        Campaign.Item posted = item(c, "p", at(9, 9), Campaign.State.POSTED);
        ContentCalendar.hold(posted);
        assertEquals(Campaign.State.POSTED, posted.state); // one already out can't be held
    }

    @Test
    public void monthsStartOnTheFirst() {
        long m = ContentCalendar.monthStart(at(9, 15), 1, ZONE);
        assertEquals(20270101, ContentCalendar.day(m, ZONE));
    }
}
