package ai.ibiko.chat.ui;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/** The Prospector opens from the Inbox and shows alerts, insight and the web search; Results shows the funnel. */
@RunWith(RobolectricTestRunner.class)
public class ProspectorScreenTest {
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
    public void showsAlertsInsightAndTheSearch() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Customer ada = new Customer();
        ada.id = "a";
        ada.name = "Ada";
        ada.area = "Yaba";
        ada.heard("how much? i want it, send account number", System.currentTimeMillis());
        CustomerStore.of(c).put(ada);
        Product p = new Product();
        p.id = "p1";
        p.name = "Leather sandals";
        p.price = "15000";
        CampaignRunner.catalog(c).put(p);

        InboxActivity inbox = Robolectric.buildActivity(InboxActivity.class).create().start().resume().visible().get();
        inbox.getWindow().getDecorView().findViewWithTag("inbox_prospect").performClick();
        assertTrue(Shadows.shadowOf(inbox).getNextStartedActivity().getComponent().getClassName().endsWith("ProspectorActivity"));

        ProspectorActivity a = Robolectric.buildActivity(ProspectorActivity.class).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        String all = texts(root);
        assertTrue(all, all.contains("OPPORTUNITY ALERTS") && all.contains("Ready to buy: Ada"));
        assertTrue(all, all.contains("CUSTOMER INSIGHT") && all.contains("Yaba (1)"));
        assertTrue(all, all.contains("PEOPLE ASKING FOR LEATHER SANDALS") && all.contains("OTHER SELLERS"));
        assertNotNull(root.findViewWithTag("prospect_search"));
        assertNotNull("battery saving would freeze lead finding when minimised: the card says how to keep Ibiko online",
                root.findViewWithTag("keep_online"));

        LibraryActivity lib = Robolectric.buildActivity(LibraryActivity.class,
                LibraryActivity.intent(c, LibraryActivity.RESULTS)).create().start().resume().visible().get();
        String res = texts(lib.getWindow().getDecorView());
        assertTrue(res, res.contains("CUSTOMER FUNNEL") && res.contains("Ready to buy: 1"));
        android.view.View libRoot = lib.getWindow().getDecorView();
        assertTrue(res, res.contains("No post went out in the last 30 days"));
        libRoot.findViewWithTag("period_7").performClick();
        res = texts(libRoot);
        assertTrue(res, res.contains("No post went out in the last 7 days"));
    }
}
