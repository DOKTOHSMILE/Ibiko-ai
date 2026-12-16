package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.Sales;

/** The marketing Home: its three lines, a sale recorded, and the emergency stop pausing and resuming campaigns. */
@RunWith(RobolectricTestRunner.class)
public class HomeScreenTest {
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
    public void thePlanCardWaitsForTheOwnersYesThenRemembersIt() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences(BusinessSetupActivity.PREFS, Context.MODE_PRIVATE).edit()
                .putString(BusinessSetupActivity.GOAL, "30 new customers").putString(BusinessSetupActivity.BUDGET, "\u20a650,000")
                .putString(BusinessSetupActivity.CITY, "Lekki, Lagos").apply();
        Product p = new Product();
        p.id = "p1";
        p.name = "Ankara gown";
        p.price = "18000";
        CampaignRunner.catalog(c).put(p);

        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        String all = texts(a.getWindow().getDecorView());
        assertTrue(all, all.contains("YOUR PLAN") && all.contains("Goal: 30 customers"));
        assertTrue(all, all.contains("Boost Ankara gown: \u20a630,000"));
        assertTrue(all, all.contains("Assumed, please check:"));
        a.getWindow().getDecorView().findViewWithTag("plan_approve").performClick();
        assertNull("the plan's yes doesn't open a new campaign", org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
        assertFalse("approved: the card goes", texts(a.getWindow().getDecorView()).contains("YOUR PLAN"));
        assertEquals(TabBar.HOME, a.current());
        boolean remembered = false;
        for (ai.ibiko.marketing.MarketingMemory.Fact f : ai.ibiko.marketing.MarketingMemory.of(c).all()) {
            remembered |= "strategy".equals(f.topic) && f.verified && f.text.contains("Ankara gown");
        }
        assertTrue("the owner's yes is kept in the business memory", remembered);

        HomeActivity again = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        assertFalse("the same plan is not asked about again", texts(again.getWindow().getDecorView()).contains("YOUR PLAN"));
        String after = texts(again.getWindow().getDecorView());
        assertTrue(after, after.contains("AUTOPILOT") && after.contains("No target set") == false && after.contains("30 customers this month"));
    }

