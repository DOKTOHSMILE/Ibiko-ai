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
        // the frame (top bar, Mark all read / Clear, scroll, list) is res/layout/screen_notifications.xml
        Screen s = Screen.of(this, ai.ibiko.R.layout.screen_notifications);
        LinearLayout root = s.column();
        TextView readAll = s.button(ai.ibiko.R.id.notices_read_all, false);
        readAll.setOnClickListener(v -> {
            Notices.readAll(this);
            draw();
        });
        TextView clear = s.button(ai.ibiko.R.id.notices_clear, false);
        clear.setOnClickListener(v -> {
            Notices.clear(this);
            draw();
        });
        list = s.body;
        int pad = Ui.dp(this, 16);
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
