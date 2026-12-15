package ai.ibiko.chat.ui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * One look for every screen's top bar: the back arrow in a round button, and the actions on the right (icons and the
 * ⋮ menu) each in a rounded tile beside one another. Screens build their bars as before; this styles them once they
 * are on screen, so no screen is left in the old look.
 */
final class Toolbar {
    private Toolbar() {
    }

    private static final java.util.Set<View> DONE = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<View, Boolean>());

    /** Styles the top bars under {@code root}, now and when pages are added later. */
    static void watch(final View root) {
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> scan(root, 0));
    }

    static void scan(View v, int depth) {
        if (depth > 6 || !(v instanceof ViewGroup)) {
            return;
        }
        if (v instanceof LinearLayout && ((LinearLayout) v).getOrientation() == LinearLayout.HORIZONTAL && bar((LinearLayout) v)) {
            if (DONE.add(v)) {
                style((LinearLayout) v);
            }
            return;
        }
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            scan(g.getChildAt(i), depth + 1);
        }
    }

    /** A top bar: a row with the back arrow or Home's menu in it. */
    static boolean bar(LinearLayout row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View c = row.getChildAt(i);
            if (back(c) || "home_menu".equals(c.getTag())) {
                return true;
            }
        }
        return false;
    }

    static boolean back(View c) {
        return c instanceof ImageView && ("back".equals(c.getTag()) || "Back".contentEquals(String.valueOf(c.getContentDescription())));
    }

    static void style(LinearLayout row) {
        android.content.Context c = row.getContext();
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            if (back(v)) {
                ((ImageView) v).setImageTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT));
                v.setBackground(tile(c, true));
                margin(v, 0, Ui.dp(c, 8));
            } else if (action(v)) {
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(Ui.TEXT);
                }
                v.setBackground(tile(c, false));
                margin(v, Ui.dp(c, 4), 0);
            }
        }
    }

    /** An icon or the ⋮ menu (not a pill with words, like the business name). */
    static boolean action(View v) {
        if (v instanceof ImageView) {
            return v.getVisibility() == View.VISIBLE;
        }
        return v instanceof TextView && "⋮".contentEquals(((TextView) v).getText());
    }

    /** The round back button, or a rounded action tile, with a touch ripple; 44dp inside the 48dp target. */
    static android.graphics.drawable.Drawable tile(android.content.Context c, boolean round) {
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(Ui.FIELD);
        if (round) {
            shape.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        } else {
            shape.setCornerRadius(Ui.dp(c, 16));
        }
        int in = Ui.dp(c, 2);
        android.graphics.drawable.Drawable inset = new android.graphics.drawable.InsetDrawable(shape, in, in, in, in);
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf((Ui.TEXT & 0x00FFFFFF) | 0x22000000), inset, inset);
    }

    private static void margin(View v, int start, int end) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) lp).setMarginStart(start);
            ((ViewGroup.MarginLayoutParams) lp).setMarginEnd(end);
            v.setLayoutParams(lp);
        }
    }
}
