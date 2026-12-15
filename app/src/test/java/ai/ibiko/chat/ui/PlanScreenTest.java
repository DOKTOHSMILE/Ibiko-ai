package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/** The plan screen the chat opens: the plan with Approve and Change, the market brief, and the research button. */
@RunWith(RobolectricTestRunner.class)
public class PlanScreenTest {
    private static String texts(View v) {
        StringBuilder s = new StringBuilder();
        if (v instanceof TextView) {
            s.append(((TextView) v).getText()).append('\n');
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                s.append(texts(((ViewGroup) v).getChildAt(i)));
            }
        }
        return s.toString();
    }

    @Test
    public void theChatOpensThePlanOnlyWhenAskedForIt() {
        for (String yes : new String[] {"show my plan", "Make me a marketing plan.", "what's my strategy?",
                "please show me the business plan", "give me a plan for my business"}) {
            assertTrue(yes, PlanActivity.asked(yes));
        }
        for (String no : new String[] {"plan my week", "what is a plan", "post on facebook: my plan is ready", "", null}) {
            assertFalse(String.valueOf(no), PlanActivity.asked(no));
        }
    }

    @Test
    public void showsThePlanTheBriefAndResearchThenApproves() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        PlanActivity empty = Robolectric.buildActivity(PlanActivity.class).create().start().resume().visible().get();
        assertTrue(texts(empty.getWindow().getDecorView()).contains("No goal yet"));

        c.getSharedPreferences(BusinessSetupActivity.PREFS, Context.MODE_PRIVATE).edit()
                .putString(BusinessSetupActivity.GOAL, "sell 300k").putString(BusinessSetupActivity.CITY, "Ikeja").apply();
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals";
        p.price = "15000";
        CampaignRunner.catalog(c).put(p);

        PlanActivity a = Robolectric.buildActivity(PlanActivity.class).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        String all = texts(root);
        assertTrue(all, all.contains("PLAN TO APPROVE") && all.contains("Goal: Sell ₦300,000"));
        assertTrue(all, all.contains("WHAT WE KNOW ABOUT YOUR MARKET") && all.contains("In Ikeja"));
        assertNotNull(root.findViewWithTag("plan_research"));
        assertTrue(all, all.contains("Research Leather sandals online"));
        root.findViewWithTag("plan_approve").performClick();
        assertEquals("approving opens the Create tab of the one shell", HomeActivity.class.getName(),
                org.robolectric.Shadows.shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        assertEquals(TabBar.CREATE, org.robolectric.Shadows.shadowOf(a).getNextStartedActivity()
                .getStringExtra(TabsActivity.EXTRA_TAB));
        a.draw();
        all = texts(a.getWindow().getDecorView());
        assertTrue(all, all.contains("APPROVED PLAN"));
        assertNull("approved once, no second Approve", a.getWindow().getDecorView().findViewWithTag("plan_approve"));
        assertNotNull(a.getWindow().getDecorView().findViewWithTag("plan_change"));
    }
}