    @Test
    public void showsGoalNeedsAndTodayAndCountsSales() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Campaign camp = new Campaign();
        camp.id = "c1";
        camp.name = "Shoes week";
        camp.status = Campaign.Status.ACTIVE;
        camp.goalTarget = 30;
        camp.goalKind = "customers";
        CampaignRunner.store(c).put(camp);
        Sales.Sale s = new Sales.Sale();
        s.at = System.currentTimeMillis();
        s.amount = 18000;
        CampaignRunner.sales(c).add(s);

        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        String all = texts(a.getWindow().getDecorView());
        assertTrue(all, all.contains("GOAL"));
        assertTrue(all, all.contains("SET UP (") && all.contains("Tell Ibiko about your business"));
        org.junit.Assert.assertNotNull(a.getWindow().getDecorView().findViewWithTag("home_ask"));
        org.junit.Assert.assertNotNull("Home has a menu", a.getWindow().getDecorView().findViewWithTag("home_menu"));
        a.getWindow().getDecorView().findViewWithTag("home_chat").performClick();
        org.junit.Assert.assertEquals("the chat icon opens Ibiko's chat", ai.ibiko.MainActivity.class.getName(),
                org.robolectric.Shadows.shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        org.junit.Assert.assertEquals(5, HomeActivity.Page.MENU.length);
        android.widget.TextView model = (android.widget.TextView) a.getWindow().getDecorView().findViewWithTag("model_pick");
        org.junit.Assert.assertNotNull("Home's top bar shows the AI model", model);
        org.junit.Assert.assertTrue(model.getText().toString(), model.getText().length() > 0);
        org.junit.Assert.assertTrue("the model pill has padding inside its outline",
                model.getPaddingLeft() >= Ui.dp(a, 12) && model.getPaddingRight() >= Ui.dp(a, 12));
        android.widget.TextView business = (android.widget.TextView) a.getWindow().getDecorView().findViewWithTag("home_business");
        org.junit.Assert.assertTrue("the business pill has padding inside its outline",
                business.getPaddingLeft() >= Ui.dp(a, 12) && business.getPaddingRight() >= Ui.dp(a, 12));
        org.junit.Assert.assertEquals("the business pill is 48dp to tap", Ui.dp(a, 48), business.getLayoutParams().height);
        org.junit.Assert.assertTrue("drawn as a 35dp pill inside", ((android.graphics.drawable.RippleDrawable) business.getBackground()).getDrawable(0) instanceof android.graphics.drawable.InsetDrawable);
        a.page(HomeActivity.Page.class).open("Settings");
        android.content.Intent settings = org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
        org.junit.Assert.assertEquals(SettingsActivity.class.getName(), settings.getComponent().getClassName());
        a.page(HomeActivity.Page.class).open("Library");
        android.content.Intent library = org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
        org.junit.Assert.assertEquals(LibraryActivity.class.getName(), library.getComponent().getClassName());
        a.page(HomeActivity.Page.class).open("Autopilot and limits");
        org.junit.Assert.assertEquals(SettingsAutonomyActivity.class.getName(),
                org.robolectric.Shadows.shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        for (String tab : new String[] {"tab_home", "tab_calendar", "tab_create", "tab_inbox", "tab_results"}) {
            org.junit.Assert.assertNotNull(tab, a.getWindow().getDecorView().findViewWithTag(tab));
        }
        assertTrue(all, all.contains("WHAT'S NEW") && all.contains("Settings \u203a Advanced"));
        a.getWindow().getDecorView().findViewWithTag("whats_new_ok").performClick();
        assertTrue("closed for good", !Advanced.whatsNew(a));
        org.junit.Assert.assertNull(a.getWindow().getDecorView().findViewWithTag("whats_new_ok"));
        assertTrue(all, all.contains("30 customers"));
        assertTrue(all, all.contains("Sold this week: 1 (₦18,000)"));
        assertTrue(all, all.contains("NEEDS YOU"));
        assertTrue(all, all.contains("TODAY"));
        assertTrue(all, all.contains("Stop everything"));
        assertTrue(all, all.contains("Your campaigns") && all.contains("Products") && all.contains("Results"));
        a.getWindow().getDecorView().findViewWithTag("home_plan").performClick();
        assertEquals("planning a week opens Create, not the old campaign list", CampaignWizardActivity.class.getName(),
                org.robolectric.Shadows.shadowOf(a).getNextStartedActivity().getComponent().getClassName());
    }

    @Test
    public void theGoalBarCountsTheGoalsOwnSales() {
        Campaign goal = new Campaign();
        goal.id = "g";
        goal.goalTarget = 10;
        goal.goalKind = "customers";
        List<Sales.Sale> sales = new ArrayList<Sales.Sale>();
        long now = System.currentTimeMillis();
        for (int i = 0; i < 4; i++) {
            Sales.Sale s = new Sales.Sale();
            s.at = now;
            s.amount = 5000;
            s.campaign = i < 3 ? "g" : "other";
            sales.add(s);
        }
        org.junit.Assert.assertEquals(3, HomeActivity.goalDone(goal, sales, now), 0.001);
        goal.goalKind = "naira";
        org.junit.Assert.assertEquals(15000, HomeActivity.goalDone(goal, sales, now), 0.001);
        org.junit.Assert.assertEquals(30, Cards.percent(3, 10));
        org.junit.Assert.assertEquals(100, Cards.percent(12, 10));
        org.junit.Assert.assertEquals(0, Cards.percent(3, 0));
    }

    @Test
    public void ibikoOpensOnHomeOnceABusinessIsSetUp() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        org.junit.Assert.assertFalse("no business yet: the chat opens", HomeActivity.opensFirst(c));
        Campaign camp = new Campaign();
        camp.id = "c2";
        camp.name = "Bags week";
        CampaignRunner.store(c).put(camp);
        assertTrue(HomeActivity.opensFirst(c));
        c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).edit().putBoolean(HomeActivity.FIRST, false).commit();
        org.junit.Assert.assertFalse("turned off in Settings", HomeActivity.opensFirst(c));
    }

    @Test
    public void whatToRepeatNeedsTenSales() {
        List<Sales.Sale> sales = new ArrayList<Sales.Sale>();
        List<Product> products = new ArrayList<Product>();
        Product p = new Product();
        p.id = "p1";
        p.name = "Loafers";
        products.add(p);
        Campaign camp = new Campaign();
        camp.id = "c1";
        Campaign.Item it = new Campaign.Item();
        it.id = "i1";
        it.theme = "Friday deals";
        it.network = "facebook";
        camp.items.add(it);
        List<Campaign> camps = new ArrayList<Campaign>();
        camps.add(camp);
        for (int i = 0; i < 9; i++) {
            Sales.Sale s = new Sales.Sale();
            s.amount = 1000;
            s.product = "p1";
            s.campaign = "c1";
            s.item = "i1";
            sales.add(s);
        }
        assertEquals("", Sales.repeat(sales, camps, products, TimeZone.getTimeZone("UTC")));
        sales.add(sales.get(0));
        String r = Sales.repeat(sales, camps, products, TimeZone.getTimeZone("UTC"));
        assertTrue(r, r.contains("Loafers (10)"));
        assertTrue(r, r.contains("Friday deals"));
        assertTrue(r, r.contains("₦10,000"));
        assertFalse(Sales.withLessons("", r).isEmpty());
    }
}
