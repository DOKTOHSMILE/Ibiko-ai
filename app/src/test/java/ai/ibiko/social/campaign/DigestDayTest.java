package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.Collections;
import java.util.TimeZone;

/** A date's year is not a view count, and posts still to go today are not "tomorrow". */
public class DigestDayTest {
    @Test
    public void aYearIsNotViews() {
        assertEquals(-1, Results.viewsOn("Posted Dec 10, 2026 Views"));
        assertEquals(345, Results.viewsOn("10 Dec 2026\n345 views"));
        assertEquals(1200, Results.viewsOn("12/10/2026 views · 1.2K views"));
        assertEquals(2026, Results.viewsOn("2,026 views"));
    }

    @Test
    public void laterTodayIsNotTomorrow() {
        TimeZone z = TimeZone.getTimeZone("UTC");
        Calendar cal = Calendar.getInstance(z);
        cal.set(2026, Calendar.DECEMBER, 10, 20, 5, 0);
        long now = cal.getTimeInMillis();
        Campaign c = new Campaign();
        c.id = "d1";
        c.name = "Sourcing";
        c.status = Campaign.Status.ACTIVE;
        Campaign.Item tonight = new Campaign.Item();
        tonight.id = "t";
        tonight.network = "telegram";
        tonight.text = "Tonight's post";
        tonight.at = now + 3 * 60_000L;
        Campaign.Item tomorrow = new Campaign.Item();
        tomorrow.id = "m";
        tomorrow.network = "x";
        tomorrow.text = "Tomorrow's post";
        tomorrow.at = now + 15 * 3_600_000L;
        c.items.add(tonight);
        c.items.add(tomorrow);
        String s = Digest.compose(Collections.singletonList(c), Collections.<Lead>emptyList(), null, now, z);
        int later = s.indexOf("Later today:"), next = s.indexOf("Going out tomorrow:");
        assertTrue(s, later >= 0 && next > later);
        assertTrue(s.substring(later, next).contains("Tonight's post"));
        assertFalse(s.substring(next).contains("Tonight's post"));
        assertTrue(s.substring(next).contains("Tomorrow's post"));
    }
}
