package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import org.junit.Test;

/** The overview's numbers: posts that went out (no handovers), their reactions, comments and views, and this month's sales. */
public class ActivitySummaryTest {

    private static Campaign.Item item(String id, Campaign.State state, boolean handoff) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.state = state;
        it.handoff = handoff;
        return it;
    }

    @Test
    public void countsOnlyPostsThatWentOut() {
        Campaign c = new Campaign();
        c.id = "c1";
        c.items.add(item("a", Campaign.State.POSTED, false));
        c.items.add(item("b", Campaign.State.POSTED, false));
        c.items.add(item("c", Campaign.State.PLANNED, false));
        c.items.add(item("d", Campaign.State.POSTED, true));
        Map<String, Results.Count> counts = new HashMap<String, Results.Count>();
        for (String id : new String[]{"a", "b", "c", "d"}) {
            Results.Count n = new Results.Count();
            n.reactions = 5;
            n.talk = 2;
            n.views = 100;
            counts.put(id, n);
        }
        List<Sales.Sale> sold = new ArrayList<Sales.Sale>();
        long month = ActivitySummary.monthStart(1_765_000_000_000L, TimeZone.getTimeZone("Africa/Lagos"));
        Sales.Sale before = new Sales.Sale();
        before.at = month - 1;
        before.amount = 9_000;
        Sales.Sale in = new Sales.Sale();
        in.at = month + 1;
        in.amount = 15_000;
        sold.add(before);
        sold.add(in);
        ActivitySummary s = ActivitySummary.of(java.util.Collections.singletonList(c), counts::get, sold, month);
        assertEquals(2, s.posts);
        assertEquals(10, s.reactions);
        assertEquals(4, s.talk);
        assertEquals(200, s.views);
        assertEquals(1, s.sales);
        assertEquals(15_000, s.salesTotal);
    }

    @Test
    public void theMonthStartsAtMidnightOnTheFirst() {
        TimeZone lagos = TimeZone.getTimeZone("Africa/Lagos");
        java.util.Calendar cal = java.util.Calendar.getInstance(lagos);
        cal.setTimeInMillis(ActivitySummary.monthStart(1_765_000_000_000L, lagos));
        assertEquals(1, cal.get(java.util.Calendar.DAY_OF_MONTH));
        assertEquals(0, cal.get(java.util.Calendar.HOUR_OF_DAY));
        assertEquals(0, cal.get(java.util.Calendar.MINUTE));
    }

    @Test
    public void newFeedbackIsSinceLastSeenAndNeverBelowZero() {
        assertEquals(3, ActivitySummary.unseen(10, 7));
        assertEquals(0, ActivitySummary.unseen(5, 7));
    }
}
