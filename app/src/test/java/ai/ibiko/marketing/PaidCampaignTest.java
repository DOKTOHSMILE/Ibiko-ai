package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import ai.ibiko.social.campaign.Product;

public class PaidCampaignTest {
    private static Product sandals() {
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals";
        p.price = "15000";
        p.about = "Handmade leather sandals with soft soles. Made in Aba.";
        return p;
    }

    @Test
    public void splitsTheBudgetAndPutsTheExperimentWinnerFirst() {
        PaidCampaign a = PaidCampaign.of(sandals(), "08031234567", "Lagos: Yaba", "women 25-40 who work", 50_000, 7,
                PaidCampaign.Goal.MESSAGES, "Problem-led", 1000, 42);
        assertEquals(7, a.days);
        assertEquals(7142, a.daily);
        assertEquals("25-40", a.ages);
        assertEquals("Lagos: Yaba", a.area);
        assertTrue(a.interests, a.interests.startsWith("leather, sandals, handmade"));
        assertEquals("", a.warning);
        assertEquals(2, a.ads.size());
        assertEquals("Problem-led", a.ads.get(0).angle);
        assertEquals(70, a.ads.get(0).share);
        assertEquals("Price-led", a.ads.get(1).angle);
        assertNotEquals(a.ads.get(0).code, a.ads.get(1).code);
        assertTrue(a.ads.get(0).text, a.ads.get(0).text.contains("ref%20" + a.ads.get(0).code) || a.ads.get(0).text.contains("ref+" + a.ads.get(0).code));
        String s = a.summary();
        assertTrue(s, s.contains("₦50,000 over 7 days (₦7,142 a day)") && s.contains("Problem-led ad: 70% (₦35,000)"));
        assertTrue(s, s.contains("don't come with estimates"));
        assertEquals(5, a.steps().size());
    }

    @Test
    public void aSmallBudgetIsShortenedAndWarned() {
        PaidCampaign a = PaidCampaign.of(sandals(), "", "", "", 3_000, 7, PaidCampaign.Goal.SALES, "", 1000, 1);
        assertEquals(3, a.days);
        assertEquals(1000, a.daily);
        assertTrue(a.warning, a.warning.startsWith("Shortened to 3 days"));
        assertEquals("18-45", a.ages);
        assertEquals("Price-led", a.ads.get(0).angle);
        PaidCampaign tiny = PaidCampaign.of(sandals(), "", "", "", 500, 7, PaidCampaign.Goal.VISITS, "", 1000, 1);
        assertEquals(1, tiny.days);
        assertTrue(tiny.warning, tiny.warning.contains("may not accept"));
    }

    @Test
    public void countsResultsFromCodesAndKeepsThemSaved() throws Exception {
        PaidCampaign a = PaidCampaign.of(sandals(), "08031234567", "", "", 20_000, 5, PaidCampaign.Goal.MESSAGES, "", 1000, 7);
        Customer one = new Customer();
        one.heard("Hello, I'm interested (ref " + a.ads.get(0).code + ")", 1);
        one.bought(15_000, 2);
        Customer two = new Customer();
        two.heard("ref " + a.ads.get(1).code + " how much?", 3);
        a.count(Arrays.asList(one, two));
        assertEquals(1, a.ads.get(0).sales);
        assertEquals(1, a.ads.get(1).enquiries);
        a.spent = 12_000;
        assertEquals("2 enquiries, 1 sale (₦15,000) for ₦12,000 spent: ₦12,000 a customer.", a.results());

        File f = new File(Files.createTempDirectory("paid").toFile(), "agent/paid_campaigns.json");
        a.status = PaidCampaign.Status.LAUNCHED;
        List<PaidCampaign> all = new ArrayList<PaidCampaign>();
        all.add(a);
        PaidCampaign.save(f, all);
        PaidCampaign back = PaidCampaign.load(f).get(0);
        assertEquals(PaidCampaign.Status.LAUNCHED, back.status);
        assertEquals(12_000, back.spent);
        assertEquals(a.ads.get(1).code, back.ads.get(1).code);
        assertEquals(a.summary(), back.summary());
    }

    @Test
    public void bestIsTheLatestDecidedExperimentForTheProduct() {
        Experiment e = Experiment.of(sandals(), "", 1, 99);
        List<Customer> customers = new ArrayList<Customer>();
        int[] each = {6, 3, 3};
        for (int i = 0; i < 3; i++) {
            for (int k = 0; k < each[i]; k++) {
                Customer c = new Customer();
                c.heard("ref " + e.versions.get(i).code, k);
                if (i == 0 && k < 3) {
                    c.bought(1000, k);
                }
                customers.add(c);
            }
        }
        assertEquals("Price-led", PaidCampaign.best("leather sandals", Arrays.asList(e), customers));
        assertEquals("", PaidCampaign.best("Gele", Arrays.asList(e), customers));
    }
}
