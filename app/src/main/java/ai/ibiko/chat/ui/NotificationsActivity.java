package ai.ibiko.chat.ui;

import android.app.PendingIntent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

import ai.ibiko.main.Notices;

/**
 * Everything Ibiko notified about, newest first: campaign posts, replies waiting for approval, downloads, learning.
 * Unread ones are marked; tapping one opens what the notification opened (while the app has not restarted since) and
 * marks it read. "Mark all read" and "Clear" at the top.
 */
public final class NotificationsActivity extends AppCompatActivity {
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, 16);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        android.widget.ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_arrow_back, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Back");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        TextView title = Ui.text(this, "Notifications", 19, Ui.TEXT, true);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);

        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(pad, 0, pad, Ui.dp(this, 8));
        TextView readAll = Ui.button(this, "Mark all read", false);
        readAll.setOnClickListener(v -> {
            Notices.readAll(this);
            draw();
        });
        TextView clear = Ui.button(this, "Clear", false);
        clear.setOnClickListener(v -> {
            Notices.clear(this);
            draw();
        });
        actions.addView(readAll, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
        cl.leftMargin = Ui.dp(this, 12);
        actions.addView(clear, cl);
        root.addView(actions);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(pad, 0, pad, Ui.dp(this, 24));
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Notices.changed = () -> runOnUiThread(this::draw);
        draw();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Notices.changed = null;
    }

    void draw() {
        list.removeAllViews();
        List<Notices.Entry> all = Notices.all(this);
        if (all.isEmpty()) {
            TextView none = Ui.text(this, "No notifications yet. Campaign posts, replies waiting for you, downloads and"
                    + " what Ibiko learned show here.", 14, Ui.SUB, false);
            list.addView(none, Ui.wide(this, 24));
            return;
        }
        long now = System.currentTimeMillis();
        for (final Notices.Entry e : all) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(this, 12);
            card.setPadding(p, p, p, p);
            card.setBackground(Ui.round(this, e.read ? Ui.CARD : Ui.CARD_ON, e.read ? Ui.BORDER : Ui.BORDER_ON, 14));
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView t = Ui.text(this, (e.read ? "" : "● ") + (e.title.isEmpty() ? "Ibiko" : e.title), 15, Ui.TEXT, !e.read);
            top.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            top.addView(Ui.text(this, android.text.format.DateUtils.getRelativeTimeSpanString(e.at, now,
                    android.text.format.DateUtils.MINUTE_IN_MILLIS).toString(), 12, Ui.SUB, false));
            card.addView(top);
            if (!e.text.isEmpty()) {
                card.addView(Ui.text(this, e.text, 14, Ui.SUB, false), Ui.wide(this, 4));
            }
            card.setContentDescription((e.read ? "" : "Unread. ") + e.title + ". " + e.text);
            card.setOnClickListener(v -> open(e));
            Ui.press(card);
            list.addView(card, Ui.wide(this, 10));
        }
    }

    private void open(Notices.Entry e) {
        Notices.read(this, e.id);
        PendingIntent pi = Notices.opens(e.id);
        if (pi != null) {
            try {
                pi.send();
                return;
            } catch (PendingIntent.CanceledException ignored) {
                // drawn again below
            }
        }
        draw();
    }
}
