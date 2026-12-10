package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** A campaign can be deleted right from the Campaigns list: its ⋮, Delete, then confirm. */
@RunWith(RobolectricTestRunner.class)
public class DeleteFromListTest {
    @Test
    public void theMenuOnTheListDeletesAfterAsking() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Campaign camp = new Campaign();
        camp.id = "list-del";
        camp.name = "Cakes week";
        camp.status = Campaign.Status.ACTIVE;
        CampaignRunner.store(c).put(camp);
        assertEquals("Open its page, Pause, Make posts as, Comment replies, Late posts, Delete", "[Open its page, Pause, Make posts as\u2026, Comment replies\u2026, Late posts\u2026, Delete]", CampaignMenu.choices(camp).toString());

        CampaignsActivity a = Robolectric.buildActivity(CampaignsActivity.class).setup().get();
        View more = byDescription(a.getWindow().getDecorView(), "More for Cakes week");
        assertNotNull("each campaign has its ⋮", more);
        more.performClick();
        androidx.appcompat.app.AlertDialog menu = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
        menu.getListView().performItemClick(null, 5, 5); // Delete
        ShadowLooper.idleMainLooper();
        androidx.appcompat.app.AlertDialog sure = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue("asked first", sure != menu);
        sure.getButton(DialogInterface.BUTTON_NEGATIVE).performClick(); // Keep
        assertNotNull(CampaignRunner.store(c).get("list-del"));

        more = byDescription(a.getWindow().getDecorView(), "More for Cakes week");
        more.performClick();
        ((androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog()).getListView().performItemClick(null, 5, 5);
        ShadowLooper.idleMainLooper();
        ((androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog()).getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertNull("deleted", CampaignRunner.store(c).get("list-del"));
        assertTrue("listed with the deleted ones, history kept", text(a.getWindow().getDecorView()).contains("Deleted \u00B7 history kept"));
        assertNotNull("its history is kept", CampaignRunner.archive(c).get("list-del"));
        CampaignRunner.erase(c, camp);
    }

    private static View byDescription(View v, String d) {
        if (d.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) {
            return v;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = byDescription(((ViewGroup) v).getChildAt(i), d);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    private static String text(View v) {
        StringBuilder s = new StringBuilder();
        if (v instanceof android.widget.TextView) {
            s.append(((android.widget.TextView) v).getText()).append('\n');
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                s.append(text(((ViewGroup) v).getChildAt(i)));
            }
        }
        return s.toString();
    }
}
