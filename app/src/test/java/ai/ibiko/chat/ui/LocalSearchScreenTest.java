package ai.ibiko.chat.ui;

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

import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/** Google: the listing's description and posts from the products, and a review reply that can be copied. */
@RunWith(RobolectricTestRunner.class)
public class LocalSearchScreenTest {
    @Test
    public void writesTheListingPostsAndAReviewReply() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals";
        p.price = "15000";
        CampaignRunner.catalog(c).put(p);

        LocalSearchActivity a = Robolectric.buildActivity(LocalSearchActivity.class).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        assertNotNull(root.findViewWithTag("local_description"));
        assertNotNull(root.findViewWithTag("local_copy_post_p1"));

        root.findViewWithTag("local_stars_2").performClick();
        ((EditText) root.findViewWithTag("local_reviewer")).setText("Bola");
        root.findViewWithTag("local_draft").performClick();
        String reply = ((EditText) root.findViewWithTag("local_reply")).getText().toString();
        assertTrue(reply, reply.contains("sorry") && reply.contains("Bola"));

        root.findViewWithTag("local_open").performClick();
        Intent open = Shadows.shadowOf(a).getNextStartedActivity();
        assertTrue(String.valueOf(open.getData()).startsWith("https://business.google.com"));
    }
}
