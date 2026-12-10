package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import org.junit.Test;

/**
 * The planner's checks on what a brain sends back: an outline keeps only real days, times and chosen accounts and no
 * more posts a day than asked; a strategy with no calendar gets one made here; posts are matched to their slots, cut
 * to the network's length, and kept when the reply was cut off; pictures are made safe and filled as text.
 */
public class CampaignPlannerTest {
    private static final List<CampaignPlanner.Seat> SEATS = Arrays.asList(
            new CampaignPlanner.Seat("fb1", "facebook", "Cakes page"), new CampaignPlanner.Seat("x1", "x", "@cakes"));

    @Test
    public void anOutlineKeepsOnlyWhatChecksOut() {
        String reply = "<think>let me plan</think>Here it is: {\"name\":\"Cakes week\",\"themes\":[\"Fresh bakes\","
                + "{\"name\":\"Behind the oven\",\"angles\":[\"how we start at 5am\"]},\"Fresh bakes\"],"
                + "\"slots\":["
                + "{\"day\":1,\"time\":\"09:30\",\"account\":\"fb1\",\"theme\":\"Fresh bakes\",\"angle\":\"morning loaves\",\"product\":\"P2\"},"
                + "{\"day\":1,\"time\":\"12:00\",\"account\":\"fb1\",\"theme\":\"Fresh bakes\",\"angle\":\"a second post\"},"
                + "{\"day\":1,\"time\":\"18:00\",\"account\":\"fb1\",\"theme\":\"Fresh bakes\",\"angle\":\"one too many\"},"
                + "{\"day\":8,\"time\":\"09:00\",\"account\":\"fb1\",\"angle\":\"past the end\"},"
                + "{\"day\":2,\"time\":\"25:00\",\"account\":\"x1\",\"angle\":\"no such time\"},"
                + "{\"day\":2,\"time\":\"10:00\",\"account\":\"li9\",\"angle\":\"an account not chosen\"},"
                + "{\"day\":2,\"time\":\"10:00\",\"account\":\"x1\",\"angle\":\"\"},"
                + "{\"day\":2,\"time\":\"10:00\",\"account\":\"x1\",\"angle\":\"cupcake poll\",\"product\":9}]}";
        CampaignPlanner.Outline o = CampaignPlanner.outline(reply, SEATS, 7, 2, 3);
        assertNotNull(o);
        assertEquals("Cakes week", o.name);
        assertEquals(Arrays.asList("Fresh bakes", "Behind the oven"), o.themes); // the repeat dropped
        assertEquals(Arrays.asList("how we start at 5am"), o.angles.get("Behind the oven"));
        assertEquals(3, o.slots.size()); // two on day 1 (the third is one too many), and the poll
        assertEquals(9 * 60 + 30, o.slots.get(0).minute);
        assertEquals("P2 is the second product", 1, o.slots.get(0).product);
        assertEquals("a product not in the brief", -1, o.slots.get(2).product);
        assertNull("no usable slot", CampaignPlanner.outline("{\"slots\":[{\"day\":0}]}", SEATS, 7, 1));
        assertNull("not JSON", CampaignPlanner.outline("Sorry, I can't help.", SEATS, 7, 1));
    }

    @Test
    public void aStrategyWithoutACalendarGetsOneMadeHere() {
        String reply = "{\"name\":\"Cakes\",\"themes\":[{\"name\":\"Tips\",\"angles\":[\"a\",\"b\"]},\"Offers\"],"
                + "\"times\":{\"facebook\":[\"10:00\",\"20:00\"]}}";
        CampaignPlanner.Outline o = CampaignPlanner.outline(reply, SEATS, 3, 2, 2);
        assertNotNull(o);
        assertEquals("3 days x 2 accounts x 2 a day", 12, o.slots.size());
        Map<String, Integer> perAccountDay = new HashMap<String, Integer>();
        for (int i = 0; i < o.slots.size(); i++) {
            CampaignPlanner.Slot s = o.slots.get(i);
            assertTrue(s.day >= 1 && s.day <= 3 && s.minute >= 0 && s.minute < 24 * 60);
            assertFalse(s.angle.isEmpty());
            perAccountDay.merge(s.account + "@" + s.day, 1, Integer::sum);
            if (i > 0) {
                CampaignPlanner.Slot p = o.slots.get(i - 1);
                assertTrue("in time order", p.day < s.day || p.day == s.day && p.minute <= s.minute);
            }
            if (s.account.equals("fb1")) {
                // the network's own active times, shifted no more than ten minutes
                assertTrue(s.minute + "", Math.abs(s.minute - 600) <= 10 || Math.abs(s.minute - 1200) <= 10);
            }
        }
        for (int n : perAccountDay.values()) {
            assertEquals(2, n);
        }
        long withProduct = o.slots.stream().filter(s -> s.product >= 0).count();
        assertTrue("about two posts in three show a product", withProduct >= 7 && withProduct <= 9);
        CampaignPlanner.Outline big = CampaignPlanner.outline("{\"themes\":[\"T\"]}", SEATS, CampaignPlanner.MOST_DAYS,
                CampaignPlanner.MOST_PER_DAY, 0);
        assertEquals("never more than the most posts", CampaignPlanner.MOST_POSTS, big.slots.size());
    }

