package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.widget.EditText;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/** A text box on a tab never raises the keyboard there: tapping it opens a page to type on, and Done fills the box. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w320dp-h640dp-xhdpi")
public class EntryPageTest {
    @Test
    public void typingOnATabHappensOnItsOwnPage() {
        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        EditText ask = a.getWindow().getDecorView().findViewWithTag("home_ask");
        assertNotNull(ask);
        assertFalse("the box on the tab takes no keyboard", ask.isFocusable());
        assertFalse(ask.getShowSoftInputOnFocus());

        ask.performClick();
        Intent open = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull("tapping the box opens a page", open);
        assertEquals(EntryActivity.class.getName(), open.getComponent().getClassName());

        EntryActivity e = Robolectric.buildActivity(EntryActivity.class, open).create().start().resume().visible().get();
        EditText box = e.getWindow().getDecorView().findViewWithTag("entry_box");
        assertTrue("the page's box takes the keyboard", box.isFocusable());
        box.setText("what should I post today?");
        e.getWindow().getDecorView().findViewWithTag("entry_done").performClick();
        assertTrue(e.isFinishing());
        assertEquals("what should I post today?", ask.getText().toString());
    }

    @Test
    public void backLeavesTheBoxAsItWas() {
        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        EditText ask = a.getWindow().getDecorView().findViewWithTag("home_ask");
        ask.setText("first");
        ask.performClick();
        Intent open = Shadows.shadowOf(a).getNextStartedActivity();
        EntryActivity e = Robolectric.buildActivity(EntryActivity.class, open).create().start().resume().visible().get();
        EditText box = e.getWindow().getDecorView().findViewWithTag("entry_box");
        assertEquals("the page starts with what the box held", "first", box.getText().toString());
        box.setText("changed");
        e.getOnBackPressedDispatcher().onBackPressed();
        assertEquals("first", ask.getText().toString());
    }
}
