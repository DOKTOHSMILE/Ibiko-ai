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
        assertEquals(3, d.getListView().getAdapter().getCount());
        assertEquals("Ada Shoes", String.valueOf(d.getListView().getAdapter().getItem(0)));
        TextView first = (TextView) d.getListView().getAdapter().getView(0, null, d.getListView());
        org.junit.Assert.assertNotNull("the business in use has a check icon", first.getCompoundDrawablesRelative()[0]);
        TextView second = (TextView) d.getListView().getAdapter().getView(1, null, d.getListView());
        org.junit.Assert.assertNull(second.getCompoundDrawablesRelative()[0]);
        Shadows.shadowOf(d.getListView()).performItemClick(1);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("Bola Bakes", CampaignRunner.brands(c).current().name);
        assertEquals("Bola Bakes", chip.getText().toString());
    }
}
