package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

/**
 * The plan's flow test "first run to first scheduled post", with a fake AI and no network: the setup's answers are
 * kept as the business and its first product, the wizard turns them into a draft, the planner writes the week, nothing
 * runs until the owner approves, and once approved the first post is scheduled and shows on Today.
 */
public class FirstWeekFlowTest {
    private static CampaignPlanner.Brain fakeAi(AtomicInteger calls) {
        AtomicInteger written = new AtomicInteger();
        return (system, prompt, tokens) -> {
            calls.incrementAndGet();
            if (prompt.contains("Plan its strategy as JSON")) {
                return "{\"name\":\"Ada's first week\",\"themes\":[{\"name\":\"New in\",\"angles\":[\"The block heels\"]},"
                        + "{\"name\":\"Happy customers\",\"angles\":[\"A wedding saved\"]}],\"searches\":[\"block heels Lagos\"],"
                        + "\"times\":{\"facebook\":[\"10:00\"]}}";
            }
            if (prompt.contains("Design the picture template")) {
                return "Sorry.";
            }
            StringBuilder posts = new StringBuilder("{\"posts\":[");
            int n = 0;
            for (String l : prompt.split("\n")) {
                if (l.matches("^\\d+\\. .*")) {
                    n++;
                    posts.append(n > 1 ? "," : "").append("{\"n\":").append(n).append(",\"text\":\"Leather block heels, ")
                            .append("made in Aba. Order on WhatsApp today. Post ").append(written.incrementAndGet())
                            .append("\",\"headline\":\"New in\",\"line\":\"Made in Aba\"}");
                }
            }
            return posts.append("]}").toString();
        };
    }

    @Test
    public void setupToAnApprovedWeekWithItsFirstPostScheduled() throws Exception {
        TimeZone lagos = TimeZone.getTimeZone("Africa/Lagos");
        long now = 1_800_000_000_000L;

        // 1. first-run setup: the business, its first product, and the voice
        Brand.Store brands = new Brand.Store(Files.createTempDirectory("brands").toFile());
        Brand b = new Brand();
        b.id = "b1";
        b.name = "Ada's Shoes";
        b.about = "Women's shoes and bags, made in Aba";
        b.audience = "Working women in Lagos, 25 to 40";
        b.whatsapp = "08031234567";
        b.voice = "Nigerian English"; // what the setup saves for the chosen language
        brands.put(b);
        brands.use(b.id);
        assertEquals("Ada's Shoes", brands.current().name);
        Product heels = new Product();
        heels.id = "p1";
        heels.name = "Leather block heels";
        heels.price = "18000";

        // 2. "Plan my first week": the wizard's draft from the saved business
        CampaignWizard.Draft d = new CampaignWizard.Draft();
        CampaignWizard.applyBrand(d, brands.current());
        d.offer = heels.name + " at ₦18,000";
        d.goal = "30 new customers this month";
        d.networks.add("facebook");
        d.accounts.add("fb1");
        d.productIds.add(heels.id);
        List<CampaignWizard.Seat> seats = Arrays.asList(new CampaignWizard.Seat("facebook", "fb1", true, "Shop page"));
        assertTrue("nothing blocks planning", CampaignWizard.problems(d, seats).isEmpty());
        Campaign c = CampaignWizard.build(d, brands.all(), Arrays.asList(heels), seats, now);
        assertEquals(Campaign.Status.DRAFT, c.status);
        assertEquals("the name and what it sells", "Ada's Shoes, Women's shoes and bags, made in Aba", c.brief.business);
        assertTrue(c.brief.tone, c.brief.tone.startsWith("Nigerian English"));
        assertEquals(1, c.brief.products.size());

        // 3. the planner writes the week with the (fake) AI
        AtomicInteger calls = new AtomicInteger();
        String why = CampaignPlanner.build(c, Arrays.asList(new CampaignPlanner.Seat("fb1", "facebook", "Shop page")),
                fakeAi(calls), null, null, lagos, 1);
        assertNull(why);
        assertEquals("a week, one post a day", 7, c.items.size());
        assertTrue(calls.get() >= 2);
        for (Campaign.Item it : c.items) {
            assertEquals("nothing goes out before the owner approves", Campaign.Stage.DRAFT, it.stage(c));
        }

        // 4. the owner approves: the first post is scheduled and Today shows it next
        File dir = Files.createTempDirectory("camp").toFile();
        CampaignStore store = new CampaignStore(dir);
        c.status = Campaign.Status.ACTIVE;
        store.put(c);
        Campaign kept = new CampaignStore(dir).get(c.id);
        Campaign.Item first = kept.items.get(0);
        assertEquals(Campaign.Stage.SCHEDULED, first.stage(kept));
        assertTrue("the first post is in the future", first.at > now);
        TodaySummary t = TodaySummary.of(Arrays.asList(kept), first.at - 60_000L, lagos);
        assertEquals(first.at, t.next);
        assertEquals("facebook", t.nextNetwork);
    }
}
