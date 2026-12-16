package ai.ibiko.chat.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.text.DateFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignBoard;
import ai.ibiko.social.campaign.CampaignDraft;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Lead;
import ai.ibiko.social.campaign.LeadSender;
import ai.ibiko.social.campaign.Results;

/**
 * The campaigns dashboard, the social media manager's own corner: at a glance what is running, what is coming up and
 * what is past, with this week's numbers; every campaign as a card (its state, progress, next post and how people
 * responded) that opens to its studio conversation. New campaign, Products and Leads are one tap away.
 */
public final class CampaignsActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        fill();
    }

    private LinearLayout body;
    /** The tab on screen; null is All, every campaign at once. */
    private CampaignBoard.Bucket tab = null;
    /** What the search box narrows the list to (name, business, networks), and the order it is in. */
    private String query = "";
    private int sort;
    static final String[] SORTS = { "Newest", "Name", "Starts soonest", "Most posts" };
    private boolean planningNow;
    private final Runnable refresh = () -> {
        if (!isFinishing()) {
            fill();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        if (savedInstanceState != null && savedInstanceState.getString("tab") != null) {
            String t = savedInstanceState.getString("tab");
            tab = "ALL".equals(t) ? null : CampaignBoard.Bucket.valueOf(t);
            sort = savedInstanceState.getInt("sort", 0);
        }
        if (savedInstanceState != null) {
            query = savedInstanceState.getString("query", ""); // the search typed before a rotation stays
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        head.addView(iconButton(ai.ibiko.R.drawable.ic_arrow_back, "Back", v -> finish()),
                new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        TextView title = Ui.text(this, "Campaigns", 19, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(iconButton(ai.ibiko.R.drawable.ic_plus, "New campaign", v -> newCampaign()),
                new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        root.addView(head);
        // search every campaign: kept above the list, so typing doesn't lose the box when the list redraws
        android.widget.EditText search = new android.widget.EditText(this);
        search.setTag("campaign_search");
        search.setHint("Search campaigns");
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(Ui.TEXT);
        search.setHintTextColor(Ui.SUB);
        search.setBackground(Ui.round(this, Ui.SURFACE, Ui.LINE, 22));
        search.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setText(query);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                String q = e.toString().trim();
                if (q.equals(query)) {
                    return;
                }
                query = q;
                if (list != null) {
                    showList(); // filters what is on screen: no file is read again for a letter
                } else {
                    fill();
                }
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.setMargins(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 8));
        root.addView(search, sp);
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 32));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.CREATE);
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        CampaignRunner.seen(this); // what needed the person is in front of them now
        fill();
    }

    @Override
    protected void onPause() {
        super.onPause();
        body.removeCallbacks(refresh);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("tab", tab == null ? "ALL" : tab.name());
        out.putInt("sort", sort);
        out.putString("query", query);
    }

    private ImageView iconButton(int icon, String what, View.OnClickListener tap) {
        ImageView b = Ui.icon(this, icon, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        b.setContentDescription(what);
        int p = Ui.dp(this, 12);
        b.setPadding(p, p, p, p);
        b.setOnClickListener(tap);
        Ui.press(b);
        return b;
    }

    private void fill() {
        body.removeCallbacks(refresh);
        body.removeAllViews();
        planningNow = false;
        final long now = System.currentTimeMillis();
        List<Campaign> all = CampaignRunner.store(this).all();
        Set<String> planning = new HashSet<String>();
        for (Campaign c : all) {
            if (CampaignDraft.planning(c.id) != null) {
                planning.add(c.id);
                planningNow = true;
            }
        }
        Results results = CampaignRunner.results(this);
        List<Lead> leads = LeadSender.store(this).all();
        int waitingLeads = 0;
        for (Lead l : leads) {
            waitingLeads += l.state == Lead.State.NEW ? 1 : 0; // leads and replies waiting for a tap
        }
        List<Campaign> running = CampaignBoard.of(all, CampaignBoard.Bucket.RUNNING, planning, now);
        List<Campaign> upcoming = CampaignBoard.of(all, CampaignBoard.Bucket.UPCOMING, planning, now);
        List<Campaign> past = CampaignBoard.of(all, CampaignBoard.Bucket.PAST, planning, now);

        body.addView(weekSection(all, leads, results, now), Ui.wide(this, 4)); // the week's report, first on the page
        if (!running.isEmpty()) {
            body.addView(todayCard(ai.ibiko.social.campaign.TodaySummary.of(all, now, java.util.TimeZone.getDefault())),
                    Ui.wide(this, 4));
        }
        LinearLayout tiles = new LinearLayout(this);
        tiles.addView(tile(String.valueOf(running.size()), "Running"), weighted(0));
        tiles.addView(tile(String.valueOf(upcoming.size()), "Coming up"), weighted(8));
        body.addView(tiles, Ui.wide(this, 4));

        // every campaign's response put together, and which kinds of post do best (what the next plan learns from)
        LinearLayout perf = new LinearLayout(this);
        perf.setOrientation(LinearLayout.VERTICAL);
        perf.setBackground(Ui.round(this, Ui.SURFACE, 0, 20));
        int pp = Ui.dp(this, 16);
        perf.setPadding(pp, pp, pp, pp);
        perf.addView(Ui.heading(this, "Performance"));
        // deleted campaigns' history still counts: what worked is learned from every campaign ever run
        List<Campaign> deleted = CampaignRunner.archive(this).all();
        deleted.sort((x, y) -> Long.compare(y.deletedAt, x.deletedAt));
        List<Campaign> ever = new java.util.ArrayList<Campaign>(all);
        ever.addAll(deleted);
        TextView perfText = Ui.text(this, results.insights(ever, java.util.TimeZone.getDefault()), 14, Ui.TEXT, false);
        perfText.setTextIsSelectable(true);
        perf.addView(perfText, Ui.wide(this, 6));
        perf.addView(Ui.text(this, "Counted from your accounts' notifications (reactions, comments, replies, shares). The next"
                + " plan is written with what works.", 12, Ui.SUB, false), Ui.wide(this, 8));
        LinearLayout reports = new LinearLayout(this);
        reports.addView(chip("Send weekly report", false, v -> weeklyReport()), new LinearLayout.LayoutParams(-2, -2));
        reports.addView(chip("Best posts", false, v -> bestPosts()), marginStart(8));
        perf.addView(reports, Ui.wide(this, 12));

        LinearLayout quick = new LinearLayout(this);
        quick.addView(chip("New campaign", true, v -> newCampaign()), new LinearLayout.LayoutParams(-2, -2));
        quick.addView(chip("Ask in chat", false, v -> startActivity(ai.ibiko.CampaignRoom.create(this))), marginStart(8));
        quick.addView(chip("Today", false, v -> startActivity(new Intent(this, TodayActivity.class))), marginStart(8));
        quick.addView(chip("Calendar", false, v -> startActivity(TabBar.intent(this, TabBar.CALENDAR))), marginStart(8));
        quick.addView(chip("Products", false, v -> startActivity(new Intent(this, CatalogActivity.class))), marginStart(8));
        quick.addView(chip("Media", false, v -> startActivity(LibraryActivity.intent(this, LibraryActivity.MEDIA))), marginStart(8));
        quick.addView(chip("Results", false, v -> startActivity(TabBar.intent(this, TabBar.RESULTS))), marginStart(8));
        final int leadCount = waitingLeads;
        quick.addView(chip(leadCount > 0 ? "Leads · " + leadCount : "Leads", false,
                v -> startActivity(SocialActivity.leads(this, null))), marginStart(8));
        quick.addView(chip("Accounts", false, v -> startActivity(new Intent(this, SocialActivity.class))), marginStart(8));
        android.widget.HorizontalScrollView qs = new android.widget.HorizontalScrollView(this);
        qs.setHorizontalScrollBarEnabled(false);
        qs.addView(quick);
        body.addView(qs, Ui.wide(this, 14));

        // All · Running · Coming up · Past
        LinearLayout tabs = new LinearLayout(this);
        tabs.setBackground(Ui.round(this, Ui.SURFACE, 0, 24));
        int tp = Ui.dp(this, 4);
        tabs.setPadding(tp, tp, tp, tp);
        tabs.addView(tabButton(null, "All", all.size() + deleted.size()), new LinearLayout.LayoutParams(0, -2, 1f));
        tabs.addView(tabButton(CampaignBoard.Bucket.RUNNING, "Running", running.size()), new LinearLayout.LayoutParams(0, -2, 1f));
        tabs.addView(tabButton(CampaignBoard.Bucket.UPCOMING, "Coming up", upcoming.size()), new LinearLayout.LayoutParams(0, -2, 1f));
        tabs.addView(tabButton(CampaignBoard.Bucket.PAST, "Past", past.size() + deleted.size()), new LinearLayout.LayoutParams(0, -2, 1f));
        body.addView(tabs, Ui.wide(this, 18));
        // the order, a tap to change
        TextView order = chip("Sort: " + SORTS[sort], false, v -> {
            sort = (sort + 1) % SORTS.length;
            fill();
        });
        order.setTag("campaign_sort");
        order.setMinHeight(Ui.dp(this, 34));
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-2, -2);
        op.topMargin = Ui.dp(this, 10);
        body.addView(order, op);

        listAll = tab == null ? new java.util.ArrayList<Campaign>(all) : tab == CampaignBoard.Bucket.RUNNING ? running
                : tab == CampaignBoard.Bucket.UPCOMING ? upcoming : past;
        listDeleted = deleted;
        listPlanning = planning;
        listResults = results;
        listLeads = leads;
        listNow = now;
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list);
        showList();
        body.addView(perf, Ui.wide(this, 20)); // how they did, under the list: the campaigns come first
        if (planningNow) {
            body.postDelayed(refresh, 3000); // planning's progress, as it goes
        }
    }

    /** The campaigns of the tab, as the last {@link #fill} read them; the search filters these without reading again. */
    private LinearLayout list;
    private List<Campaign> listAll, listDeleted;
    private Set<String> listPlanning;
    private Results listResults;
    private List<Lead> listLeads;
    private long listNow;

    private void showList() {
        LinearLayout body = list;
        body.removeAllViews();
        Set<String> planning = listPlanning;
        Results results = listResults;
        List<Lead> leads = listLeads;
        long now = listNow;
        boolean withDeleted = tab == null || tab == CampaignBoard.Bucket.PAST;
        List<Campaign> shown = arranged(matching(listAll, query), sort);
        List<Campaign> deleted = arranged(matching(listDeleted, query), sort);
        if (!query.isEmpty() && shown.isEmpty() && (!withDeleted || deleted.isEmpty())) {
            TextView t = Ui.text(this, "No campaign matches \u201c" + query + "\u201d.", 14, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(this, 12), Ui.dp(this, 28), Ui.dp(this, 12), Ui.dp(this, 12));
            body.addView(t);
        } else if (shown.isEmpty() && !(withDeleted && !deleted.isEmpty())) {
            String none = tab == null ? "No campaigns yet. Plan one in the wizard, or ask Ibiko in the chat."
                    : tab == CampaignBoard.Bucket.RUNNING ? "No campaign is running. Plan one, approve it, and it posts by itself."
                    : tab == CampaignBoard.Bucket.UPCOMING ? "Nothing coming up. Campaigns being planned, waiting for your review,"
                    + " or approved to start later show here." : "No finished campaigns yet.";
            TextView t = Ui.text(this, none, 14, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(this, 12), Ui.dp(this, 28), Ui.dp(this, 12), Ui.dp(this, 12));
            body.addView(t);
            if (tab != CampaignBoard.Bucket.PAST) {
                TextView plan = Ui.button(this, "Plan a campaign", true);
                plan.setOnClickListener(v -> newCampaign());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.gravity = Gravity.CENTER_HORIZONTAL;
                body.addView(plan, lp);
            }
        }
        SocialAccounts accounts = SocialWeb.accounts(this);
        for (Campaign c : shown) {
            int found = 0;
            for (Lead l : leads) {
                found += l.campaign.equals(c.id) && l.kind == Lead.Kind.LEAD ? 1 : 0;
            }
            body.addView(card(c, planning.contains(c.id), results, accounts, found, now), Ui.wide(this, 12));
        }
        if (withDeleted && !deleted.isEmpty()) {
            body.addView(Ui.text(this, "Deleted \u00B7 history kept", 15, Ui.TEXT, true), Ui.wide(this, 20));
            for (Campaign c : deleted) {
                int found = 0;
                for (Lead l : leads) {
                    found += l.campaign.equals(c.id) && l.kind == Lead.Kind.LEAD ? 1 : 0;
                }
                body.addView(card(c, false, results, accounts, found, now), Ui.wide(this, 12));
            }
        }
    }

    private LinearLayout.LayoutParams weighted(int startDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f); // as tall as the tallest in the row
        lp.setMarginStart(Ui.dp(this, startDp));
        return lp;
    }

    private LinearLayout.LayoutParams marginStart(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(Ui.dp(this, dp));
        return lp;
    }

    /** The week's report as part of the page: the numbers with last week's change, then each campaign's share. */
    private View weekSection(List<Campaign> all, List<Lead> leads, Results results, long now) {
        java.util.TimeZone zone = java.util.TimeZone.getDefault();
        List<Campaign> every = new java.util.ArrayList<Campaign>(all);
        every.addAll(CampaignRunner.archive(this).all());
        ai.ibiko.social.campaign.WeeklyReport.Week w = ai.ibiko.social.campaign.WeeklyReport.of(every, leads, results, now, zone);
        String business = ai.ibiko.social.campaign.WeeklyReport.business(every, now);
        java.text.SimpleDateFormat d = new java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault());
        d.setTimeZone(zone);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, business.isEmpty() ? "Your week" : business + " \u00B7 your week", 17, Ui.TEXT, true);
        title.setMaxLines(2);
        box.addView(title);
        box.addView(Ui.text(this, d.format(new java.util.Date(w.from)) + " \u2013 " + d.format(new java.util.Date(w.to)), 12, Ui.SUB, false));
        ai.ibiko.social.campaign.WeeklyReport.Week b = w.before;
        String[][] t = {{String.valueOf(w.posts), "posts out", b == null ? "" : ai.ibiko.social.campaign.WeeklyReport.change(w.posts, b.posts)},
                {String.format(java.util.Locale.getDefault(), "%,d", w.views), "views", b == null ? "" : ai.ibiko.social.campaign.WeeklyReport.change(w.views, b.views)},
                {String.valueOf(w.reactions), "reactions", b == null ? "" : ai.ibiko.social.campaign.WeeklyReport.change(w.reactions, b.reactions)},
                {String.valueOf(w.talk), "comments & shares", b == null ? "" : ai.ibiko.social.campaign.WeeklyReport.change(w.talk, b.talk)},
                {String.valueOf(w.leads), "new leads", b == null ? "" : ai.ibiko.social.campaign.WeeklyReport.change(w.leads, b.leads)},
                {String.valueOf(w.failed), "didn't go out", ""}};
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < 3; i++) {
                String[] x = t[r * 3 + i];
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
                tile.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
                android.text.SpannableStringBuilder n = new android.text.SpannableStringBuilder(x[0]);
                if (!x[2].isEmpty()) {
                    int at = n.length();
                    n.append(' ').append(x[2]);
                    n.setSpan(new android.text.style.ForegroundColorSpan(x[2].startsWith("\u25BC") ? 0xFFFF8A8A : Ui.GREEN), at, n.length(), 0);
                    n.setSpan(new android.text.style.RelativeSizeSpan(0.6f), at, n.length(), 0);
                }
                TextView num = Ui.text(this, "", 20, Ui.TEXT, true);
                num.setText(n);
                tile.addView(Ui.oneLine(num));
                tile.addView(Ui.oneLine(Ui.text(this, x[1], 11, Ui.SUB, false)));
                tile.setContentDescription(x[0] + " " + x[1] + (x[2].isEmpty() ? "" : ", " + x[2]));
                row.addView(tile, weighted(i == 0 ? 0 : 8));
            }
            box.addView(row, Ui.wide(this, r == 0 ? 12 : 8));
        }
        if (w.best != null || !w.campaigns.isEmpty()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
            int p = Ui.dp(this, 14);
            card.setPadding(p, p, p, p);
            if (w.best != null) {
                card.addView(Ui.text(this, "Best post", 12, Ui.ACCENT, true));
                card.addView(Ui.text(this, "\u201c" + CampaignRunner.firstWords(w.best.text, 16) + "\u2026\u201d", 14, Ui.TEXT, false), Ui.wide(this, 4));
                card.addView(Ui.text(this, CampaignRunner.shown(w.best.network) + " \u00B7 " + w.bestScore + " points"
                        + (w.bestHour >= 0 && w.bestScore > 0 ? " \u00B7 best around " + String.format(java.util.Locale.US, "%02d:00", w.bestHour) : ""),
                        12, Ui.SUB, false), Ui.wide(this, 2));
            }
            if (!w.campaigns.isEmpty()) {
                card.addView(Ui.text(this, "Campaigns", 12, Ui.ACCENT, true), Ui.wide(this, w.best != null ? 12 : 0));
                for (String[] c : w.campaigns) {
                    LinearLayout row = new LinearLayout(this);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    TextView name = Ui.text(this, c[0], 14, Ui.TEXT, false);
                    name.setMaxLines(1);
                    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
                    row.addView(Ui.text(this, c[1] + " posts \u00B7 " + c[2] + " responses", 12, Ui.SUB, false), marginStart(8));
                    card.addView(row, Ui.wide(this, 6));
                }
            }
            box.addView(card, Ui.wide(this, 8));
        }
        return box;
    }

    private View tile(String number, String label) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
        t.addView(Ui.oneLine(Ui.text(this, number, 22, Ui.ACCENT, true))); // the numbers in the accent: they read first
        t.addView(Ui.oneLine(Ui.text(this, label, 11, Ui.SUB, false)));
        t.setContentDescription(number + " " + label);
        return t;
    }

    private TextView chip(String label, boolean primary, View.OnClickListener tap) {
        TextView b = Ui.text(this, label, 14, primary ? Ui.ON_CORAL : Ui.TEXT, primary);
        b.setBackground(primary ? Ui.glow(this, Ui.CORAL, 20) : Ui.round(this, Ui.SURFACE, Ui.LINE, 20));
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(Ui.dp(this, 40));
        b.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        b.setOnClickListener(tap);
        Ui.press(b);
        return b;
    }

    /** The campaigns whose name, business, offer or networks hold {@code q} (all of them when it is empty). */
    static List<Campaign> matching(List<Campaign> in, String q) {
        if (q == null || q.isEmpty()) {
            return in;
        }
        String want = q.toLowerCase(java.util.Locale.ROOT);
        List<Campaign> out = new java.util.ArrayList<Campaign>();
        for (Campaign c : in) {
            String hay = (c.name + " " + c.brief.business + " " + c.brief.offer + " " + String.join(" ", CampaignBoard.networks(c))
                    + " " + c.format()).toLowerCase(java.util.Locale.ROOT);
            if (hay.contains(want)) {
                out.add(c);
            }
        }
        return out;
    }

    /** {@code in} in the chosen order (see {@link #SORTS}). */
    static List<Campaign> arranged(List<Campaign> in, int sort) {
        List<Campaign> out = new java.util.ArrayList<Campaign>(in);
        java.util.Comparator<Campaign> by;
        switch (sort) {
            case 1:
                by = (x, y) -> x.name.compareToIgnoreCase(y.name);
                break;
            case 2:
                by = (x, y) -> Long.compare(CampaignBoard.span(x)[0] == 0 ? Long.MAX_VALUE : CampaignBoard.span(x)[0],
                        CampaignBoard.span(y)[0] == 0 ? Long.MAX_VALUE : CampaignBoard.span(y)[0]);
                break;
            case 3:
                by = (x, y) -> Integer.compare(y.items.size(), x.items.size());
                break;
            default:
                by = (x, y) -> Long.compare(Math.max(y.createdAt, y.deletedAt), Math.max(x.createdAt, x.deletedAt));
        }
        out.sort(by);
        return out;
    }

    /**
     * Today at a glance, on top: a coloured card with the next post's time (or how many are late), what went out and
     * what failed, and two buttons: Post now (what is due goes at once) and Today (every post of the day).
     */
    private View todayCard(ai.ibiko.social.campaign.TodaySummary t) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setTag("campaigns_today");
        int top = t.late > 0 ? 0xFFD9822B : Ui.CORAL;
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{top, darker(top)});
        bg.setCornerRadius(Ui.dp(this, 22));
        card.setBackground(bg);
        int p = Ui.dp(this, 18);
        card.setPadding(p, p, p, p);
        card.addView(Ui.text(this, "TODAY", 11, 0xCCFFFFFF, true));
        card.addView(Ui.text(this, t.headline(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)), 20,
                0xFFFFFFFF, true), Ui.wide(this, 4));
        card.addView(Ui.text(this, t.line(), 14, 0xE6FFFFFF, false), Ui.wide(this, 2));
        LinearLayout row = new LinearLayout(this);
        TextView now = Ui.text(this, "Post now", 14, top, true);
        now.setGravity(android.view.Gravity.CENTER);
        now.setBackground(Ui.round(this, 0xFFFFFFFF, 0, 18));
        now.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        now.setOnClickListener(v -> {
            CampaignRunner.kick(this);
            android.widget.Toast.makeText(this, "Posting what is due\u2026", android.widget.Toast.LENGTH_SHORT).show();
        });
        Ui.press(now);
        TextView day = Ui.text(this, "Today\u2019s posts  \u203A", 14, 0xFFFFFFFF, true);
        day.setGravity(android.view.Gravity.CENTER);
        day.setBackground(Ui.round(this, 0x33FFFFFF, 0, 18));
        day.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        day.setOnClickListener(v -> startActivity(new Intent(this, TodayActivity.class)));
        Ui.press(day);
        row.addView(now, new LinearLayout.LayoutParams(-2, -2));
        row.addView(day, marginStart(8));
        card.addView(row, Ui.wide(this, 14));
        return card;
    }

    private static int darker(int c) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c, hsv);
        hsv[2] *= 0.72f;
        return android.graphics.Color.HSVToColor(0xFF, hsv);
    }

    private TextView tabButton(final CampaignBoard.Bucket which, String label, int count) {
        boolean on = tab == which;
        TextView b = Ui.text(this, label + (count > 0 ? " · " + count : ""), 14, on ? Ui.TEXT : Ui.SUB, on);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(Ui.dp(this, 40));
        if (on) {
            b.setBackground(Ui.round(this, Ui.CARD_ON, 0, 20));
        }
        b.setContentDescription(label + ", " + count + (on ? ", selected" : ""));
        b.setOnClickListener(v -> {
            tab = which;
            fill();
        });
        return b;
    }

    /** One campaign: name and state, where and when, progress, the next post, and what it brought. */
    private View card(final Campaign c, boolean planning, Results results, SocialAccounts accounts, int leads, long now) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.SURFACE, 0, 20));
        int p = Ui.dp(this, 16);
        card.setPadding(p, Ui.dp(this, 14), p, Ui.dp(this, 14));
        String state = c.deletedAt > 0 ? "Deleted" : CampaignBoard.state(c, planning, now);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.text(this, c.name.isEmpty() ? "Campaign" : c.name, 16, Ui.TEXT, true);
        name.setMaxLines(2);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(stateChip(state), marginStart(8));
        if (c.deletedAt == 0) {
            // its chat, one tap; the card itself opens its page (posts, results, settings)
            android.widget.ImageView talk = Ui.icon(this, ai.ibiko.R.drawable.ic_mode_chat, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
            int tpd = Ui.dp(this, 10);
            talk.setPadding(tpd, tpd, tpd, tpd);
            talk.setContentDescription("Chat about " + (c.name.isEmpty() ? "this campaign" : c.name));
            talk.setOnClickListener(v -> open(c, planning));
            Ui.press(talk);
            top.addView(talk, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        }
        // its menu: open its page, pause or resume, delete
        android.widget.ImageView more = Ui.icon(this, ai.ibiko.R.drawable.ic_more_vert, Ui.SUB, ai.ibiko.IconSize.STANDARD);
        int mp = Ui.dp(this, 10);
        more.setPadding(mp, mp, mp, mp);
        more.setContentDescription("More for " + (c.name.isEmpty() ? "this campaign" : c.name));
        more.setOnClickListener(v -> CampaignMenu.show(this, c, this::fill));
        Ui.press(more);
        top.addView(more, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        card.addView(top);
        DateFormat day = DateFormat.getDateInstance(DateFormat.MEDIUM), time = DateFormat.getTimeInstance(DateFormat.SHORT);
        long[] span = CampaignBoard.span(c);
        String where = String.join(", ", CampaignBoard.networks(c));
        String when = span[0] == 0 ? c.days + (c.days == 1 ? " day" : " days")
                : day.format(new java.util.Date(span[0])) + " – " + day.format(new java.util.Date(span[1]));
        card.addView(Ui.text(this, (where.isEmpty() ? "" : where + " · ") + when, 13, Ui.SUB, false), Ui.wide(this, 4));
        // what its posts are made as; a tap to change it while posts are still to go
        TextView format = Ui.text(this, c.format(), 12, Ui.ACCENT, true);
        format.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        format.setBackground(Ui.round(this, Ui.PILL, 0, 12));
        format.setTag("format_" + c.id);
        format.setContentDescription("Posts made as " + c.format() + (c.deletedAt == 0 && c.status != Campaign.Status.DONE ? ". Tap to change." : ""));
        if (c.deletedAt == 0 && c.status != Campaign.Status.DONE) {
            format.setOnClickListener(v -> CampaignMenu.chooseFormat(this, c, this::fill));
            Ui.press(format);
        }
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-2, -2);
        fp.topMargin = Ui.dp(this, 8);
        card.addView(format, fp);
        String planLine = CampaignDraft.planning(c.id);
        if (planning) {
            card.addView(Ui.text(this, planLine == null ? "Planning" : planLine, 14, Ui.TEXT, false), Ui.wide(this, 10));
            ProgressBar spin = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            spin.setIndeterminate(true);
            card.addView(spin, Ui.wide(this, 6));
        } else if (!c.items.isEmpty()) {
            int posted = CampaignBoard.posted(c), failed = CampaignBoard.failed(c);
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(c.items.size());
            bar.setProgress(posted);
            bar.setSecondaryProgress(posted + failed);
            bar.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
            bar.setContentDescription(posted + " of " + c.items.size() + " posted");
            card.addView(bar, Ui.wide(this, 10));
            card.addView(Ui.text(this, posted + " of " + c.items.size() + " posted" + (failed > 0 ? " · " + failed + " didn't go out" : ""),
                    13, Ui.SUB, false), Ui.wide(this, 2));
            Campaign.Item next = CampaignBoard.next(c);
            if (next != null && c.status != Campaign.Status.DRAFT) {
                SocialAccounts.Account a = accounts.get(next.account);
                String from = next.handoff || a == null ? CampaignRunner.shown(next.network) : a.label + " (" + a.platform.shown + ")";
                card.addView(Ui.text(this, "Next: " + day.format(new java.util.Date(next.at)) + ", " + time.format(new java.util.Date(next.at))
                        + " on " + from, 14, Ui.TEXT, false), Ui.wide(this, 8));
                String why = CampaignBoard.waitingWhy(c);
                if (why != null) {
                    card.addView(Ui.text(this, "Held back: " + why, 13, Ui.AMBER, false), Ui.wide(this, 4));
                }
            }
            int reactions = 0, talk = 0;
            for (Campaign.Item it : c.items) {
                Results.Count n = results.of(it.id);
                reactions += n.reactions;
                talk += n.talk;
            }
            if (posted > 0 || leads > 0) {
                card.addView(Ui.text(this, reactions + (reactions == 1 ? " reaction" : " reactions") + " · " + talk
                        + (talk == 1 ? " comment or share" : " comments or shares") + " · " + leads + (leads == 1 ? " lead" : " leads"),
                        13, Ui.SUB, false), Ui.wide(this, 4));
            }
            if (c.status == Campaign.Status.DRAFT) {
                card.addView(Ui.text(this, "Tap to review the plan and approve it", 14, Ui.ACCENT, false), Ui.wide(this, 8));
            }
        }
        card.setContentDescription(c.name + ", " + state);
        Ui.press(card);
        card.setOnClickListener(v -> startActivity(new Intent(this, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, c.id)));
        card.setOnLongClickListener(v -> {
            CampaignMenu.show(this, c, this::fill);
            return true;
        });
        return card;
    }

    private View stateChip(String state) {
        int color = "Running".equals(state) ? Ui.GREEN : "Paused".equals(state) || "Planning stopped".equals(state) ? Ui.AMBER
                : "Done".equals(state) ? Ui.SUB : Ui.ACCENT;
        TextView t = Ui.text(this, state, 12, color, true);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        t.setBackground(Ui.round(this, Ui.PILL, 0, 12));
        return t;
    }

    /** The week in one picture (posts, views, reactions, leads, best post and time), drawn, then shown to keep or send. */
    private void weeklyReport() {
        android.widget.Toast.makeText(this, "Getting your weekly report ready to send\u2026", android.widget.Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        ai.ibiko.Background.job(() -> {
            java.util.List<Campaign> all = new java.util.ArrayList<Campaign>(CampaignRunner.store(app).all());
            all.addAll(CampaignRunner.archive(app).all());
            ai.ibiko.social.campaign.WeeklyReport.Week w = ai.ibiko.social.campaign.WeeklyReport.of(all, LeadSender.store(app).all(),
                    CampaignRunner.results(app), System.currentTimeMillis(), java.util.TimeZone.getDefault());
            // the business that posted this week, archived campaigns included: never just the last one in the file
            String business = ai.ibiko.social.campaign.WeeklyReport.business(all, System.currentTimeMillis());
            java.io.File out = new java.io.File(new java.io.File(app.getFilesDir(), "reports"), "week-"
                    + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date()) + ".jpg");
            out.getParentFile().mkdirs();
            String b = business.length() > 40 ? business.substring(0, 40) : business;
            final java.io.File made = ai.ibiko.social.campaign.CampaignImage.drawn(app, ai.ibiko.social.campaign.WeeklyReport.html(w, b,
                    java.util.TimeZone.getDefault()), out, ai.ibiko.social.campaign.WeeklyReport.WIDTH, ai.ibiko.social.campaign.WeeklyReport.HEIGHT).file;
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                if (made == null) {
                    android.widget.Toast.makeText(this, "The report couldn't be drawn. Try again?", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                // the report is on the page itself; the picture is only for sending
                android.net.Uri uri = ai.ibiko.main.Shareable.uri(this, made);
                Intent send = new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(send, "Send your weekly report"));
            });
        }, "ibiko-weekly-report").start();
    }

    /** The posts that did best across every campaign, each to post again or to remake in its campaign's chat. */
    private void bestPosts() {
        final List<ai.ibiko.social.campaign.BestPosts.Pick> top = ai.ibiko.social.campaign.BestPosts.top(
                CampaignRunner.store(this).all(), CampaignRunner.results(this), 10);
        if (top.isEmpty()) {
            new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Best posts")
                    .setMessage("No results yet. Once posts are out and people react, the best ones show here to use again.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] rows = new String[top.size()];
        for (int i = 0; i < rows.length; i++) {
            ai.ibiko.social.campaign.BestPosts.Pick p = top.get(i);
            rows[i] = "\u201c" + CampaignRunner.firstWords(p.item.text, 10) + "\u2026\u201d\n" + CampaignRunner.shown(p.item.network)
                    + " \u00B7 " + p.shown() + " \u00B7 " + (p.campaign.name.isEmpty() ? "Campaign" : p.campaign.name);
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Best posts")
                .setItems(rows, (d, which) -> useAgain(top.get(which)))
                .setNegativeButton("Close", null)
                .show();
    }

    private void useAgain(final ai.ibiko.social.campaign.BestPosts.Pick p) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Use this post again")
                .setMessage(CampaignRunner.firstWords(p.item.text, 40))
                .setPositiveButton("Post it again", (d, w) -> {
                    Campaign c = CampaignRunner.store(this).get(p.campaign.id);
                    Campaign.Item src = null;
                    for (Campaign.Item it : c == null ? java.util.Collections.<Campaign.Item>emptyList() : c.items) {
                        src = it.id.equals(p.item.id) ? it : src;
                    }
                    if (c == null || src == null) {
                        android.widget.Toast.makeText(this, "That campaign is gone.", android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Campaign.Item n = ai.ibiko.social.campaign.BestPosts.postAgain(c, src, System.currentTimeMillis(),
                            java.util.TimeZone.getDefault());
                    try {
                        CampaignRunner.store(this).put(c);
                    } catch (java.io.IOException e) {
                        android.widget.Toast.makeText(this, "It couldn't be saved. Try again.", android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    CampaignRunner.arm(this, 0);
                    android.widget.Toast.makeText(this, "It goes out again " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM,
                            DateFormat.SHORT).format(new java.util.Date(n.at)) + ".", android.widget.Toast.LENGTH_LONG).show();
                    fill();
                })
                .setNeutralButton("Make a new version", (d, w) -> startActivity(ai.ibiko.CampaignRoom.intent(this, p.campaign.id)
                        .putExtra(ai.ibiko.CampaignRoom.COMPOSE, ai.ibiko.social.campaign.BestPosts.newVersion(p))))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** A campaign opens to its studio conversation (planning shows there as it goes). */
    private void open(final Campaign c, boolean planning) {
        startActivity(ai.ibiko.CampaignRoom.intent(this, c.id));
    }

    /** The wizard is the Create tab of the one shell, not a second copy of the app. */
    private void newCampaign() {
        startActivity(TabBar.intent(this, TabBar.CREATE));
    }
}
