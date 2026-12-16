package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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
import org.robolectric.Shadows;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;

/** The Inbox tab: customer cards by tab, follow-ups to approve that open WhatsApp, and Comments. */
@RunWith(RobolectricTestRunner.class)
public class InboxScreenTest {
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
    public void listsCustomersAndOpensAnApprovedFollowUpInWhatsApp() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        InboxActivity empty = Robolectric.buildActivity(InboxActivity.class).create().start().resume().visible().get();
        assertTrue(texts(empty.getWindow().getDecorView()).contains("No customers yet"));

        long now = System.currentTimeMillis();
        Customer quiet = new Customer();
        quiet.id = "q";
        quiet.name = "Ada";
        quiet.phone = "08031234567";
        quiet.product = "Leather sandals";
        quiet.heard("how much? it's too expensive", now - 3 * 86_400_000L);
        CustomerStore.of(c).put(quiet);
        Customer paid = new Customer();
        paid.id = "p";
        paid.name = "Bayo";
        paid.heard("i have paid", now);
        paid.bought(15000, now);
        paid.source = "ref P-4K2Z9A";
        CustomerStore.of(c).put(paid);

        InboxActivity a = Robolectric.buildActivity(InboxActivity.class).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        String all = texts(root);
        assertTrue(all, all.contains("FOLLOW UP") && all.contains("Likely reason: The price"));
        assertNotNull(root.findViewWithTag("customer_q"));
        assertNotNull(root.findViewWithTag("customer_p"));
        org.junit.Assert.assertNull("opened on its own: no bottom bar", root.findViewWithTag("tab_inbox"));
        assertNotNull("a question shows the Curious chip", root.findViewWithTag("mood_q"));

        root.findViewWithTag("from_posts").performClick();
        assertNull("filtered to Posts", root.findViewWithTag("customer_q"));
        assertNotNull(root.findViewWithTag("customer_p"));
        root.findViewWithTag("from_all").performClick();
        assertNotNull(root.findViewWithTag("customer_q"));

        root.findViewWithTag("inbox_leads").performClick();
        assertNotNull(root.findViewWithTag("customer_q"));
        assertNull("paid customers leave Leads", root.findViewWithTag("customer_p"));

        a.page(InboxActivity.Page.class).send(CustomerStore.of(c).get("q"), "Hello Ada");
        Intent open = Shadows.shadowOf(a).getNextStartedActivity();
        assertTrue(String.valueOf(open.getData()), String.valueOf(open.getData()).startsWith("https://wa.me/2348031234567"));
        assertEquals(Customer.Stage.ENGAGED, CustomerStore.of(c).get("q").stage);

        root.findViewWithTag("inbox_comments").performClick();
        assertTrue(texts(root).contains("Open comments"));
    }
}
