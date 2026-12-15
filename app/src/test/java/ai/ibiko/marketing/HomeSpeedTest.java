package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.OnTime;
import ai.ibiko.social.campaign.Sales;
import ai.ibiko.social.campaign.TodayPlan;
import ai.ibiko.social.campaign.TodaySummary;

/**
 * The plan's speed check: Home opens in under 300 ms from what is saved. Home works out its cards on the main thread
 * from the stores, so this times that same work with the most the app keeps (2,000 customers, a busy month of posts
 * and sales). The best of a few runs is taken, so a slow moment on the test machine doesn't count.
 */
public class HomeSpeedTest {
    static final long BUDGET_MS = 300;

    @Test
    public void homesSummaryFitsInItsBudgetWithAFullStore() throws Exception {
        long now = 1_800_000_000_000L, day = 86_400_000L;
        TimeZone zone = TimeZone.getTimeZone("Africa/Lagos");

        List<Object> rows = new ArrayList<Object>();
        for (int i = 0; i < CustomerStore.MOST; i++) {
            Customer c = new Customer();
            c.id = "c" + i;
            c.name = "Customer " + i;
            c.phone = "23480" + (10_000_000 + i);
            c.source = i % 3 == 0 ? "ref A7K" + (i % 3) : "WhatsApp";
            c.at = now - (i % 60) * day;
            for (int k = 0; k < 20; k++) {
                c.heard("How much is the sandal? Do you deliver to Ikeja? " + k, c.at + k * 60_000L);
                c.said("It's ₦15,000, and yes, we deliver tomorrow. " + k, c.at + k * 60_000L + 1);
            }
            if (i % 5 == 0) {
                c.bought(15_000, c.at + day);
            }
            rows.add(c.json());
        }
        File file = new File(Files.createTempDirectory("agent").toFile(), "customers.json");
        Files.write(file.toPath(), ai.ibiko.brain.MiniJson.write(rows).getBytes(StandardCharsets.UTF_8));
        CustomerStore store = new CustomerStore(file);

        List<Campaign> campaigns = new ArrayList<Campaign>();
        for (int k = 0; k < 50; k++) {
            Campaign camp = new Campaign();
            camp.id = "k" + k;
            camp.name = "Campaign " + k;
            camp.status = k % 2 == 0 ? Campaign.Status.ACTIVE : Campaign.Status.DONE;
            for (int i = 0; i < 30; i++) {
                Campaign.Item it = new Campaign.Item();
                it.id = camp.id + "-" + i;
                it.network = i % 2 == 0 ? "facebook" : "x";
                it.at = now - 15 * day + i * day;
                it.text = "Leather sandals, handmade in Aba, ₦15,000. Order on WhatsApp.";
                it.state = it.at < now ? (i % 7 == 0 ? Campaign.State.FAILED : Campaign.State.POSTED) : Campaign.State.PLANNED;
                it.postedAt = it.state == Campaign.State.POSTED ? it.at + 120_000L : 0;
                it.result = it.state == Campaign.State.FAILED ? "Facebook couldn't be reached" : "";
                camp.items.add(it);
            }
            campaigns.add(camp);
        }
        List<Sales.Sale> sales = new ArrayList<Sales.Sale>();
        for (int i = 0; i < 1000; i++) {
            Sales.Sale s = new Sales.Sale();
            s.at = now - (i % 30) * day;
            s.amount = 15_000;
            sales.add(s);
        }
        StrategyPlanner.Goal goal = StrategyPlanner.goal("30 sales this month");

        long best = Long.MAX_VALUE;
        int customers = 0;
        for (int run = 0; run < 5; run++) {
            long t = System.nanoTime();
            List<Customer> all = store.all();
            customers = all.size();
            Sales.count(sales, now - 7 * day);
            Sales.total(sales, now - 7 * day);
            TodayPlan.of(campaigns, now, zone);
            TodaySummary.of(campaigns, now, zone);
            OnTime.of(campaigns, now - 30 * day, now);
            Prospector.funnel(all);
            Autopilot.review(goal, campaigns, sales, all, new ArrayList<Experiment>(), now);
            best = Math.min(best, (System.nanoTime() - t) / 1_000_000L);
        }
        System.out.println("Home summary with a full store: " + best + " ms (budget " + BUDGET_MS + " ms)");
        assertEquals(CustomerStore.MOST, customers);
        assertTrue("Home's summary took " + best + " ms (budget " + BUDGET_MS + " ms)", best < BUDGET_MS);
    }
}
