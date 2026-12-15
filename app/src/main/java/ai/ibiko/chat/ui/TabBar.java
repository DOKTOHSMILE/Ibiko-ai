package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The marketing app's five tabs along the bottom: Home, Calendar, Create, Inbox and Results. In the tab screen
 * ({@link TabsActivity}) a tab switches the page in place; the current one is lit. The chat stays in the chat.
 */
public final class TabBar {
    private TabBar() {
    }

    public static final String HOME = "Home", CALENDAR = "Calendar", CREATE = "Create", INBOX = "Inbox", RESULTS = "Results";
    static final String[] TABS = {HOME, CALENDAR, CREATE, INBOX, RESULTS};
    /** The bottom bar's height. */
    static final int HEIGHT_DP = 50;

    /** The app's tab screen opened on a tab. Brought forward, and any detail screen sitting on top of it is closed. */
    public static Intent intent(android.content.Context a, String tab) {
        return new Intent(a, HomeActivity.class).putExtra(TabsActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /** The five tabs on a detail screen, so it can return to Home, Calendar, Create, Inbox or Results. */
    public static void attach(Activity a, LinearLayout root, String current) {
        root.addView(make(a, current == null ? "" : current));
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
        LinearLayout bar = new LinearLayout(a);
        bar.setBackgroundColor(Ui.SURFACE);
        int p = Ui.dp(a, 4);
        bar.setPadding(p, 0, p, 0); // the bar is 50dp tall: the tabs fill it
        for (final String tab : TABS) {
            boolean on = tab.equals(current);
            TextView t = Ui.text(a, tab, 13, on ? Ui.ACCENT : Ui.SUB, on);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
            t.setMaxLines(1);
            android.graphics.drawable.Drawable icon = a.getDrawable(icon(tab));
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(on ? Ui.ACCENT : Ui.SUB);
                int size = Ui.dp(a, 22);
                icon.setBounds(0, 0, size, size);
                t.setCompoundDrawablesRelative(null, icon, null, null);
                t.setCompoundDrawablePadding(Ui.dp(a, 2));
            }
            t.setTag("tab_" + tab.toLowerCase(java.util.Locale.ROOT));
            t.setContentDescription(tab + (on ? ", selected" : ""));
            if (on) {
                t.setBackground(Ui.round(a, Ui.CARD_ON, 0, 16));
            }
            t.setPadding(Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6));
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
            bar.addView(t, new LinearLayout.LayoutParams(0, Ui.dp(a, HEIGHT_DP), 1f));
        }
        return bar;
    }
}