    @Test
    public void timesAndDaysAreRead() {
        assertEquals(0, CampaignPlanner.minute("0:00"));
        assertEquals(23 * 60 + 59, CampaignPlanner.minute(" 23:59 "));
        assertEquals(-1, CampaignPlanner.minute("24:00"));
        assertEquals(-1, CampaignPlanner.minute("9.30"));
        assertEquals(-1, CampaignPlanner.minute(null));
        TimeZone utc = TimeZone.getTimeZone("UTC");
        long start = 1_765_000_000_000L - 1_765_000_000_000L % 86_400_000L + 10 * 3_600_000L; // day 1, 10:00 UTC
        assertEquals(start + 86_400_000L + 2 * 3_600_000L, CampaignPlanner.at(start, 2, 12 * 60, utc));
        assertEquals("a day-1 time already past goes soon", start + 15 * 60_000L, CampaignPlanner.at(start, 1, 9 * 60, utc));
        // a posting window must not turn that "soon" into a time outside the window
        long evening = CampaignPlanner.fit(start, 1, 9 * 60, utc, 17 * 60, 21 * 60);
        assertEquals(CampaignPlanner.nextOpen(start, utc, 17 * 60), evening);
        assertTrue(CampaignPlanner.inWindow(evening, utc, 17 * 60, 21 * 60));
        assertEquals(CampaignPlanner.at(start, 1, 18 * 60, utc), CampaignPlanner.fit(start, 1, 18 * 60, utc, 17 * 60, 21 * 60));
        assertEquals(CampaignPlanner.at(start, 1, 9 * 60, utc), CampaignPlanner.fit(start, 1, 9 * 60, utc, -1, -1));
    }

    @Test
    public void postsAreMatchedCutToFitAndKeptWhenTheReplyWasCutOff() {
        List<String[]> slots = Arrays.asList(new String[]{"x"}, new String[]{"facebook"}, new String[]{"facebook"});
        StringBuilder longX = new StringBuilder();
        for (int i = 0; i < 80; i++) {
            longX.append("word ");
        }
        String reply = "{\"posts\":[{\"n\":\"2\",\"text\":\"Second post\",\"headline\":\"Fresh today\",\"line\":\"Come early\"},"
                + "{\"n\":1,\"text\":\"" + longX + "\"},{\"n\":2,\"text\":\"a duplicate of 2\"},{\"n\":7,\"text\":\"no such slot\"},"
                + "{\"n\":3,\"caption\":\"Written as a caption\"}]}";
        Map<Integer, String[]> got = CampaignPlanner.posts(reply, slots);
        assertEquals(3, got.size());
        assertEquals("Second post", got.get(1)[0]);
        assertEquals("Fresh today", got.get(1)[1]);
        assertTrue(got.get(0)[0].length() <= CampaignPlanner.maxChars("x"));
        assertTrue("cut at a word, marked", got.get(0)[0].endsWith("word…"));
        assertEquals("Written as a caption", got.get(2)[0]);

        // the reply stopped mid-way: the posts that came back whole are kept
        String cut = "```json\n{\"posts\":[{\"n\":1,\"text\":\"First {braces} \\\"quoted\\\" ok\"},{\"n\":2,\"text\":\"Sec";
        Map<Integer, String[]> kept = CampaignPlanner.posts(cut, slots);
        assertEquals(1, kept.size());
        assertEquals("First {braces} \"quoted\" ok", kept.get(0)[0]);
        // a bare list, numbered by place
        assertEquals("B", CampaignPlanner.posts("[{\"text\":\"A\"},{\"text\":\"B\"}]", slots).get(1)[0]);
        assertTrue(CampaignPlanner.posts(null, slots).isEmpty());
    }

    @Test
    public void picturesAreMadeSafeAndFilledAsText() {
        String bad = "<html><body onload=\"steal()\"><script>alert(1)</script><iframe src=\"x\"></iframe>"
                + "<a href=\"javascript:go()\">x</a><h1>{{HEADLINE}}</h1></body></html>";
        String safe = CampaignPlanner.picture(bad);
        assertFalse(safe, safe.contains("<script") || safe.contains("onload") || safe.contains("<iframe") || safe.contains("javascript:"));
        assertTrue(safe.contains("{{HEADLINE}}"));
        assertEquals("not HTML", "", CampaignPlanner.picture("just words"));
        assertEquals("too big", "", CampaignPlanner.picture("<div>" + new String(new char[CampaignPlanner.MOST_HTML]) + "</div>"));
        assertEquals("a template with no headline place isn't used", "", CampaignPlanner.template("<html><body>hi</body></html>"));
        assertTrue(CampaignPlanner.template("Sure!\n<!doctype html><html><body>{{HEADLINE}}</body></html>\n```").startsWith("<!doctype"));

        String filled = CampaignPlanner.fill("", "<b>Hot</b> & fresh", "Line \"one\"", "Cakes Ltd");
        assertTrue(filled.contains("&lt;b&gt;Hot&lt;/b&gt; &amp; fresh") && filled.contains("Line &quot;one&quot;"));
        assertFalse("the business's name isn't written on the picture", filled.contains("Cakes Ltd"));
        String photo = CampaignPlanner.fill("<html><body><h1>{{HEADLINE}}</h1></body></html>", "H", "L", "", "p1");
        assertTrue("no photo place: the photo card", photo.contains("<img") && photo.contains(Catalog.PHOTO));
    }
}
