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
public class CalendarActivity extends TabsActivity {
    @Override
    protected String startTab() {
        return TabBar.CALENDAR;
    }

    static int colour(ContentCalendar.Kind k) {
        return Page.colour(k);
    }

    /** The page itself: the screen's own code, shown in the tab screen's pager. */
    static final class Page extends TabPage {
        private TopBar bar;
        Page(TabsActivity host) {
            super(host, TabBar.CALENDAR);
        }

        private long month, week;
        private int picked;
        /** month, week, grid or queues. */
        private String mode = "month";
        private LinearLayout lateBox, key;
        private TextView[] modeTabs;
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
            week = savedInstanceState == null ? ContentCalendar.weekStart(now, 0, zone) : savedInstanceState.getLong("week");
            mode = savedInstanceState == null ? "month" : savedInstanceState.getString("mode", "month");

            // the frame (title bar, scroll, body) is res/layout/page_calendar.xml; the calendar is drawn into the body
            LinearLayout root = (LinearLayout) inflate(ai.ibiko.R.layout.page_calendar);
            root.setBackgroundColor(Ui.BG);
            // the top bar (business, model, chat, menu) is the same on every tab: res/layout/top_bar.xml
            bar = TopBar.bind(this, root, "Calendar", this::draw);
            LinearLayout body = root.findViewById(ai.ibiko.R.id.page_body);

            // Month, Week or Grid; posts are dragged to another day in Month and Week
            LinearLayout modes = new LinearLayout(this);
            String[][] names = {{"month", "Month"}, {"week", "Week"}, {"grid", "Grid"}, {"queues", "Queues"}};
            modeTabs = new TextView[names.length];
            for (int i = 0; i < names.length; i++) {
                final String m = names[i][0];
                TextView t = Ui.oneLine(Ui.button(this, names[i][1], false));
                t.setTag("mode_" + m);
                t.setOnClickListener(v -> {
                    mode = m;
                    draw();
                });
                modeTabs[i] = t;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.leftMargin = i == 0 ? 0 : Ui.dp(this, 6);
                modes.addView(t, lp);
            }
            body.addView(modes, Ui.wide(this, 4));
            lateBox = new LinearLayout(this);
            lateBox.setOrientation(LinearLayout.VERTICAL);
            body.addView(lateBox);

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

            key = new LinearLayout(this);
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

            setContentView(root);
        }

        @Override
        protected void onResume() {
            super.onResume();
            bar.showBusiness(); // switched on another tab, it shows here too
            draw(); // back from a campaign or an edit
        }

        @Override
        protected void onSaveInstanceState(Bundle out) {
            super.onSaveInstanceState(out);
            out.putLong("month", month);
            out.putInt("day", picked);
            out.putLong("week", week);
            out.putString("mode", mode);
        }

        /** Lights the selected Month / Week / Grid / Queues button without throwing away its inset or ripple. */
        private void paintMode(TextView t, boolean on) {
            int ink = on ? Ui.ON_CORAL : Ui.TEXT;
            if (t instanceof com.google.android.material.button.MaterialButton) {
                com.google.android.material.button.MaterialButton m =
                        (com.google.android.material.button.MaterialButton) t;
                m.setBackgroundTintList(android.content.res.ColorStateList.valueOf(on ? Ui.ACCENT : Ui.SURFACE));
                m.setTextColor(ink);
                m.setStrokeColor(android.content.res.ColorStateList.valueOf(on ? Ui.ACCENT : Ui.LINE));
                m.setStrokeWidth(on ? 0 : Ui.dp(this, 1));
                return;
            }
            t.setBackground(Ui.round(this, on ? Ui.ACCENT : 0, on ? 0 : Ui.BORDER, 12));
            t.setTextColor(ink);
            int x = Ui.dp(this, 8);
            t.setPadding(x, 0, x, 0);
        }

