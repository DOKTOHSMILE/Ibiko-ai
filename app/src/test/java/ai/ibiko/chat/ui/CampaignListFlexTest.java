package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.List;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** Every campaign in one list (All), searchable and sortable, and each one's posts remade as pictures, videos or text. */
@RunWith(RobolectricTestRunner.class)
public class CampaignListFlexTest {
    private static Campaign camp(String id, String name, Campaign.Status s, long created) {
        Campaign c = new Campaign();
        c.id = id;
        c.name = name;
        c.status = s;
        c.createdAt = created;
        return c;
    }

    @Test
    public void allShowsEveryCampaignAndSearchNarrowsIt() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        CampaignRunner.store(c).put(camp("f1", "Bakery launch", Campaign.Status.ACTIVE, 1));
        CampaignRunner.store(c).put(camp("f2", "Shoe sale", Campaign.Status.DONE, 2));
        CampaignsActivity a = Robolectric.buildActivity(CampaignsActivity.class).setup().get();
        String all = text(a.getWindow().getDecorView());
        assertTrue("running and finished together", all.contains("Bakery launch") && all.contains("Shoe sale"));
        android.widget.EditText search = a.getWindow().getDecorView().findViewWithTag("campaign_search");
        search.setText("shoe");
        ShadowLooper.idleMainLooper();
        String found = text(a.getWindow().getDecorView());
        assertTrue(found.contains("Shoe sale"));
        assertFalse(found.contains("Bakery launch"));
    }

    @Test
    public void sortsByNameAndNewest() {
        List<Campaign> in = Arrays.asList(camp("a", "Zebra", Campaign.Status.ACTIVE, 5), camp("b", "apple", Campaign.Status.ACTIVE, 9));
        assertEquals("apple", CampaignsActivity.arranged(in, 1).get(0).name);
        assertEquals("apple", CampaignsActivity.arranged(in, 0).get(0).name); // newest first
        assertEquals("Zebra", CampaignsActivity.arranged(in, 1).get(1).name);
        assertEquals(1, CampaignsActivity.matching(in, "zeb").size());
    }

    @Test
    public void postsCanBeRemadeAsVideosOrTextAndItIsKept() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Campaign x = camp("f3", "Gym promo", Campaign.Status.ACTIVE, 3);
        Campaign.Item fb = new Campaign.Item();
        fb.id = "p1";
        fb.network = "facebook";
        fb.imageHtml = "<div>Hi</div>";
        x.items.add(fb);
        CampaignRunner.store(c).put(x);
        assertEquals(Campaign.FORMAT_PICTURE, x.format());

        assertTrue(CampaignRunner.setFormat(c, "f3", Campaign.FORMAT_VIDEO));
        assertEquals(Campaign.FORMAT_VIDEO, CampaignRunner.store(c).get("f3").format());
        assertTrue(CampaignRunner.setFormat(c, "f3", Campaign.FORMAT_TEXT));
        Campaign back = CampaignRunner.store(c).get("f3");
        assertEquals("kept across a reload", Campaign.FORMAT_TEXT, back.format());
        assertNull("a text-only Facebook post has no picture", CampaignRunner.pictureOf(c, back, back.items.get(0)));

        // from the list: its format pill opens the choice, the one picked is kept
        CampaignsActivity a = Robolectric.buildActivity(CampaignsActivity.class).setup().get();
        View pill = a.getWindow().getDecorView().findViewWithTag("format_f3");
        assertNotNull(pill);
        assertEquals("Text only", ((android.widget.TextView) pill).getText().toString());
        pill.performClick();
        androidx.appcompat.app.AlertDialog pick = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
        pick.getListView().performItemClick(pick.getListView().getChildAt(0), 0, 0); // Pictures
        ShadowLooper.idleMainLooper();
        assertEquals(Campaign.FORMAT_PICTURE, CampaignRunner.store(c).get("f3").format());
    }

    @Test
    public void onePostCanBeMadeItsOwnWay() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Campaign x = camp("f4", "Shop", Campaign.Status.ACTIVE, 4);
        x.textOnly = true;
        Campaign.Item one = new Campaign.Item();
        one.id = "q1";
        one.network = "facebook";
        one.imageHtml = "<div>Hi</div>";
        x.items.add(one);
        assertEquals("follows the campaign", Campaign.FORMAT_TEXT, x.formatOf(one));
        one.format = Campaign.FORMAT_VIDEO;
        CampaignRunner.store(c).put(x);
        Campaign back = CampaignRunner.store(c).get("f4");
        assertEquals("kept", Campaign.FORMAT_VIDEO, back.formatOf(back.items.get(0)));
        assertEquals("the others still follow the campaign", Campaign.FORMAT_TEXT, back.formatOf(new Campaign.Item()));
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
