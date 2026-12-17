package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.widget.EditText;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/** Typing on Home happens in the ask box. A tap must not open a second page titled with the hint. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w320dp-h640dp-xhdpi")
public class EntryPageTest {
    @Test
    public void typingOnHomeStaysInTheBox() {
        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        EditText ask = a.getWindow().getDecorView().findViewWithTag("home_ask");
        assertNotNull(ask);
        assertTrue("the box takes the keyboard where it sits", ask.isFocusable());
        assertTrue(ask.isFocusableInTouchMode());
        ask.requestFocus();
        ask.setText("what should I post today?");
        assertEquals("what should I post today?", ask.getText().toString());
        assertNull("a tap does not open a typing page", entryPage(a));
    }

    @Test
    public void aTapDoesNotReplaceWhatWasTyped() {
        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        EditText ask = a.getWindow().getDecorView().findViewWithTag("home_ask");
        ask.setText("first");
        ask.performClick();
        assertNull(entryPage(a));
        assertEquals("first", ask.getText().toString());
    }

    /** An EntryActivity launch, if one was queued. Other screens Home may open are ignored. */
    private static Intent entryPage(HomeActivity a) {
        Intent open;
        while ((open = Shadows.shadowOf(a).getNextStartedActivity()) != null) {
            if (open.getComponent() != null && EntryActivity.class.getName().equals(open.getComponent().getClassName())) {
                return open;
            }
        }
        return null;
    }
}
