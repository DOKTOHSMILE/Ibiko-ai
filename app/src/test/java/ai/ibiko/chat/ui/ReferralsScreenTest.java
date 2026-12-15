package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;

/** Referrals and news: the invite for a paying customer, and the newsletter only to those who agreed. */
@RunWith(RobolectricTestRunner.class)
public class ReferralsScreenTest {
    @Test
    public void invitesBuyersAndSendsNewsOnlyToThoseWhoAgreed() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        Customer paid = new Customer();
        paid.id = "p";
        paid.name = "Bayo";
        paid.phone = "08031234567";
        paid.email = "bayo@example.com";
        paid.optIn = true;
        paid.bought(15000, now);
        CustomerStore.of(c).put(paid);
        Customer other = new Customer();
        other.id = "o";
        other.name = "Ada";
        other.phone = "08039999999";
        other.email = "ada@example.com";
        other.heard("how much?", now);
        CustomerStore.of(c).put(other);

        InboxActivity inbox = Robolectric.buildActivity(InboxActivity.class).create().start().resume().visible().get();
        inbox.getWindow().getDecorView().findViewWithTag("inbox_referrals").performClick();
        assertEquals(ReferralsActivity.class.getName(),
                Shadows.shadowOf(inbox).getNextStartedActivity().getComponent().getClassName());

        ReferralsActivity a = Robolectric.buildActivity(ReferralsActivity.class).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        assertNotNull(root.findViewWithTag("referral_invite_p"));
        assertEquals(null, root.findViewWithTag("referral_invite_o"));
        assertNotNull(root.findViewWithTag("news_wa_p"));
        assertEquals("only those who agreed", null, root.findViewWithTag("news_wa_o"));

        root.findViewWithTag("news_email").performClick();
        Intent mail = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(Intent.ACTION_SENDTO, mail.getAction());
        String[] bcc = mail.getStringArrayExtra(Intent.EXTRA_BCC);
        assertEquals(1, bcc.length);
        assertEquals("bayo@example.com", bcc[0]);
        assertTrue(mail.getStringExtra(Intent.EXTRA_TEXT).contains("STOP"));

        root.findViewWithTag("news_wa_p").performClick();
        Intent wa = Shadows.shadowOf(a).getNextStartedActivity();
        assertTrue(String.valueOf(wa.getData()), String.valueOf(wa.getData()).contains("wa.me"));
    }
}
