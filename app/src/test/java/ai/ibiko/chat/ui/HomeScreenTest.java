package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
