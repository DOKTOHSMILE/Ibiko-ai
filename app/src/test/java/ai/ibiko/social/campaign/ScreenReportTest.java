package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import ai.ibiko.chat.SlashPrompts;

/** "/today", "/campaigns" and the rest answer in the chat with what the screen shows; no prompt opens a screen. */
public class ScreenReportTest {
    @Test
    public void noSlashPromptOpensAScreen() {
        for (SlashPrompts.Entry e : SlashPrompts.ALL) {
            assertNull(e.name, e.screen);
        }
        assertEquals(ScreenReport.TODAY, ScreenReport.which("/today"));
        assertEquals(ScreenReport.ACCOUNTS, ScreenReport.which("/Social accounts"));
        assertNull(ScreenReport.which("today"));
        assertNull(ScreenReport.which("/today is sunny"));
    }

    @Test
    public void todayAndCampaignsAreWrittenOut() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        long now = 1_765_000_000_000L - 1_765_000_000_000L % 86_400_000L + 12 * 3_600_000L; // noon
        Campaign c = new Campaign();
        c.id = "c1";
        c.name = "Cake week";
        c.status = Campaign.Status.ACTIVE;
        Campaign.Item done = new Campaign.Item();
        done.network = "facebook";
        done.text = "Fresh cakes today";
        done.at = now - 2 * 3_600_000L;
        done.state = Campaign.State.POSTED;
        Campaign.Item next = new Campaign.Item();
        next.network = "x";
        next.text = "Order before Friday";
        next.at = now + 3 * 3_600_000L;
        c.items.addAll(Arrays.asList(done, next));
        List<Campaign> all = new ArrayList<Campaign>(Arrays.asList(c));
        String today = ScreenReport.today(all, now, utc);
        assertTrue(today, today.contains("1 posted") && today.contains("1 to go") && today.contains("Fresh cakes today")
                && today.contains("Order before Friday") && today.contains("Cake week"));
        String camps = ScreenReport.campaigns(all, now, utc);
        assertTrue(camps, camps.contains("Cake week") && camps.contains("Running") && camps.contains("1 posted, 1 to go")
                && camps.contains("Next post"));
        assertTrue(ScreenReport.products(new ArrayList<Product>()).contains("empty"));
    }
}
