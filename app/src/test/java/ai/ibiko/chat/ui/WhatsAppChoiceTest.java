package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowAlertDialog;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.WhatsApp;

/** Sharing to WhatsApp with both WhatsApp and WhatsApp Business on the phone asks which; with one, it uses that one. */
@RunWith(RobolectricTestRunner.class)
public class WhatsAppChoiceTest {
    private static void install(Context c, String pkg) {
        PackageInfo p = new PackageInfo();
        p.packageName = pkg;
        Shadows.shadowOf(c.getPackageManager()).installPackage(p);
    }

    private static Campaign camp(Context c) throws Exception {
        Campaign camp = new Campaign();
        camp.id = "wa";
        camp.name = "Cakes";
        Campaign.Item it = new Campaign.Item();
        it.id = "wa-1";
        it.network = "facebook";
        it.text = "Fresh cakes today";
        camp.items.add(it);
        CampaignRunner.store(c).put(camp);
        return camp;
    }

    private static PostShareActivity open(Context c) {
        PostShareActivity a = Robolectric.buildActivity(PostShareActivity.class,
                PostShareActivity.intent(c, "wa", "wa-1", "whatsapp")).create().get();
        long until = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < until && ShadowAlertDialog.getLatestAlertDialog() == null
                && !a.isFinishing()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
        }
        return a;
    }

    @Test
    public void bothAppsMeansThePersonPicks() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        install(c, "com.whatsapp");
        install(c, "com.whatsapp.w4b");
        camp(c);
        try {
            assertEquals(2, WhatsApp.installed(c.getPackageManager()).size());
            PostShareActivity a = open(c);
            AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull("a choice is offered", d);
            ShadowAlertDialog sd = Shadows.shadowOf(d);
            assertEquals("WhatsApp Business", sd.getItems()[1].toString());
            sd.clickOnItem(1);
            Intent sent = Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals("com.whatsapp.w4b", sent.getPackage());
        } finally {
            CampaignRunner.store(c).remove("wa");
        }
    }

    @Test
    public void onlyBusinessGoesStraightToBusiness() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        install(c, "com.whatsapp.w4b");
        camp(c);
        try {
            PostShareActivity a = open(c);
            assertTrue(a.isFinishing());
            Intent sent = Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals("com.whatsapp.w4b", sent.getPackage());
        } finally {
            CampaignRunner.store(c).remove("wa");
        }
    }
}
