package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ai.ibiko.social.campaign.Brand;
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
        android.content.Intent go = CampaignWizardActivity.forProduct(c, "torch1");
        assertEquals("Create is a screen of its own", CampaignWizardActivity.class.getName(), go.getComponent().getClassName());
        CampaignWizardActivity a = Robolectric.buildActivity(CampaignWizardActivity.class, go)
                .create().start().resume().visible().get();
        assertEquals(TabBar.CREATE, a.current());
        org.junit.Assert.assertNull("no bottom bar on Create", a.getWindow().getDecorView().findViewWithTag("tab_home"));
        assertNotNull("a back arrow", a.getWindow().getDecorView().findViewWithTag("back"));
        EditText offer = a.getWindow().getDecorView().findViewWithTag("offer");
        assertNotNull("it opens at what to promote", offer);
        assertTrue(offer.getText().toString(), offer.getText().toString().startsWith("Stun torch: Rechargeable"));
    }

    @Test
    public void aSavedBusinessStartsOnTheOffer() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Brand b = new Brand();
        b.name = "Ada's Shoes";
        b.about = "Women's shoes, made in Aba";
        b.audience = "Working women in Lagos";
        CampaignRunner.brands(c).put(b);
        CampaignRunner.brands(c).use(b.id);
        c.getSharedPreferences(BusinessSetupActivity.PREFS, Context.MODE_PRIVATE).edit()
                .putString(BusinessSetupActivity.GOAL, "30 new customers").apply();
        CampaignWizardActivity a = Robolectric.buildActivity(CampaignWizardActivity.class)
                .create().start().resume().visible().get();
        TextView step = a.findViewById(ai.ibiko.R.id.create_step);
        assertTrue(step.getText().toString(), step.getText().toString().contains("The offer"));
        assertNull("the business page is not shown again", a.getWindow().getDecorView().findViewWithTag("business"));
        assertEquals("Working women in Lagos",
                ((EditText) a.getWindow().getDecorView().findViewWithTag("audience")).getText().toString());
        assertEquals("30 new customers",
                ((EditText) a.getWindow().getDecorView().findViewWithTag("goal")).getText().toString());
        assertTrue(textOf(a.getWindow().getDecorView()).contains("For Ada's Shoes"));
        a.findViewById(ai.ibiko.R.id.create_back).performClick();
        EditText business = a.getWindow().getDecorView().findViewWithTag("business");
        assertNotNull("Back still reaches the business", business);
        assertTrue(business.getText().toString(), business.getText().toString().contains("Ada's Shoes"));
    }

    private static String textOf(android.view.View v) {
        StringBuilder out = new StringBuilder();
        if (v instanceof TextView) {
            out.append(((TextView) v).getText()).append('\n');
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                out.append(textOf(g.getChildAt(i)));
            }
        }
        return out.toString();
    }
}
