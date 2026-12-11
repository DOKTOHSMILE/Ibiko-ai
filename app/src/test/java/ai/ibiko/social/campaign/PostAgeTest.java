package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import org.junit.Test;

/** A post's date read from the words beside it, and leads kept to the campaign's range. */
public class PostAgeTest {
    private static final long NOW;

    static {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(2026, Calendar.DECEMBER, 11, 12, 0);
        NOW = c.getTimeInMillis();
    }

    private static long days(long posted) {
        return Math.round((NOW - posted) / (double) PostAge.DAY);
    }

    @Test
    public void readsTheWaysNetworksShowAge() {
        assertEquals(3 * 365, days(PostAge.posted("r/Flipping • 3 yr. ago", NOW)));
        assertEquals(3 * 365, days(PostAge.posted("3y", NOW)));
        assertEquals(2, days(PostAge.posted("Ada Obi · 2d ·", NOW)));
        assertEquals(14, days(PostAge.posted("posted 2 weeks ago", NOW)));
        assertEquals(1, days(PostAge.posted("Yesterday at 9:15 PM", NOW)));
        assertEquals(1377, days(PostAge.posted("March 5, 2023 at 3:00 PM", NOW)));
        assertEquals(1377, days(PostAge.posted("2023-03-05", NOW)));
        assertEquals(6, days(PostAge.posted("5 December", NOW)));
        assertEquals(0, PostAge.posted("I need it in 2 days for my son's party", NOW));
        assertEquals("3 years ago", PostAge.shown(NOW - 3 * 365 * PostAge.DAY, NOW));
    }

    @Test
    public void leadsOlderThanTheRangeAreSkipped() throws Exception {
        LeadStore store = new LeadStore(java.nio.file.Files.createTempDirectory("leads").toFile());
        Campaign c = new Campaign();
        c.id = "c1";
        c.brief.business = "Ada's Bakery";
        c.brief.offer = "Custom cakes in Lagos";
        c.searches.add("birthday cake Lagos");
        final String[] asked = {""};
        CampaignPlanner.Brain brain = (system, prompt, tokens) -> {
            asked[0] = prompt;
            return "{\"leads\":[{\"n\":1,\"fit\":0.9,\"why\":\"needs it\",\"reply\":\"We can help!\"}]}";
        };
        Prospector.Reader reader = new Prospector.Reader() {
            @Override
            public String search(String account, String query) {
                return "Ada · 3y\nNeed a birthday cake in Lagos this weekend\nLINK https://x.com/a/status/1\n"
                        + "Bola · 2d\nWho bakes birthday cakes in Lekki?\nLINK https://x.com/b/status/2\n"
                        + "\nPublic pages for the same words:\nBirthday cake Lagos thread\nLINK https://x.com/c/status/3\n";
            }

            @Override
            public String notifications(String account) {
                return "";
            }
        };
        List<CampaignPlanner.Seat> seats = Arrays.asList(new CampaignPlanner.Seat("x1", "x", "Brand"));
        List<Lead> found = Prospector.find(c, seats, reader, brain, store, NOW, 10);
        assertEquals(1, found.size());
        assertEquals("https://x.com/b/status/2", found.get(0).url);
        assertEquals(2, days(found.get(0).posted));
        assertTrue(asked[0].contains("(posted 2 days ago)"));
        assertFalse("the 3-year-old post and the undated web result never reach the brain",
                asked[0].contains("this weekend") || asked[0].contains("thread"));
        c.leadDays = 0; // any age
        assertTrue(PostAge.inRange(NOW - 3 * 365 * PostAge.DAY, false, c.leadDays, NOW));
        assertTrue(Campaign.class.getField("leadDays") != null);
    }
}
