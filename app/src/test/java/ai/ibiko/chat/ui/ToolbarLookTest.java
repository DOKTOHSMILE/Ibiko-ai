package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

/** The top bar's back button and actions sit in tiles; the tab you're on sits in a pill, the others don't. */
@RunWith(RobolectricTestRunner.class)
public class ToolbarLookTest {
    @Test
    public void barsAndTabsHaveTheNewLook() {
        HomeActivity home = Robolectric.buildActivity(HomeActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        View root = home.getWindow().getDecorView();
        root.getViewTreeObserver().dispatchOnGlobalLayout();
        View menu = root.findViewWithTag("home_menu");
        assertTrue("the menu sits in a tile", tiled(menu));
        assertNotNull("the tab you're on has its pill", ((android.graphics.drawable.RippleDrawable) root.findViewWithTag("tab_home")
                .getBackground()).getDrawable(0));

        DealsActivity deals = Robolectric.buildActivity(DealsActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        View d = deals.getWindow().getDecorView();
        d.getViewTreeObserver().dispatchOnGlobalLayout();
        View back = d.findViewWithTag("back");
        assertTrue("the back arrow sits in a round button", tiled(back));
        float dn = deals.getResources().getDisplayMetrics().density;
        assertTrue("48dp to tap", back.getLayoutParams().width == Math.round(48 * dn) && back.getLayoutParams().height == Math.round(48 * dn));
        android.graphics.drawable.InsetDrawable tile = (android.graphics.drawable.InsetDrawable)
                ((android.graphics.drawable.RippleDrawable) back.getBackground()).getDrawable(0);
        android.graphics.Rect pad = new android.graphics.Rect();
        tile.getPadding(pad);
        assertEquals("a 35dp tile drawn in it", (float) (Math.round(48 * dn) - Math.round(35 * dn)), (float) (pad.left + pad.right), 2f);
        assertNull("a screen of its own has no bottom bar", d.findViewWithTag("tab_home"));
    }

    private static boolean tiled(View v) {
        return v.getBackground() instanceof android.graphics.drawable.RippleDrawable
                && ((android.graphics.drawable.RippleDrawable) v.getBackground()).getNumberOfLayers() > 0
                && ((android.graphics.drawable.RippleDrawable) v.getBackground()).getDrawable(0) instanceof android.graphics.drawable.InsetDrawable;
    }
}
