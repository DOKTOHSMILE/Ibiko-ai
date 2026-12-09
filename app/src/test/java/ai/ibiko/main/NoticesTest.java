package ai.ibiko.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Notifications are kept for the Notifications page: the same id replaces, ongoing ones aren't kept, read is remembered. */
@RunWith(RobolectricTestRunner.class)
public class NoticesTest {
    private static Notification note(Context c, String title, String text, boolean ongoing) {
        return new Notification.Builder(c, "x").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title)
                .setContentText(text).setOngoing(ongoing).build();
    }

    @Test
    public void keptNewestFirstReplacedByIdAndReadIsRemembered() {
        Context c = RuntimeEnvironment.getApplication();
        Notices.clear(c);
        Notices.log(c, 1, note(c, "Cakes: posted", "Post 1 of 7 is out", false));
        Notices.log(c, 2, note(c, "Reply waiting", "Ada asked about delivery", false));
        Notices.log(c, 3, note(c, "Downloading", "40%", true)); // work in hand: not kept
        Notices.log(c, 1, note(c, "Cakes: posted", "Post 2 of 7 is out", false));
        assertEquals(2, Notices.all(c).size());
        assertEquals("Post 2 of 7 is out", Notices.all(c).get(0).text);
        assertEquals(2, Notices.unread(c));
        Notices.read(c, 2);
        assertEquals(1, Notices.unread(c));
        Notices.readAll(c);
        assertEquals(0, Notices.unread(c));
        Notices.clear(c);
        assertTrue(Notices.all(c).isEmpty());
    }

    @Test
    public void thePageListsThem() {
        Context c = RuntimeEnvironment.getApplication();
        Notices.clear(c);
        Notices.log(c, 9, note(c, "Campaign done", "All 7 posts went out", false));
        ai.ibiko.chat.ui.NotificationsActivity a = org.robolectric.Robolectric.buildActivity(
                ai.ibiko.chat.ui.NotificationsActivity.class).create().start().resume().visible().get();
        assertTrue(text(a.getWindow().getDecorView()).contains("All 7 posts went out"));
        Notices.clear(c);
    }

    private static String text(android.view.View v) {
        StringBuilder s = new StringBuilder();
        if (v instanceof android.widget.TextView) {
            s.append(((android.widget.TextView) v).getText()).append('\n');
        }
        if (v instanceof android.view.ViewGroup) {
            for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
                s.append(text(((android.view.ViewGroup) v).getChildAt(i)));
            }
        }
        return s.toString();
    }
}
