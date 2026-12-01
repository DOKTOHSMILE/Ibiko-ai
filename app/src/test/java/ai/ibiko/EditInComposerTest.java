package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;

/** Edit on a message puts it in the message box (no dialog); Send replaces it, the banner's ✕ cancels. */
@RunWith(RobolectricTestRunner.class)
public class EditInComposerTest {
    @Test(timeout = 300000)
    public void editUsesTheMessageBoxAndSendReplacesTheMessage() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences("ibiko", 0).edit().putString("brain_pick", "ibiko").commit();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible();
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        java.lang.reflect.Field cf = MainActivity.class.getDeclaredField("chats");
        cf.setAccessible(true);
        ai.ibiko.chat.ChatBook chats = (ai.ibiko.chat.ChatBook) cf.get(c.get());
        java.lang.reflect.Field pf = MainActivity.class.getDeclaredField("chatPane");
        pf.setAccessible(true);
        ai.ibiko.stage.ChatPane pane = (ai.ibiko.stage.ChatPane) pf.get(c.get());
        android.widget.EditText field = c.get().findViewById(R.id.et_message);
        android.view.View send = c.get().findViewById(R.id.btn_send);
        android.view.View banner = c.get().findViewById(R.id.edit_banner);

        field.setText("Hi");
        send.performClick();
        settle();
        int index = indexOf(chats, "Hi");
        assertTrue(index >= 0);

        // Edit, then cancel: the box gets back what it held, the message stays
        field.setText("half typed");
        pane.edit("Hi", index);
        ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertNull("no dialog", org.robolectric.shadows.ShadowDialog.getLatestDialog());
        assertEquals("Hi", field.getText().toString());
        assertEquals(android.view.View.VISIBLE, banner.getVisibility());
        banner.performClick();
        assertEquals("half typed", field.getText().toString());
        assertEquals(android.view.View.GONE, banner.getVisibility());

        // Edit, change, Send: the old message is replaced by the new one
        pane.edit("Hi", index);
        field.setText("Hello there");
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS); // past the double-tap guard
        send.performClick();
        settle();
        assertEquals(android.view.View.GONE, banner.getVisibility());
        assertEquals(-1, indexOf(chats, "Hi"));
        assertTrue(indexOf(chats, "Hello there") >= 0);
        assertFalse(field.getText().toString().contains("Hello there"));
        c.pause().stop().destroy();
    }

    private static void settle() throws InterruptedException {
        for (int i = 0; i < 40; i++) {
            ShadowLooper.idleMainLooper(250, java.util.concurrent.TimeUnit.MILLISECONDS);
            Thread.sleep(25);
        }
    }

    private static int indexOf(ai.ibiko.chat.ChatBook chats, String said) {
        java.util.List<ai.ibiko.chat.ChatBook.Message> m = chats.current().messages;
        for (int i = 0; i < m.size(); i++) {
            if ("user".equals(m.get(i).role) && said.equals(m.get(i).body.trim())) {
                return i;
            }
        }
        return -1;
    }
}
