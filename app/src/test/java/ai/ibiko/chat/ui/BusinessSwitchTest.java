package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;

/** Home's business switcher: the current business in the top bar, and switching to another. */
@RunWith(RobolectricTestRunner.class)
public class BusinessSwitchTest {
    @Test
    public void showsTheCurrentBusinessAndSwitches() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        HomeActivity empty = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        assertEquals(View.GONE, empty.getWindow().getDecorView().findViewWithTag("home_business").getVisibility());

        Brand a = new Brand();
        a.name = "Ada Shoes";
        CampaignRunner.brands(c).put(a);
        Brand b = new Brand();
        b.name = "Bola Bakes";
        CampaignRunner.brands(c).put(b);
        HomeActivity home = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        TextView chip = (TextView) home.getWindow().getDecorView().findViewWithTag("home_business");
        assertEquals("Ada Shoes", chip.getText().toString());

        chip.performClick();
        androidx.appcompat.app.AlertDialog d = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
        android.view.View rows = d.getWindow().getDecorView();
        android.view.View first = rows.findViewWithTag("choice_0"), second = rows.findViewWithTag("choice_1");
        org.junit.Assert.assertNotNull("three rows: two businesses and Add", rows.findViewWithTag("choice_2"));
        assertEquals("the business in use is marked selected", "Ada Shoes. Selected", first.getContentDescription().toString());
        assertEquals("Bola Bakes. Not selected", second.getContentDescription().toString());
        second.performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("Bola Bakes", CampaignRunner.brands(c).current().name);
        assertEquals("Bola Bakes", chip.getText().toString());
    }
}
