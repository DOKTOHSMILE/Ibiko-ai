package ai.ibiko.chat.ui;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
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

/** Product-to-Ad: a product's words for each network, previewed, with what to fix. */
@RunWith(RobolectricTestRunner.class)
public class ProductKitScreenTest {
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
    public void showsEveryNetworkWithItsPreviewAndProblems() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals";
        p.price = "15000";
        p.cost = "9000";
        CampaignRunner.catalog(c).put(p);

        ProductKitActivity a = Robolectric.buildActivity(ProductKitActivity.class,
                new Intent(c, ProductKitActivity.class).putExtra(ProductKitActivity.EXTRA_ID, "p1")).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        String all = texts(root);
        for (String tag : new String[] {"kit_facebook", "kit_instagram", "kit_whatsapp", "kit_x", "kit_ad"}) {
            assertNotNull(tag, root.findViewWithTag(tag));
        }
        assertTrue(all, all.contains("Leather sandals – ₦15,000"));
        assertTrue(all, all.contains("No WhatsApp link: add your number in Your business"));
        assertTrue("the cost is never shown", !all.contains("9,000") && !all.contains("9000"));
        assertNotNull(root.findViewWithTag("kit_video"));
        assertTrue(all, all.contains("Add the product's photo first"));

        ProductKitActivity none = Robolectric.buildActivity(ProductKitActivity.class).create().start().resume().visible().get();
        assertTrue(texts(none.getWindow().getDecorView()).contains("Pick a product in Products first."));
    }
}
