package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.Sales;

/** Objective-based Autopilot: progress against the goal's pace, and proposals the owner approves. */
public class AutopilotTest {
    private static final long DAY = 86_400_000L;

    private static Campaign campaign(String id, String name, int posts, long now) {
        Campaign c = new Campaign();
        c.id = id;
        c.name = name;
        c.status = Campaign.Status.ACTIVE;
        for (int i = 0; i < posts; i++) {
            Campaign.Item it = new Campaign.Item();
            it.state = Campaign.State.POSTED;
            it.postedAt = now - i * DAY;
            c.items.add(it);
        }
        return c;
    }

    @Test
    public void tracksThePaceAndProposesMovingEffortToWhatSells() {
        long now = Autopilot.monthStart(1_797_000_000_000L) + 15 * DAY + 3_600_000L; // the 16th
        StrategyPlanner.Goal goal = StrategyPlanner.goal("sell ₦300,000");
        List<Sales.Sale> sales = new ArrayList<Sales.Sale>();
        for (int i = 0; i < 4; i++) {
            Sales.Sale s = new Sales.Sale();
            s.at = now - DAY;
            s.amount = 15000;
            s.campaign = "good";
            sales.add(s);
        }
        List<Campaign> campaigns = new ArrayList<Campaign>();
        campaigns.add(campaign("good", "Ankara week", 4, now));
        campaigns.add(campaign("weak", "Shoes push", 6, now));

        Autopilot.Review r = Autopilot.review(goal, campaigns, sales, Collections.<Customer>emptyList(),
                Collections.<Experiment>emptyList(), now);
        assertEquals(60000, r.done);
        assertTrue(r.progress, r.progress.startsWith("₦60,000 of ₦300,000 this month, behind"));
        assertEquals(1, r.proposals.size());
        assertTrue(r.proposals.get(0).what, r.proposals.get(0).what.contains("Pause “Shoes push”"));
        assertEquals("pause:weak", r.proposals.get(0).action);
    }

    @Test
    public void withoutATargetItSaysSoAndStillProposesFollowUps() {
        long now = 1_797_000_000_000L;
        Customer quiet = new Customer();
        quiet.heard("how much?", now - 3 * DAY);
        List<Customer> customers = new ArrayList<Customer>();
        customers.add(quiet);
        Autopilot.Review r = Autopilot.review(null, Collections.<Campaign>emptyList(), Collections.<Sales.Sale>emptyList(),
                customers, Collections.<Experiment>emptyList(), now);
        assertTrue(r.progress.startsWith("No target set"));
        assertEquals("inbox", r.proposals.get(0).action);
    }
}
