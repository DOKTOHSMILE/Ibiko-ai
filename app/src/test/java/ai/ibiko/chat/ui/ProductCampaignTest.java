package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.widget.EditText;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/** A product's "Plan a campaign for it" opens Create with the product chosen and its words in the offer. */
@RunWith(RobolectricTestRunner.class)
public class ProductCampaignTest {
    @Test
    public void createOpensWithTheProductChosen() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Product p = new Product();
        p.id = "torch1";
        p.name = "Stun torch";
        p.about = "Rechargeable, bright";
        CampaignRunner.catalog(c).put(p);
        HomeActivity a = Robolectric.buildActivity(HomeActivity.class, CampaignWizardActivity.forProduct(c, "torch1"))
                .create().start().resume().visible().get();
        assertEquals(TabBar.CREATE, a.current());
        EditText offer = a.getWindow().getDecorView().findViewWithTag("offer");
        assertNotNull("it opens at what to promote", offer);
        assertTrue(offer.getText().toString(), offer.getText().toString().startsWith("Stun torch: Rechargeable"));
    }
}
