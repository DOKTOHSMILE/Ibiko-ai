package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The marketing app's five tabs along the bottom: Home, Calendar, Create, Inbox and Results. A tab opens its screen
 * (brought to the front if already open); the current one is lit. The chat and its other tools stay in the chat.
 */
final class TabBar {
    private TabBar() {
    }

    static final String HOME = "Home", CALENDAR = "Calendar", CREATE = "Create", INBOX = "Inbox", RESULTS = "Results";
    static final String[] TABS = {HOME, CALENDAR, CREATE, INBOX, RESULTS};

    /** The screen a tab opens. */
    static Intent intent(Activity a, String tab) {
        switch (tab) {
            case CALENDAR: return new Intent(a, CalendarActivity.class);
            case CREATE: return new Intent(a, CampaignWizardActivity.class);
            case INBOX: return new Intent(a, InboxActivity.class);
            case RESULTS: return LibraryActivity.intent(a, LibraryActivity.RESULTS);
            default: return new Intent(a, HomeActivity.class);
        }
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
                    a.startActivity(intent(a, tab).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                });
            }
            bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return bar;
    }
}
