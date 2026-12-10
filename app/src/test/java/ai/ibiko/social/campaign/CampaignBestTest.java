package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.util.Calendar;
import java.util.Collections;
import java.util.TimeZone;

/** The best post and the best time of day, from the counts kept; TikTok and Threads named by the owner are handed over. */
public class CampaignBestTest {
    private static Campaign.Item posted(String id, int hour, String text) {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.set(2026, Calendar.DECEMBER, 10, hour, 0, 0);
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.network = "facebook";
        it.text = text;
        it.state = Campaign.State.POSTED;
        it.at = cal.getTimeInMillis();
        return it;
    }

    @Test
    public void namesTheBestPostAndTime() throws Exception {
        Results r = new Results(Files.createTempDirectory("best").toFile());
        Campaign c = new Campaign();
        c.items.add(posted("a", 9, "Morning tip"));
        c.items.add(posted("b", 19, "Evening offer for you"));
        c.items.add(posted("c", 13, "Lunch note"));
        r.views("a", "120 views", 1);
        r.views("b", "900 views", 1);
        CampaignBest.Found f = CampaignBest.of(c, r, TimeZone.getTimeZone("UTC"));
        assertEquals("b", f.post.id);
        assertEquals(19, f.hour);
        assertEquals("evening", f.part);
        String w = CampaignBest.words(c, r, TimeZone.getTimeZone("UTC"));
        assertTrue(w, w.contains("Best post") && w.contains("Evening offer") && w.contains("around 19:00"));
        assertEquals("nothing yet", "", CampaignBest.words(new Campaign(), r, TimeZone.getTimeZone("UTC")));
    }

    @Test
    public void tikTokAndThreadsWhenNamed() {
        java.util.List<String> got = CampaignCommand.shareable(Collections.<ai.ibiko.social.Platform>emptySet(),
                Collections.<String>emptySet(), "post it on TikTok and Threads too");
        assertTrue(got.toString(), got.contains("tiktok") && got.contains("threads"));
        assertEquals("TikTok", CampaignRunner.shown("tiktok"));
        assertEquals(300, CampaignPlanner.maxChars("tiktok"));
        Campaign v = new Campaign();
        Campaign.Item tt = new Campaign.Item();
        tt.network = "tiktok";
        assertTrue("a TikTok post goes as a video", CampaignRunner.clipWanted(v, tt, Collections.singletonList(new java.io.File("p.jpg"))));
    }
}
