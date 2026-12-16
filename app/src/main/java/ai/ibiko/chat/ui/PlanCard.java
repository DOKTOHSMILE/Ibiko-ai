package ai.ibiko.chat.ui;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

import ai.ibiko.marketing.MarketingMemory;
import ai.ibiko.marketing.RegionBrief;
import ai.ibiko.marketing.StrategyPlanner;
import ai.ibiko.social.ApiPoster;
import ai.ibiko.social.Platform;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * The strategy as a card to approve or change: built from the business setup (goal, budget, city), the products,
 * the sales so far, the networks connected and the region brief. Approving keeps it in the business memory as the
 * owner's choice; nothing is posted or spent by approving.
 */
final class PlanCard {
    private PlanCard() {
    }

    /** The approved plan's text, kept so the same plan is not asked about again. */
    static final String APPROVED = "plan_approved";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(BusinessSetupActivity.PREFS, Context.MODE_PRIVATE);
    }

    /** The strategy for the saved goal, or null before a goal is set. */
    static StrategyPlanner.Strategy strategy(Context c) {
        SharedPreferences p = prefs(c);
        String goal = p.getString(BusinessSetupActivity.GOAL, "").trim();
        if (goal.isEmpty()) {
            return null;
        }
        long budget = 0;
        try {
            budget = Long.parseLong(p.getString(BusinessSetupActivity.BUDGET, "").replaceAll("[^0-9]", ""));
        } catch (NumberFormatException ignored) {
            // no budget given: posts and WhatsApp only
        }
        List<String> networks = new ArrayList<String>();
        if (ApiPoster.ready(c, Platform.FACEBOOK)) {
            networks.add("Facebook Page");
        }
        MarketingMemory memory = MarketingMemory.of(c);
        List<MarketingMemory.Fact> region = RegionBrief.of(p.getString(BusinessSetupActivity.CITY, ""),
                System.currentTimeMillis(), memory.all());
        return StrategyPlanner.plan(goal, budget, CampaignRunner.catalog(c).all(), CampaignRunner.sales(c).all(),
                networks, region);
    }

    /** Whether this plan still waits for the owner's yes. */
    static boolean waiting(Context c, StrategyPlanner.Strategy s) {
        String saved = prefs(c).getString(APPROVED, "");
        return s != null && !key(s).equals(saved) && !s.card().equals(saved); // the card: approvals saved before the key
    }

    /** What the owner said yes to: the goal and the products it pushes. Sales figures in the card change every day and
     * don't make it a new plan. */
    static String key(StrategyPlanner.Strategy s) {
        StringBuilder b = new StringBuilder("plan:").append(s.goal.line());
        for (StrategyPlanner.Pick p : s.push) {
            b.append('|').append(p.product.name);
        }
        return b.toString();
    }

    /** The owner said yes: remember the plan and that it was their choice. */
    static void approve(Context c, StrategyPlanner.Strategy s) {
        prefs(c).edit().putString(APPROVED, key(s)).apply();
        MarketingMemory.Fact f = new MarketingMemory.Fact();
        f.topic = "strategy";
        f.text = "Owner approved the plan: " + s.goal.line() + (s.push.isEmpty() ? "" : ", pushing " + s.push.get(0).product.name)
                + ", " + s.postsPerWeek + " posts a week.";
        f.source = "owner";
        f.verified = true;
        f.at = System.currentTimeMillis();
        try {
            MarketingMemory.of(c).learn(f);
        } catch (java.io.IOException ignored) {
            // the approval still stands; the memory catches up on the next one
        }
    }
}
