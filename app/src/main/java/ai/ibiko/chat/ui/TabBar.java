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

    /** The app's tab screen opened on a tab (brought to the front when it is already open). */
    public static Intent intent(android.content.Context a, String tab) {
        return new Intent(a, HomeActivity.class).putExtra(TabsActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
    }

    static LinearLayout make(final Activity a, String current) {
        LinearLayout bar = new LinearLayout(a);
        bar.setBackgroundColor(Ui.SURFACE);
        int p = Ui.dp(a, 4);
        bar.setPadding(p, p, p, p);
        for (final String tab : TABS) {
            boolean on = tab.equals(current);
            TextView t = Ui.text(a, tab, 13, on ? Ui.ACCENT : Ui.SUB, on);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Ui.dp(a, 52));
            t.setTag("tab_" + tab.toLowerCase(java.util.Locale.ROOT));
            t.setContentDescription(tab + (on ? ", selected" : ""));
            if (on) {
                t.setBackground(Ui.round(a, Ui.CARD_ON, 0, 14));
            } else {
                t.setOnClickListener(v -> {
                    if (a instanceof TabsActivity) {
                        ((TabsActivity) a).showTab(tab); // the page changes in place: no new screen
                    } else {
                        a.startActivity(intent(a, tab));
                    }
                });
            }
            bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return bar;
    }
}
