package ai.ibiko.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.ContentCalendar;

/**
 * Every campaign's posts on one month: each day shows coloured dots for its posts (planned, posted, failed, held,
 * waiting for approval). Tapping a day lists its posts; tapping a post edits, moves, holds, lets go, retries or takes
 * it out. A post of a campaign waiting for approval opens that campaign, where the plan is approved.
 */
public final class CalendarActivity extends AppCompatActivity {
    private long month;
    private int picked;
    private TextView monthName;
    private LinearLayout grid, dayList;
    private final TimeZone zone = TimeZone.getDefault();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        long now = System.currentTimeMillis();
        month = savedInstanceState == null ? ContentCalendar.monthStart(now, 0, zone) : savedInstanceState.getLong("month");
        picked = savedInstanceState == null ? ContentCalendar.day(now, zone) : savedInstanceState.getInt("day");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, 16);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        android.widget.ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_close, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Close");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        head.addView(Ui.text(this, "Content calendar", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));

        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        TextView prev = Ui.text(this, "‹", 26, Ui.ACCENT, true);
        prev.setContentDescription("Previous month");
        prev.setGravity(Gravity.CENTER);
        prev.setOnClickListener(v -> move(-1));
        TextView next = Ui.text(this, "›", 26, Ui.ACCENT, true);
        next.setContentDescription("Next month");
        next.setGravity(Gravity.CENTER);
        next.setOnClickListener(v -> move(1));
        monthName = Ui.text(this, "", 16, Ui.TEXT, true);
        monthName.setGravity(Gravity.CENTER);
        nav.addView(prev, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        nav.addView(monthName, new LinearLayout.LayoutParams(0, -2, 1f));
        nav.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        body.addView(nav);

        LinearLayout key = new LinearLayout(this);
        key.setGravity(Gravity.CENTER);
        for (ContentCalendar.Kind k : new ContentCalendar.Kind[]{ContentCalendar.Kind.PLANNED, ContentCalendar.Kind.POSTED,
                ContentCalendar.Kind.FAILED, ContentCalendar.Kind.HELD, ContentCalendar.Kind.DRAFT}) {
            TextView t = Ui.text(this, "", 12, Ui.SUB, false);
            android.text.SpannableString dot = new android.text.SpannableString("●");
            dot.setSpan(new android.text.style.ForegroundColorSpan(colour(k)), 0, 1, 0);
            t.setText(android.text.TextUtils.concat(dot, " ", k == ContentCalendar.Kind.DRAFT ? "To approve" : k.shown));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(Ui.dp(this, 10));
            key.addView(t, lp);
        }
        body.addView(key, Ui.wide(this, 2));

        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        body.addView(grid, Ui.wide(this, 8));
        dayList = new LinearLayout(this);
        dayList.setOrientation(LinearLayout.VERTICAL);
        body.addView(dayList, Ui.wide(this, 12));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(TabBar.make(this, TabBar.CALENDAR));
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw(); // back from a campaign or an edit
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("month", month);
        out.putInt("day", picked);
    }

    private void move(int by) {
        month = ContentCalendar.monthStart(month, by, zone);
        picked = ContentCalendar.day(month, zone);
        draw();
    }

    static int colour(ContentCalendar.Kind k) {
        switch (k) {
            case POSTED:
                return Ui.GREEN;
            case FAILED:
                return Ui.CORAL;
            case HELD:
            case SKIPPED:
                return Ui.SUB;
            case DRAFT:
                return Ui.AMBER;
            default:
                return Ui.BLUE;
        }
    }

    void draw() {
        long end = ContentCalendar.monthStart(month, 1, zone);
        List<Campaign> all = CampaignRunner.store(this).all();
        Map<Integer, List<ContentCalendar.Entry>> days = ContentCalendar.days(all, month, end, zone);
        monthName.setText(new java.text.SimpleDateFormat("LLLL yyyy", java.util.Locale.getDefault()).format(new java.util.Date(month)));

        grid.removeAllViews();
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(month);
        int first = cal.getFirstDayOfWeek();
        LinearLayout names = new LinearLayout(this);
        Calendar wd = (Calendar) cal.clone();
        wd.set(Calendar.DAY_OF_WEEK, first);
        java.text.SimpleDateFormat dn = new java.text.SimpleDateFormat("EEEEE", java.util.Locale.getDefault());
        for (int i = 0; i < 7; i++) {
            TextView t = Ui.text(this, dn.format(wd.getTime()), 12, Ui.SUB, true);
            t.setGravity(Gravity.CENTER);
            names.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            wd.add(Calendar.DAY_OF_MONTH, 1);
        }
        grid.addView(names);
        int lead = (cal.get(Calendar.DAY_OF_WEEK) - first + 7) % 7;
        int count = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
        int today = ContentCalendar.day(System.currentTimeMillis(), zone);
        LinearLayout row = null;
        for (int cell = 0; cell < lead + count; cell++) {
            if (cell % 7 == 0) {
                row = new LinearLayout(this);
                grid.addView(row, Ui.wide(this, 4));
            }
            if (cell < lead) {
                row.addView(new android.view.View(this), new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
                continue;
            }
            final int d = ContentCalendar.day(month, zone) + (cell - lead);
            List<ContentCalendar.Entry> es = days.get(d);
            row.addView(dayCell(d, es, d == today), new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        }
        for (int cell = (lead + count) % 7; cell > 0 && cell < 7; cell++) {
            row.addView(new android.view.View(this), new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        }
        list(picked, days.get(picked));
    }

    private android.view.View dayCell(final int d, List<ContentCalendar.Entry> es, boolean today) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(0, Ui.dp(this, 4), 0, 0);
        boolean on = d == picked;
        c.setBackground(Ui.round(this, on ? Ui.CARD_ON : 0, today ? Ui.ACCENT : 0, 10));
        TextView n = Ui.text(this, String.valueOf(d % 100), 14, Ui.TEXT, today || on);
        n.setGravity(Gravity.CENTER);
        c.addView(n);
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        int shown = 0;
        if (es != null) {
            for (ContentCalendar.Entry e : es) {
                if (shown == 4) {
                    sb.append("+");
                    break;
                }
                int s = sb.length();
                sb.append("●");
                sb.setSpan(new android.text.style.ForegroundColorSpan(colour(e.kind)), s, s + 1, 0);
                shown++;
            }
        }
        TextView dt = Ui.text(this, "", 9, Ui.SUB, false);
        dt.setText(sb);
        dt.setGravity(Gravity.CENTER);
        c.addView(dt);
        int posts = es == null ? 0 : es.size();
        c.setContentDescription((d % 100) + ", " + posts + (posts == 1 ? " post" : " posts"));
        c.setOnClickListener(v -> {
            picked = d;
            draw();
        });
        return c;
    }

    private void list(int d, List<ContentCalendar.Entry> es) {
        dayList.removeAllViews();
        Calendar cal = Calendar.getInstance(zone);
        cal.clear();
        cal.set(d / 10000, (d / 100) % 100 - 1, d % 100);
        dayList.addView(Ui.text(this, java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(cal.getTime()),
                15, Ui.TEXT, true));
        if (es == null || es.isEmpty()) {
            dayList.addView(Ui.text(this, "No posts this day.", 14, Ui.SUB, false), Ui.wide(this, 6));
            return;
        }
        java.text.DateFormat tf = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT);
        for (final ContentCalendar.Entry e : es) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(this, 12);
            card.setPadding(p, p, p, p);
            card.setBackground(Ui.round(this, Ui.CARD, Ui.BORDER, 14));
            android.text.SpannableStringBuilder top = new android.text.SpannableStringBuilder("● ");
            top.setSpan(new android.text.style.ForegroundColorSpan(colour(e.kind)), 0, 1, 0);
            top.append(tf.format(new java.util.Date(e.item.at))).append(" · ").append(CampaignRunner.shown(e.item.network))
                    .append(" · ").append(e.kind.shown);
            TextView t = Ui.text(this, "", 14, Ui.TEXT, true);
            t.setText(top);
            card.addView(t);
            card.addView(Ui.text(this, e.campaign.name, 12, Ui.SUB, false), Ui.wide(this, 2));
            String words = e.item.text.replaceAll("\\s+", " ").trim();
            card.addView(Ui.text(this, words.length() > 140 ? words.substring(0, 140) + "…" : words, 14, Ui.TEXT, false),
                    Ui.wide(this, 6));
            if (!e.item.result.isEmpty() && e.kind != ContentCalendar.Kind.PLANNED) {
                card.addView(Ui.text(this, e.item.result.replaceFirst("^waiting:\\s*", ""), 12, Ui.SUB, false), Ui.wide(this, 4));
            }
            card.setOnClickListener(v -> act(e));
            Ui.press(card);
            dayList.addView(card, Ui.wide(this, 10));
        }
    }

    /** A post's actions: the campaign's own menu, plus hold or let go. A post waiting for approval opens its campaign. */
    void act(final ContentCalendar.Entry e) {
        if (e.kind == ContentCalendar.Kind.DRAFT) {
            startActivity(new Intent(this, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, e.campaign.id));
            return;
        }
        final Campaign c = CampaignRunner.store(this).get(e.campaign.id);
        final Campaign.Item it = c == null ? null : find(c, e.item.id);
        if (it == null) {
            draw();
            return;
        }
        final boolean held = ContentCalendar.held(it);
        final boolean canHold = it.state == Campaign.State.PLANNED;
        if (!held && !canHold) {
            PostActions.menu(this, c, it, this::draw);
            return;
        }
        String[] items = {held ? "Let it go out" : "Hold this post", "More…"};
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setItems(items, (d, which) -> {
                    if (which == 1) {
                        PostActions.menu(this, c, it, this::draw);
                        return;
                    }
                    if (held) {
                        ContentCalendar.letGo(c, it, System.currentTimeMillis());
                    } else {
                        ContentCalendar.hold(it);
                    }
                    PostActions.save(this, c, this::draw);
                    CampaignRunner.arm(this, 0);
                })
                .show();
    }

    private static Campaign.Item find(Campaign c, String id) {
        for (Campaign.Item it : c.items) {
            if (it.id.equals(id)) {
                return it;
            }
        }
        return null;
    }
}
