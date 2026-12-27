package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import android.view.View;

/** A report of any kind is one card in the chat: title, figures and sections. */
@RunWith(RobolectricTestRunner.class)
public class ReportCardTest {
    @Test
    public void aReportAsksForTheRightCard() {
        assertEquals("campaigns", Reports.forAsk("How are the campaigns doing?"));
        assertEquals("sales", Reports.forAsk("Show me the sales numbers"));
        assertEquals("followers", Reports.forAsk("What's the follower report?"));
        assertEquals("today", Reports.forAsk("Give me today's digest"));
        assertEquals("clients", Reports.forAsk("Show me the client report"));
        assertNull(Reports.forAsk("Plan a week of posts for the bakery"));
    }

    @Test
    public void anyReportDrawsAsTheSameCard() {
        String body = "# Campaigns\n2 campaigns\n|Running|1\n|Posts out|6\n## Campaigns\n- Sapele plots · active · 6 posted\n";
        ReportCard.Parsed p = ReportCard.parse(body);
        assertEquals("Campaigns", p.title);
        assertEquals("2 campaigns", p.subtitle);
        assertEquals("Running", p.stats.get(0)[0]);
        assertEquals("1", p.stats.get(0)[1]);
        assertEquals("Sapele plots · active · 6 posted", p.sections.get(0).lines.get(0));
        View card = ReportCard.make(RuntimeEnvironment.getApplication(), body);
        assertEquals("report_card", card.getTag());
        assertTrue(card.getContentDescription().toString().contains("Posts out 6"));
        assertTrue(card.getContentDescription().toString().contains("Sapele plots"));
    }

    @Test
    public void aReportStaysAReportInTheChat() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("reports").toFile();
        ai.ibiko.chat.ChatBook book = new ai.ibiko.chat.ChatBook(new java.io.File(dir, "chats.json"));
        book.add("assistant", "report", "# Sales\nThis month\n|Taken|0\n", "talk");
        assertEquals("report", book.current().messages.get(0).kind);
        String said = book.transcript(2000);
        assertTrue(said.contains("Sales report"));
        assertTrue(!said.contains("|Taken|"));
        ai.ibiko.chat.ChatBook again = new ai.ibiko.chat.ChatBook(new java.io.File(dir, "chats.json"));
        assertEquals("report", again.current().messages.get(0).kind);
    }
}
