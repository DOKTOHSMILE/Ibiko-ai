package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The marketing app's bar along the bottom: Home, Calendar, Inbox and Results, with a round Create button in the
 * middle. In the tab screen ({@link TabsActivity}) a tab switches the page in place; the current one is lit. Create
 * is not a tab: like a floating button it opens its own screen ({@link CampaignWizardActivity}) over the app.
 */
public final class TabBar {
    private TabBar() {
    }

    public static final String HOME = "Home", CALENDAR = "Calendar", CREATE = "Create", INBOX = "Inbox", RESULTS = "Activity"; // RESULTS: the Activity tab (campaigns, results, media)
    /** The pages Home's pager holds. */
    static final String[] TABS = {HOME, CALENDAR, INBOX, RESULTS};
    /** The buttons along the bar, Create in the middle. */
    static final String[] BAR = {HOME, CALENDAR, CREATE, INBOX, RESULTS};
    /** The bottom bar's height. */
    static final int HEIGHT_DP = 64;

    /** The app's tab screen opened on a tab. Brought forward, and any detail screen sitting on top of it is closed. */
    public static Intent intent(android.content.Context a, String tab) {
        if (CREATE.equals(tab)) {
            return create(a);
        }
        return new Intent(a, HomeActivity.class).putExtra(TabsActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /** The Create screen, opened on its own like a floating button's screen (no bar, a back arrow). */
    public static Intent create(android.content.Context a) {
        return new Intent(a, CampaignWizardActivity.class);
    }

    /**
     * A detail screen is a screen of its own, outside Home and its tabs: no bottom bar (which made it look like Home),
     * and a back arrow at the top when the screen has none of its own. {@code current} is no longer used.
     */
    public static void attach(Activity a, LinearLayout root, String current) {
        if (a instanceof Refreshable) {
            pullToRefresh(a, root);
        }
        if (hasBack(root)) {
            return;
        }
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(a, 8);
        head.setPadding(p, p, p, 0);
        head.addView(Ui.back(a, v -> a.finish()));
        root.addView(head, 0);
    }

    /** The screen's list (the child of {@code root} that takes the spare height) in a drag-to-refresh holder. */
    static void pullToRefresh(final Activity a, LinearLayout root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            final android.view.View list = root.getChildAt(i);
            android.view.ViewGroup.LayoutParams lp = list.getLayoutParams();
            if (!(lp instanceof LinearLayout.LayoutParams) || ((LinearLayout.LayoutParams) lp).weight <= 0) {
                continue;
            }
            final androidx.swiperefreshlayout.widget.SwipeRefreshLayout pull =
                    new androidx.swiperefreshlayout.widget.SwipeRefreshLayout(a);
            pull.setTag("pull_refresh");
            pull.setColorSchemeColors(Ui.ACCENT);
            pull.setProgressBackgroundColorSchemeColor(Ui.CARD);
            root.removeViewAt(i);
            pull.addView(list, new android.view.ViewGroup.LayoutParams(-1, -1));
            pull.setOnChildScrollUpCallback((parent, child) -> TabsActivity.scrolledDown(list));
            pull.setOnRefreshListener(() -> {
                try {
                    ((Refreshable) a).refresh();
                } finally {
                    pull.postDelayed(() -> pull.setRefreshing(false), 400);
                }
            });
            root.addView(pull, i, lp);
            return;
        }
    }

    static boolean hasBack(android.view.View v) {
        if (v instanceof android.widget.ImageView && Toolbar.back(v)) {
            return true;
        }
        if (v instanceof android.widget.ImageView && String.valueOf(v.getContentDescription()).startsWith("Back")) {
            return true;
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (hasBack(g.getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Each tab's icon: a house, a calendar, a plus in a circle, an inbox tray and a bar chart. */
    static int icon(String tab) {
        switch (tab) {
            case HOME: return ai.ibiko.R.drawable.ic_tab_home;
            case CALENDAR: return ai.ibiko.R.drawable.ic_tab_calendar;
            case CREATE: return ai.ibiko.R.drawable.ic_tab_create;
            case INBOX: return ai.ibiko.R.drawable.ic_tab_inbox;
            default: return ai.ibiko.R.drawable.ic_tab_results;
        }
    }

    static LinearLayout make(final Activity a, String current) {
        // the bar blends with the screen; the tab you're on sits in a soft pill, icon over its name
        LinearLayout bar = new LinearLayout(a);
        bar.setBackgroundColor(Ui.BG);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(a, 8);
        bar.setPadding(p, Ui.dp(a, 4), p, Ui.dp(a, 4));
        for (final String tab : BAR) {
            if (CREATE.equals(tab)) {
                bar.addView(createButton(a), new LinearLayout.LayoutParams(0, Ui.dp(a, HEIGHT_DP), 1f));
                continue;
            }
            boolean on = tab.equals(current);
            TextView t = Ui.text(a, tab, 12, on ? Ui.TEXT : Ui.SUB, on);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            t.setMaxLines(1);
            android.graphics.drawable.Drawable icon = a.getDrawable(icon(tab));
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(on ? Ui.TEXT : Ui.SUB);
                int size = Ui.dp(a, 24);
                icon.setBounds(0, 0, size, size);
                t.setCompoundDrawablesRelative(null, icon, null, null);
                t.setCompoundDrawablePadding(Ui.dp(a, 4));
            }
            t.setTag(RESULTS.equals(tab) ? "tab_results" : "tab_" + tab.toLowerCase(java.util.Locale.ROOT)); // stable tag after the rename to Activity
            t.setContentDescription(tab + (on ? ", selected" : ""));
            if (on) {
                t.setBackground(Ui.round(a, Ui.FIELD, 0, 22));
            }
            t.setPadding(Ui.dp(a, 14), Ui.dp(a, 7), Ui.dp(a, 14), Ui.dp(a, 7));
            t.setMinWidth(Ui.dp(a, 64));
            t.setMinHeight(Ui.dp(a, 56));
            t.setOnClickListener(v -> {
                if (on && a instanceof TabsActivity && tab.equals(((TabsActivity) a).current())) {
                    return; // already this page
                }
                if (a instanceof TabsActivity) {
                    ((TabsActivity) a).showTab(tab); // the page changes in place: no new screen
                } else {
                    a.startActivity(intent(a, tab));
                }
            });
            Ui.press(t);
            android.widget.FrameLayout cell = new android.widget.FrameLayout(a);
            cell.setOnClickListener(v -> t.performClick()); // the whole width is the target, the pill only shows it
            cell.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(t, new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            bar.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(a, HEIGHT_DP), 1f));
        }
        return bar;
    }

    /** The round Create button: never lit, it opens the Create screen. */
    static android.view.View createButton(final Activity a) {
        android.widget.ImageView plus = new android.widget.ImageView(a);
        plus.setImageResource(ai.ibiko.R.drawable.ic_tab_create);
        plus.setColorFilter(0xFFFFFFFF);
        plus.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        int p = Ui.dp(a, 12);
        plus.setPadding(p, p, p, p);
        plus.setBackground(Ui.round(a, Ui.ACCENT, 0, 26));
        plus.setElevation(Ui.dp(a, 4));
        plus.setTag("tab_create");
        plus.setContentDescription("Create");
        plus.setOnClickListener(v -> a.startActivity(create(a)));
        Ui.press(plus);
        android.widget.FrameLayout cell = new android.widget.FrameLayout(a);
        cell.setOnClickListener(v -> plus.performClick());
        cell.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int s = Ui.dp(a, 52);
        cell.addView(plus, new android.widget.FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        return cell;
    }
}
