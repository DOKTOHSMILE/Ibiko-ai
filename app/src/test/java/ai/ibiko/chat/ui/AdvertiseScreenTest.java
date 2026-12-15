package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import java.util.List;

import ai.ibiko.marketing.PaidCampaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/** Advertise a product: prepare a campaign from a budget, open Ads Manager, then record the launch and spend. */
@RunWith(RobolectricTestRunner.class)
public class AdvertiseScreenTest {
    @Test
    public void preparesACampaignForApprovalAndTracksItAfterLaunch() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals";
        p.price = "15000";
        CampaignRunner.catalog(c).put(p);

        AdvertiseActivity a = Robolectric.buildActivity(AdvertiseActivity.class,
                new Intent(c, AdvertiseActivity.class).putExtra(AdvertiseActivity.EXTRA_PRODUCT, "p1")).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        assertNotNull(root.findViewWithTag("ads_product_p1"));
        ((EditText) root.findViewWithTag("ads_budget")).setText("50000");
        root.findViewWithTag("ads_goal_sales").performClick();
        root.findViewWithTag("ads_prepare").performClick();

        List<PaidCampaign> all = PaidCampaign.load(PaidCampaign.file(c));
        assertEquals(1, all.size());
        assertEquals(PaidCampaign.Goal.SALES, all.get(0).goal);
        assertEquals(50_000, all.get(0).budget);
        assertEquals(PaidCampaign.Status.READY, all.get(0).status);

        root.findViewWithTag("ad_open").performClick();
        Intent open = Shadows.shadowOf(a).getNextStartedActivity();
        assertTrue(String.valueOf(open.getData()), String.valueOf(open.getData()).startsWith("https://adsmanager.facebook.com"));

        root.findViewWithTag("ad_launched").performClick();
        assertEquals(PaidCampaign.Status.LAUNCHED, PaidCampaign.load(PaidCampaign.file(c)).get(0).status);
        assertNotNull(root.findViewWithTag("ad_results"));
        assertNotNull(root.findViewWithTag("ad_spent"));
    }
}
