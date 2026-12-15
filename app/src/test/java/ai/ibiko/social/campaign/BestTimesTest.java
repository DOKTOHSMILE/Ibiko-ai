package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

/** The best times heatmap: day by part of the day, scored per post so a busy slot doesn't win on numbers alone. */
public class BestTimesTest {
    private static final TimeZone LAGOS = TimeZone.getTimeZone("Africa/Lagos");

    private static long at(int dayOfWeek, int hour) {
        Calendar c = Calendar.getInstance(LAGOS);
        c.clear();
        c.set(2026, Calendar.DECEMBER, 7, hour, 0); // a Monday
        c.add(Calendar.DAY_OF_MONTH, dayOfWeek);
        return c.getTimeInMillis();
    }

    private static Library.Row row(String id, long at, int reactions, int talk) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.at = at;
        it.state = Campaign.State.POSTED;
        it.postedAt = at;
        Results.Count n = new Results.Count();
        n.reactions = reactions;
        n.talk = talk;
        return new Library.Row(new Campaign(), it, n);
    }

    @Test
    public void namesTheBestSlotOnceThereIsEnough() {
        List<Library.Row> rows = new ArrayList<Library.Row>();
        for (int i = 0; i < 6; i++) {
            rows.add(row("m" + i, at(0, 9), 5, 0)); // Monday mornings: many posts, a little each
        }
        rows.add(row("s1", at(5, 19), 4, 1)); // Saturday evening
        List<Sales.Sale> sales = new ArrayList<Sales.Sale>();
        Sales.Sale sold = new Sales.Sale();
        sold.item = "s1";
        sales.add(sold);
        BestTimes.Map few = BestTimes.of(rows, sales, LAGOS);
        assertFalse(few.enough());
        assertTrue(few.line(), few.line().startsWith("Not enough data yet: 7 of 8"));

        rows.add(row("s2", at(5, 20), 2, 0));
        BestTimes.Map m = BestTimes.of(rows, sales, LAGOS);
        assertTrue(m.enough());
        assertEquals("Saturday", BestTimes.DAY_NAMES[m.bestDay]);
        assertEquals("Evening", BestTimes.PARTS[m.bestPart]);
        assertEquals("the sale counts 10", 4 + 3 + 10 + 2, m.score[5][2]);
        assertEquals(6, m.posts[0][0]);
        assertTrue(m.line(), m.line().startsWith("Best so far: Saturday evening."));
    }

    @Test
    public void splitsTheDayIntoFourParts() {
        assertEquals(0, BestTimes.part(6));
        assertEquals(1, BestTimes.part(12));
        assertEquals(2, BestTimes.part(20));
        assertEquals(3, BestTimes.part(23));
        assertEquals(3, BestTimes.part(2));
    }
}