        private void move(int by) {
            if ("week".equals(mode)) {
                week = ContentCalendar.weekStart(week, by, zone);
                draw();
                return;
            }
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
            List<Campaign> all = CampaignRunner.store(this).all();
            long now = System.currentTimeMillis();
            for (int i = 0; i < modeTabs.length; i++) {
                paintMode(modeTabs[i], ("mode_" + mode).equals(modeTabs[i].getTag()));
            }
            // late posts first: the owner should know before planning more
            lateBox.removeAllViews();
            List<ContentCalendar.Entry> late = ContentCalendar.late(all, now, 15 * 60_000L);
            if (!late.isEmpty()) {
                String howLate = ai.ibiko.social.campaign.LatePosts.howLate(now - late.get(0).item.at);
                LinearLayout warn = Cards.actionCard(this, "Late", late.size() + (late.size() == 1 ? " post didn't" : " posts didn't")
                        + " go out on time (the oldest " + howLate + " ago). Ibiko posts it when the phone is on and online;"
                        + " you can also post it now or move it.", "See late posts", v -> startActivity(new Intent(this, TodayActivity.class)));
                warn.setTag("late_warning");
                lateBox.addView(warn, Ui.wide(this, 8));
            }
            key.setVisibility("grid".equals(mode) || "queues".equals(mode) ? android.view.View.GONE : android.view.View.VISIBLE);
            if ("queues".equals(mode)) {
                drawQueues(all, now);
                return;
            }
            if ("week".equals(mode)) {
                drawWeek(all);
                return;
            }
            if ("grid".equals(mode)) {
                drawGrid(all, now);
                return;
            }
            long end = ContentCalendar.monthStart(month, 1, zone);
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
            dropOn(c, d);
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
                dragFrom(card, e);
                Ui.press(card);
                dayList.addView(card, Ui.wide(this, 10));
            }
        }

        /** The week, a day to a row: each post a line to tap or hold and drag to another day. */
        private void drawWeek(List<Campaign> all) {
            long end = ContentCalendar.weekStart(week, 1, zone);
            Map<Integer, List<ContentCalendar.Entry>> days = ContentCalendar.days(all, week, end, zone);
            java.text.DateFormat df = new java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault());
            monthName.setText(df.format(new java.util.Date(week)) + " \u2013 " + df.format(new java.util.Date(end - 1)));
            grid.removeAllViews();
            dayList.removeAllViews();
            java.text.SimpleDateFormat dayName = new java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault());
            java.text.DateFormat tf = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT);
            int today = ContentCalendar.day(System.currentTimeMillis(), zone);
            Calendar cal = Calendar.getInstance(zone);
            cal.setTimeInMillis(week);
            for (int i = 0; i < 7; i++) {
                final int d = ContentCalendar.day(cal.getTimeInMillis(), zone);
                List<ContentCalendar.Entry> es = days.get(d);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                int p = Ui.dp(this, 10);
                row.setPadding(p, p, p, p);
                row.setBackground(Ui.round(this, Ui.CARD, d == today ? Ui.ACCENT : Ui.BORDER, 12));
                row.setTag("week_day_" + i);
                int n = es == null ? 0 : es.size();
                row.addView(Ui.text(this, dayName.format(cal.getTime()) + (n == 0 ? "" : " \u00b7 " + n + (n == 1 ? " post" : " posts")),
                        14, Ui.TEXT, true));
                for (int k = 0; es != null && k < es.size(); k++) {
                    final ContentCalendar.Entry e = es.get(k);
                    android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder("\u25cf ");
                    line.setSpan(new android.text.style.ForegroundColorSpan(colour(e.kind)), 0, 1, 0);
                    String words = e.item.text.replaceAll("\\s+", " ").trim();
                    line.append(tf.format(new java.util.Date(e.item.at))).append(" \u00b7 ").append(CampaignRunner.shown(e.item.network))
                            .append(" \u00b7 ").append(words.length() > 48 ? words.substring(0, 48) + "\u2026" : words);
                    TextView t = Ui.text(this, "", 13, Ui.TEXT, false);
                    t.setText(line);
                    t.setMinHeight(Ui.dp(this, 40));
                    t.setGravity(Gravity.CENTER_VERTICAL);
                    t.setOnClickListener(v -> act(e));
                    dragFrom(t, e);
                    row.addView(t);
                }
                dropOn(row, d);
                grid.addView(row, Ui.wide(this, 6));
                cal.add(Calendar.DAY_OF_MONTH, 1);
            }
            dayList.addView(Ui.text(this, "Hold a post and drag it to another day to move it; it keeps its time.", 12, Ui.SUB, false),
                    Ui.wide(this, 4));
        }

        /** The next 30 days' posts as pictures, three across, campaign by campaign: how the feed will look. */
        private void drawGrid(List<Campaign> all, long now) {
            monthName.setText("Next 30 days");
            grid.removeAllViews();
            dayList.removeAllViews();
            ai.ibiko.social.campaign.Results results = CampaignRunner.results(this);
            boolean any = false;
            for (Campaign c : all) {
                List<Campaign.Item> next = new java.util.ArrayList<Campaign.Item>();
                for (Campaign.Item it : c.items) {
                    if (it.at >= now - 24 * 3600_000L && it.at < now + 30L * 24 * 3600_000L) {
                        next.add(it);
                    }
                }
                if (next.isEmpty()) {
                    continue;
                }
                any = true;
                next.sort((x, y) -> Long.compare(x.at, y.at));
                grid.addView(Ui.text(this, c.name, 15, Ui.TEXT, true), Ui.wide(this, 12));
                PostGrid.add(host, c, next, results, grid, this::draw);
            }
            if (!any) {
                LinearLayout empty = Cards.emptyState(this, "No posts in the next 30 days",
                        "Plan a week of posts and they appear here as pictures, the way your feed will look.", "New campaign",
                        v -> startActivity(new Intent(this, CampaignWizardActivity.class)));
                empty.setTag("grid_empty");
                grid.addView(empty, Ui.wide(this, 8));
            }
        }

        /** Each network's queue, like Buffer: its next posts and how much of today's daily limit is used. */
        private void drawQueues(List<Campaign> all, long now) {
            monthName.setText("Queues");
            grid.removeAllViews();
            dayList.removeAllViews();
            List<ai.ibiko.social.campaign.ChannelQueue.Lane> lanes = ai.ibiko.social.campaign.ChannelQueue.of(all, now, zone, 3);
            java.text.DateFormat when = new java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.getDefault());
            for (ai.ibiko.social.campaign.ChannelQueue.Lane l : lanes) {
                LinearLayout card = Cards.box(this);
                card.setTag("queue_" + l.network);
                card.addView(Ui.text(this, CampaignRunner.shown(l.network), 16, Ui.TEXT, true));
                card.addView(Ui.text(this, l.todayLine(), 13, l.full() ? Ui.AMBER : Ui.SUB, false), Ui.wide(this, 2));
                for (Campaign.Item it : l.next) {
                    String words = it.text.length() > 70 ? it.text.substring(0, 70) + "…" : it.text;
                    card.addView(Ui.text(this, when.format(new java.util.Date(it.at)), 13, Ui.ACCENT, true), Ui.wide(this, 8));
                    card.addView(Ui.text(this, words, 14, Ui.TEXT, false), Ui.wide(this, 2));
                }
                int more = l.waiting - l.next.size();
                if (more > 0) {
                    card.addView(Ui.text(this, "and " + more + " more waiting", 13, Ui.SUB, false), Ui.wide(this, 8));
                }
                grid.addView(card, Ui.wide(this, 10));
            }
            if (lanes.isEmpty()) {
                grid.addView(Cards.emptyState(this, "Nothing queued",
                        "Start a campaign and its posts line up here, network by network.", "New campaign",
                        v -> startActivity(new Intent(this, CampaignWizardActivity.class))), Ui.wide(this, 8));
            }
        }

        /** Holding a post starts dragging it; its campaign and post ids travel with it. */
        private void dragFrom(android.view.View v, final ContentCalendar.Entry e) {
            if (e.kind == ContentCalendar.Kind.DRAFT || (e.item.state != Campaign.State.PLANNED && !ContentCalendar.held(e.item))) {
                return; // out, failed or waiting for approval: nothing to move
            }
            v.setOnLongClickListener(x -> {
                android.content.ClipData data = android.content.ClipData.newPlainText("post", e.campaign.id + "\n" + e.item.id);
                x.startDragAndDrop(data, new android.view.View.DragShadowBuilder(x), null, 0);
                return true;
            });
        }

        /** A day that takes a dragged post: it moves there at its own time. */
        private void dropOn(android.view.View v, final int day) {
            v.setOnDragListener((x, ev) -> {
                switch (ev.getAction()) {
                    case android.view.DragEvent.ACTION_DRAG_STARTED:
                        return ev.getClipDescription() != null && ev.getClipDescription().hasMimeType("text/plain");
                    case android.view.DragEvent.ACTION_DRAG_ENTERED:
                        x.setAlpha(0.6f);
                        return true;
                    case android.view.DragEvent.ACTION_DRAG_EXITED:
                    case android.view.DragEvent.ACTION_DRAG_ENDED:
                        x.setAlpha(1f);
                        return true;
                    case android.view.DragEvent.ACTION_DROP:
                        x.setAlpha(1f);
                        String[] ids = String.valueOf(ev.getClipData().getItemAt(0).getText()).split("\n");
                        moveTo(ids[0], ids.length > 1 ? ids[1] : "", day);
                        return true;
                    default:
                        return true;
                }
            });
        }

        /** Moves a post to a day (from a drop), saves it and sets the next wake-up. */
        void moveTo(String campaignId, String itemId, int day) {
            Campaign c = CampaignRunner.store(this).get(campaignId);
            Campaign.Item it = c == null ? null : find(c, itemId);
            if (it == null) {
                draw();
                return;
            }
            String why = ContentCalendar.moveTo(it, day, zone, System.currentTimeMillis());
            if (!why.isEmpty()) {
                android.widget.Toast.makeText(this, why, android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            picked = day;
            PostActions.save(host, c, this::draw);
            CampaignRunner.arm(this, 0);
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
                PostActions.menu(host, c, it, this::draw);
                return;
            }
            String[] items = {held ? "Let it go out" : "Hold this post", "More…"};
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setItems(items, (d, which) -> {
                        if (which == 1) {
                            PostActions.menu(host, c, it, this::draw);
                            return;
                        }
                        if (held) {
                            ContentCalendar.letGo(c, it, System.currentTimeMillis());
                        } else {
                            ContentCalendar.hold(it);
                        }
                        PostActions.save(host, c, this::draw);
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
}
