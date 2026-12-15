package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

/** The tabs are the app's first screens: no close button on them, and Back on Home leaves Ibiko without showing the chat. */
@RunWith(RobolectricTestRunner.class)
public class TabNavigationTest {
    private static View withDescription(View v, String d) {
        if (d.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) {
            return v;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = withDescription(((ViewGroup) v).getChildAt(i), d);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    @Test
    public void homeHasNoCloseAndBackLeavesTheApp() {
        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        assertNull("Home has no close", withDescription(root, "Close"));
        root.findViewWithTag("tab_results").performClick();
        assertNull("the Results tab has no close", withDescription(root, "Close"));
        a.getOnBackPressedDispatcher().onBackPressed(); // Results -> Home
        assertFalse(a.isFinishing());
        a.getOnBackPressedDispatcher().onBackPressed(); // Home -> leaves the app, Home kept
        assertFalse("Home stays, so the chat isn't shown", a.isFinishing());
    }

    private static boolean hasPager(View v) {
        if (v instanceof androidx.viewpager2.widget.ViewPager2) {
            return true;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                if (hasPager(((ViewGroup) v).getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    public void aScreenOpenedFromAPageStandsAloneWithABackArrow() {
        LibraryActivity a = Robolectric.buildActivity(LibraryActivity.class,
                LibraryActivity.intent(org.robolectric.RuntimeEnvironment.getApplication(), LibraryActivity.MEDIA))
                .create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        assertFalse("no pager of tabs behind it", hasPager(root));
        assertNull("no close", withDescription(root, "Close"));
        View back = withDescription(root, "Back");
        assertNotNull(back);
        root.findViewWithTag("tab_calendar").performClick(); // another tab opens in Home's pager
        android.content.Intent go = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(HomeActivity.class.getName(), go.getComponent().getClassName());
        assertEquals(TabBar.CALENDAR, go.getStringExtra(TabsActivity.EXTRA_TAB));
        back.performClick();
        assertTrue(a.isFinishing());
    }

    @Test
    public void homeKeepsThePager() {
        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        assertTrue(hasPager(a.getWindow().getDecorView()));
        assertNull(withDescription(a.getWindow().getDecorView(), "Back"));
    }
}
