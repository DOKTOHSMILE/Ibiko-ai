package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** A gallery item opens with its details and its actions; Delete warns first; the gallery groups files by day. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
public class MediaViewScreenTest {
    private static File picture(Context c) throws Exception {
        File img = new File(c.getFilesDir(), "campaigns/shop/own.jpg");
        img.getParentFile().mkdirs();
        android.graphics.Bitmap pic = android.graphics.Bitmap.createBitmap(1080, 1350, android.graphics.Bitmap.Config.ARGB_8888);
        pic.eraseColor(0xFF6A8CAF);
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(img)) {
            pic.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, o);
        }
        return img;
    }

    private static Campaign shop(File img) {
        Campaign c = new Campaign();
        c.id = "shop";
        c.name = "Shoe sale";
        c.status = Campaign.Status.ACTIVE;
        Campaign.Item it = new Campaign.Item();
        it.id = "p1";
        it.network = "facebook";
        it.text = "New shoes in";
        it.headline = "New shoes in";
        it.at = System.currentTimeMillis() + 3_600_000L;
        it.state = Campaign.State.PLANNED;
        it.own = true;
        it.imagePath = img.getPath();
        c.items.add(it);
        return c;
    }

    private static boolean shows(View v, String words) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(words)) {
            return true;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                if (shows(((ViewGroup) v).getChildAt(i), words)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    public void anItemOpensWithItsDetailsAndActions() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File img = picture(app);
        CampaignRunner.store(app).put(shop(img));
        Intent open = new Intent(app, MediaViewActivity.class).putExtra(MediaViewActivity.EXTRA_PATH, img.getPath());
        MediaViewActivity a = Robolectric.buildActivity(MediaViewActivity.class, open).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        for (String tag : new String[] {"media_share", "media_use", "media_edit", "media_delete"}) {
            assertNotNull(tag, root.findViewWithTag(tag));
        }
        assertTrue("its size", shows(root, "Size on the phone"));
        assertTrue("its shape", shows(root, "1080 × 1350 pixels · feed 4:5"));
        assertTrue("who made it", shows(root, "You (added to a campaign)"));
        assertTrue("where it's used", shows(root, "Shoe sale: "));
        assertNotNull(root.findViewWithTag("media_open_campaign"));
    }

    @Test
    public void deleteWarnsThenTakesItOffThePost() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File img = picture(app);
        CampaignRunner.store(app).put(shop(img));
        Intent open = new Intent(app, MediaViewActivity.class).putExtra(MediaViewActivity.EXTRA_PATH, img.getPath());
        MediaViewActivity a = Robolectric.buildActivity(MediaViewActivity.class, open).create().start().resume().visible().get();
        a.getWindow().getDecorView().findViewWithTag("media_delete").performClick();
        ShadowLooper.idleMainLooper();
        android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue("it asks first", d.isShowing());
        assertTrue("it says what happens", shows(d.getWindow().getDecorView(), "1 post still to go out uses it"));
        assertTrue("the file is still there while it asks", img.isFile());
        ((androidx.appcompat.app.AlertDialog) d).getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(img.isFile());
        Campaign kept = CampaignRunner.store(app).get("shop");
        assertEquals("", kept.items.get(0).imagePath);
        assertFalse("Ibiko draws its picture now", kept.items.get(0).own);
        assertTrue(a.isFinishing());
    }

    @Test
    public void theGalleryGroupsByDayAndOpensTheViewer() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File img = picture(app);
        CampaignRunner.store(app).put(shop(img));
        LibraryActivity a = Robolectric.buildActivity(LibraryActivity.class, LibraryActivity.intent(app, LibraryActivity.MEDIA))
                .create().start().resume().visible().get();
        ShadowLooper.idleMainLooper();
        View root = a.getWindow().getDecorView();
        TextView day = root.findViewWithTag("media_day");
        assertNotNull(day);
        assertEquals("Today", day.getText().toString());
        assertNotNull("each tile has its size", root.findViewWithTag("media_size"));
        root.findViewWithTag("media_cell").performClick();
        Intent next = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(MediaViewActivity.class.getName(), next.getComponent().getClassName());
        assertEquals(img.getPath(), next.getStringExtra(MediaViewActivity.EXTRA_PATH));
    }

    @Test
    public void theTopBarHasTheBellWithTheUnreadCount() {
        Context app = RuntimeEnvironment.getApplication();
        android.app.Notification n = new android.app.Notification.Builder(app, "posts")
                .setContentTitle("Posted").setContentText("Your post went out").build();
        ai.ibiko.main.Notices.log(app, 7, n);
        LibraryActivity a = Robolectric.buildActivity(LibraryActivity.class).create().start().resume().visible().get();
        ShadowLooper.idleMainLooper();
        View root = a.getWindow().getDecorView();
        TextView count = root.findViewWithTag("home_notices_count");
        assertEquals(View.VISIBLE, count.getVisibility());
        assertEquals("1", count.getText().toString());
        root.findViewWithTag("home_notices").performClick();
        Intent next = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(NotificationsActivity.class.getName(), next.getComponent().getClassName());
        assertEquals("9+", TopBar.badge(12));
    }
}
