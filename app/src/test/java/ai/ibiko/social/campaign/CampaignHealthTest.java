package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.TimeZone;
import org.junit.Test;

public class CampaignHealthTest {
    private static Campaign camp(long now) {
        Campaign c = new Campaign();
        c.id = "c";
        c.status = Campaign.Status.ACTIVE;
        Campaign.Item a = new Campaign.Item();
        a.id = "a";
        a.account = "gone";
        a.at = now + 3_600_000L;
        a.imageHtml = "<div>x</div>";
        Campaign.Item b = new Campaign.Item();
        b.id = "b";
        b.at = now - 2 * 3_600_000L;
        c.items.add(a);
        c.items.add(b);
        return c;
    }

    @Test
    public void listsWhatWouldStopThePostsProblemsFirst() {
        long now = 100L * 86_400_000L;
        CampaignHealth.Phone p = new CampaignHealth.Phone();
        p.batteryExempt = false;
        p.exactAlarms = false;
        List<CampaignHealth.Issue> got = CampaignHealth.check(camp(now), id -> null, p, now);
        assertTrue(got.get(0).text, got.get(0).text.contains("removed"));
        assertEquals(4, CampaignHealth.problems(got)); // account, picture, past post, battery
        assertEquals(CampaignHealth.Fix.PICTURES, got.get(1).fix);
        assertTrue(got.get(2).text, got.get(2).text.startsWith("1 post is already past"));
        CampaignHealth.Issue last = got.get(got.size() - 1);
        assertFalse(last.problem);
        assertEquals("Add to calendar", last.button());
    }

    @Test
    public void aHealthyCampaignOnAGoodPhoneHasNoProblems() {
        long now = 100L * 86_400_000L;
        Campaign c = new Campaign();
        c.status = Campaign.Status.ACTIVE;
        c.calendar = true;
        assertTrue(CampaignHealth.check(c, id -> null, new CampaignHealth.Phone(), now).isEmpty());
    }

    @Test
    public void todaySaysLateFirstThenTheNextPost() {
        long now = 100L * 86_400_000L + 12 * 3_600_000L;
        Campaign c = camp(now);
        Campaign.Item out = new Campaign.Item();
        out.at = now - 3_600_000L;
        out.state = Campaign.State.POSTED;
        c.items.add(out);
        TodaySummary t = TodaySummary.of(java.util.Collections.singletonList(c), now, TimeZone.getTimeZone("UTC"));
        assertEquals(1, t.late);
        assertEquals(1, t.posted);
        assertEquals(1, t.toGo);
        assertEquals(now + 3_600_000L, t.next);
        java.text.DateFormat f = new java.text.SimpleDateFormat("HH:mm");
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        assertEquals("1 post is late", t.headline(f));
        assertEquals("1 out · 1 to go today", t.line());
    }
}
