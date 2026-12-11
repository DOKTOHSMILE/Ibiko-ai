package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.util.Collections;
import java.util.TimeZone;

/** The week in one picture, and the next campaign asked for from what worked. */
public class WeeklyReportTest {
    @Test
    public void theWeeksNumbersAndPage() throws Exception {
        long now = 10L * 86_400_000L;
        Results r = new Results(Files.createTempDirectory("wk").toFile());
        Campaign c = new Campaign();
        c.name = "Shoe <sale>";
        Campaign.Item a = new Campaign.Item();
        a.id = "a";
        a.network = "facebook";
        a.text = "Our best shoes this week";
        a.state = Campaign.State.POSTED;
        a.at = now - 3_600_000L;
        Campaign.Item old = new Campaign.Item();
        old.id = "o";
        old.state = Campaign.State.POSTED;
        old.at = now - 9 * 86_400_000L;
        c.items.add(a);
        c.items.add(old);
        r.views("a", "450 views", now);
        Lead l = new Lead();
        l.kind = Lead.Kind.LEAD;
        l.at = now - 1000;
        WeeklyReport.Week w = WeeklyReport.of(Collections.singletonList(c), Collections.singletonList(l), r, now, TimeZone.getTimeZone("UTC"));
        assertEquals("only this week's", 1, w.posts);
        assertEquals(450, w.views);
        assertEquals(1, w.leads);
        String html = WeeklyReport.html(w, "Ada's Shoes", TimeZone.getTimeZone("UTC"));
        assertTrue(html.contains("Ada's Shoes") && html.contains("450") && html.contains("Shoe &lt;sale&gt;"));
        assertEquals("the old post was the week before", 1, w.before.posts);
        assertTrue(html, html.contains("compare with the week before"));
    }

    @Test
    public void thePictureIsLabelledWithTheBusinessThatPosted() {
        long now = 20L * 86_400_000L;
        Campaign posted = new Campaign();
        posted.brief.business = "Ada's Cakes";
        for (int i = 0; i < 2; i++) {
            Campaign.Item it = new Campaign.Item();
            it.at = now - (i + 1) * 3_600_000L;
            it.state = Campaign.State.POSTED;
            posted.items.add(it);
        }
        Campaign planned = new Campaign(); // last in the file, nothing out this week
        planned.brief.business = "Tunde's Shoes";
        Campaign.Item later = new Campaign.Item();
        later.at = now + 86_400_000L;
        later.state = Campaign.State.PLANNED;
        planned.items.add(later);
        assertEquals("Ada's Cakes", WeeklyReport.business(java.util.Arrays.asList(posted, planned), now));
        assertEquals("", WeeklyReport.business(java.util.Arrays.asList(planned), now));
    }

    @Test
    public void theChangeFromLastWeek() {
        assertEquals("\u25B2 50%", WeeklyReport.change(3, 2));
        assertEquals("\u25BC 25%", WeeklyReport.change(3, 4));
        assertEquals("new", WeeklyReport.change(5, 0));
        assertEquals("", WeeklyReport.change(4, 4));
    }

    @Test
    public void theNextCampaignIsAskedFromWhatWorked() {
        Campaign c = new Campaign();
        c.name = "Sourcing";
        c.days = 14;
        c.brief.business = "General goods buying";
        Campaign.Item it = new Campaign.Item();
        it.network = "x";
        it.text = "Hi";
        c.items.add(it);
        String ask = CampaignBest.followUp(c, null, TimeZone.getTimeZone("UTC"));
        assertTrue(ask, ask.startsWith("Plan a marketing campaign for my business: General goods buying")
                && ask.contains("follow-up to “Sourcing”") && ask.contains("14 days") && ask.contains("on X"));
    }
}
