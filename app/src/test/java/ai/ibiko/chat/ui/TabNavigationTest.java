package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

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

    @Test
    public void aTabPageRefreshesWhenDraggedDown() {
        HomeActivity a = Robolectric.buildActivity(HomeActivity.class).create().start().resume().visible().get();
        View pull = a.getWindow().getDecorView().findViewWithTag("pull_refresh");
        assertNotNull("Home can be dragged down to refresh", pull);
        androidx.swiperefreshlayout.widget.SwipeRefreshLayout s = (androidx.swiperefreshlayout.widget.SwipeRefreshLayout) pull;
        assertFalse("at its top, a drag refreshes", TabsActivity.scrolledDown(s.getChildAt(0)));
        s.setRefreshing(true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertFalse(a.isFinishing());
    }

    @Test
    public void listScreensRefreshAndFormsDoNot() {
        DealsActivity deals = Robolectric.buildActivity(DealsActivity.class).create().start().resume().visible().get();
        View pull = deals.getWindow().getDecorView().findViewWithTag("pull_refresh");
        assertNotNull("a list screen can be dragged down to refresh", pull);
        deals.refresh(); // redraws without trouble
        assertFalse(deals.isFinishing());
        BusinessSetupActivity setup = Robolectric.buildActivity(BusinessSetupActivity.class).create().start().resume().visible().get();
        assertNull("a form is not refreshed: nothing typed is lost", setup.getWindow().getDecorView().findViewWithTag("pull_refresh"));
        assertNotNull("the form has a back arrow", setup.getWindow().getDecorView().findViewWithTag("back"));
    }

    @Test
    public void businessSetupNeedsOnlyAName() {
        BusinessSetupActivity setup = Robolectric.buildActivity(BusinessSetupActivity.class).create().start().resume().visible().get();
        View root = setup.getWindow().getDecorView();
        String all = words(root);
        assertTrue(all, all.contains("Only the name is required"));
        assertFalse(all, all.contains("Save and plan"));
        assertFalse(all, all.contains("Connect a network"));
        EditText fee = root.findViewWithTag("setup_fee");
        assertEquals("a client fee is hidden until it is a client's business", View.GONE, fee.getVisibility());
        assertFalse(setup.save());
        assertFalse(setup.isFinishing());
        ((EditText) root.findViewWithTag("setup_name")).setText("Ada's Shoes");
        root.findViewWithTag("setup_save").performClick();
        assertTrue(setup.isFinishing());
        assertEquals("Ada's Shoes", ai.ibiko.social.campaign.CampaignRunner.brands(setup).current().name);
    }

    private static String words(View v) {
        StringBuilder b = new StringBuilder();
        if (v instanceof TextView) {
            b.append(((TextView) v).getText()).append('\n');
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                b.append(words(g.getChildAt(i)));
            }
        }
        return b.toString();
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
        assertNull("no bottom bar: it is a screen of its own", root.findViewWithTag("tab_calendar"));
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
