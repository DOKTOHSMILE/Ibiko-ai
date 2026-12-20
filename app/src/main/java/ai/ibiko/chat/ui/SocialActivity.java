package ai.ibiko.chat.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialLimits;
import ai.ibiko.social.SocialWeb;

/**
 * Social accounts, in three parts so the page is not one long scroll: the accounts (one card a network), campaigns and
 * leads, and how posts go out. One account on a network is in use at a time. A paused account offers Resume.
 */
public final class SocialActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        fill();
    }

    private LinearLayout body;
    private LinearLayout tabs;
    private SharedPreferences prefs;
    /** Which part of the screen is showing: accounts, campaigns or posting. */
    private String page = "accounts";
    private String drawn = "";
    /** The recent-activity list is three lines until this is opened. */
    private boolean showActivity;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        prefs = getSharedPreferences("ibiko", MODE_PRIVATE);
        // the frame (top bar, scroll, body) is res/layout/screen_social.xml; the cards are drawn into the body
        Screen s = Screen.of(this, ai.ibiko.R.layout.screen_social);
        LinearLayout root = s.column();
        body = s.body;
        tabs = s.find(ai.ibiko.R.id.page_tabs);
        int pad = Ui.dp(this, 16);
        s.title.setText(leadsOnly() ? "Leads" : "Social accounts");
        TabBar.attach(this, root, "");
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fill(); // back from signing in
        if (!focused && !leadsOnly() && "leads".equals(getIntent().getStringExtra(EXTRA_FOCUS)) && leadsCard != null) {
            focused = true;
            final android.view.View scroller = (android.view.View) body.getParent();
            body.post(() -> scroller.scrollTo(0, Math.max(0, leadsCard.getTop() - Ui.dp(this, 48))));
        }
    }

    /** Opened to show one part ({@code "leads"}): the screen scrolls there once. */
    static final String EXTRA_FOCUS = "focus";
    /** Opened as the Leads screen: only the leads (of one campaign, with {@link #EXTRA_CAMPAIGN}). */
    static final String EXTRA_LEADS = "leads_only", EXTRA_CAMPAIGN = "campaign";

    /** The Leads screen: everyone the campaigns found and pitched, with what each said, where, and what's next. */
    public static Intent leads(android.content.Context c, String campaignId) {
        return new Intent(c, SocialActivity.class).putExtra(EXTRA_LEADS, true).putExtra(EXTRA_CAMPAIGN, campaignId);
    }

    private boolean leadsOnly() {
        return getIntent().getBooleanExtra(EXTRA_LEADS, false);
    }

    /** A lead counts here: on the Leads screen of one campaign, only that campaign's. */
    private boolean mine(ai.ibiko.social.campaign.Lead l) {
        String only = getIntent().getStringExtra(EXTRA_CAMPAIGN);
        return only == null || only.isEmpty() || only.equals(l.campaign);
    }
    private android.view.View leadsCard;
    private boolean focused;

    /** A campaign is being planned: the list redraws every few seconds, so its progress shows. */
    private boolean planningNow;
    private final Runnable refresh = () -> {
        if (!isFinishing()) {
            fill();
        }
    };

    @Override
    protected void onPause() {
        super.onPause();
        body.removeCallbacks(refresh);
    }

    private void fill() {
        body.removeCallbacks(refresh);
        planningNow = false;
        if (!leadsOnly() && !focused && "leads".equals(getIntent().getStringExtra(EXTRA_FOCUS))) {
            page = "campaigns"; // opened from a lead: that part, not the account list
        }
        final android.view.View scroller = (android.view.View) body.getParent();
        final int place = scroller == null ? 0 : scroller.getScrollY();
        final boolean keepPlace = page.equals(drawn);
        drawn = page;
        if (scroller != null) {
            final int to = keepPlace ? place : 0;
            scroller.post(() -> scroller.setScrollY(to));
        }
        body.removeAllViews();
        if (leadsOnly()) {
            if (tabs != null) {
                tabs.setVisibility(android.view.View.GONE);
            }
            KeepOnline.card(this, body); // lead finding stays online while Ibiko is minimised
            leadsScreen();
            return;
        }
        segments();
        if ("campaigns".equals(page)) {
            campaigns();
        } else if ("posting".equals(page)) {
            posting();
        } else {
            accounts();
        }
        if (planningNow) {
            body.postDelayed(refresh, 3000); // the planning line moves on while this screen is open
        }
    }

    /** Accounts, Campaigns, Posting: one at a time, so the screen is not one long page. */
    private void segments() {
        if (tabs == null) {
            return;
        }
        tabs.setVisibility(android.view.View.VISIBLE);
        tabs.removeAllViews();
        String[][] choices = {{"Accounts", "accounts"}, {"Campaigns", "campaigns"}, {"Posting", "posting"}};
        for (int i = 0; i < choices.length; i++) {
            final String name = choices[i][0], id = choices[i][1];
            boolean on = id.equals(page);
            TextView pill = Ui.text(this, name, 14, on ? Ui.BG : Ui.TEXT, true);
            pill.setGravity(Gravity.CENTER);
            pill.setMaxLines(1);
            pill.setMinHeight(Ui.dp(this, 44));
            pill.setBackground(Ui.round(this, on ? Ui.TEXT : Ui.FIELD, 0, 22));
            pill.setContentDescription(name);
            pill.setOnClickListener(v -> {
                page = id;
                fill();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.rightMargin = Ui.dp(this, i == choices.length - 1 ? 0 : 8);
            tabs.addView(pill, lp);
        }
    }

    /** The accounts: one card a network, a short line of what was used today, the rest on the other tabs. */
    private void accounts() {
        TextView intro = Ui.text(this, "The checked account is the one Ibiko uses.", 15, Ui.SUB, false);
        intro.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 2));
        body.addView(intro);
        SocialAccounts accounts = SocialWeb.accounts(this);
        SocialLimits limits = SocialWeb.limits(this);
        long now = System.currentTimeMillis();
        for (final Platform p : Platform.values()) {
            List<SocialAccounts.Account> on = accounts.on(p);
            LinearLayout card = card();
            card.addView(networkHead(p));
            for (final SocialAccounts.Account a : on) {
                String paused = limits.pausedWhy(a.id, now);
                String state = usage(a, p, paused, limits, now);
                LinearLayout row = row(a.label, a.inUse, state, () -> remove(a), () -> rename(a));
                row.setContentDescription(a.label + ", " + p.shown + ". " + state);
                if (!a.inUse) {
                    Ui.press(row); // only a row that switches the account looks tappable
                }
                row.setOnClickListener(v -> {
                    if (!a.inUse) {
                        boolean ok = SocialWeb.switchTo(this, a.id);
                        android.widget.Toast.makeText(this, ok ? "Using " + a.label + " on " + p.shown
                                : "That sign-in wasn't kept; sign in again with Add account.", android.widget.Toast.LENGTH_SHORT).show();
                        fill();
                    }
                });
                card.addView(row);
                if (a.inUse && a.signedIn && paused == null) {
                    card.addView(actions(p, a));
                }
                if (paused != null) {
                    TextView resume = Ui.text(this, "Resume " + a.label, 15, Ui.ACCENT, false);
                    resume.setGravity(Gravity.CENTER_VERTICAL);
                    resume.setMinHeight(Ui.dp(this, 48));
                    Ui.press(resume);
                    resume.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this)
                            .setMessage("Open " + p.shown + " in your browser or its app first and clear the warning or check."
                                    + " Resume " + a.label + " now?")
                            .setPositiveButton("Resume", (d, w) -> {
                                limits.resume(a.id);
                                SocialWeb.keepLimits(this);
                                fill();
                            })
                            .setNegativeButton("Not yet", null)
                            .show());
                    card.addView(resume);
                }
            }
            card.addView(signIn(p, on.isEmpty() ? "Sign in to " + p.shown : "Add account"));
        }
    }

    /** A short line under the name. The full cap is on Posting, not repeated on every account. */
    private String usage(SocialAccounts.Account a, Platform p, String paused, SocialLimits limits, long now) {
        if (paused != null) {
            String why = paused.length() > 72 ? paused.substring(0, 72) + "\u2026" : paused;
            return "Paused \u00B7 " + why;
        }
        if (!a.signedIn) {
            return "Signed out \u00B7 tap Add account";
        }
        StringBuilder s = new StringBuilder(a.inUse ? "In use" : "Tap to use");
        s.append(" \u00B7 ").append(limits.used(a.id, SocialLimits.Kind.READ, now)).append(" reads today");
        if (ai.ibiko.social.SocialPoster.direct(p == Platform.X ? "x" : p == Platform.FACEBOOK ? "facebook" : "") != null) {
            s.append(" \u00B7 ").append(limits.used(a.id, SocialLimits.Kind.POST, now)).append(" posts");
        }
        return s.toString();
    }

    private LinearLayout networkHead(Platform p) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 2));
        ImageView i = new ImageView(this);
        i.setImageResource(icon(p));
        i.setColorFilter(Ui.ACCENT);
        int box = Ui.dp(this, ai.ibiko.IconSize.STANDARD);
        head.addView(i, new LinearLayout.LayoutParams(box, box));
        TextView t = Ui.text(this, p.shown, 17, Ui.TEXT, true);
        t.setPadding(Ui.dp(this, 12), 0, 0, 0);
        head.addView(t);
        return head;
    }

    private TextView signIn(final Platform p, String label) {
        TextView add = Ui.text(this, label, 15, Ui.ACCENT, false);
        add.setGravity(Gravity.CENTER_VERTICAL);
        add.setMinHeight(Ui.dp(this, 48));
        add.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        Ui.press(add);
        add.setOnClickListener(v -> startActivity(new Intent(this, SocialLoginActivity.class)
                .putExtra(SocialLoginActivity.EXTRA_PLATFORM, p.name())));
        return add;
    }

    /** A card with room inside it, and a gap before the next one. */
    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 8));
        body.addView(card, Ui.wide(this, 12));
        return card;
    }

    /** How posts go out, what is scheduled, and the pace. One screen, not a wall of notes. */
    private void posting() {
        SocialLimits limits = SocialWeb.limits(this);
        LinearLayout posting = section("How posts go out", ai.ibiko.R.drawable.ic_send);
        posting.addView(toggle("Post directly from your account", "Ibiko presses Post. Off: the app opens and you press it.",
                "social_direct", true), Ui.wide(this, 4));
        posting.addView(toggle("Auto-post on your behalf", "What you ask for goes out without a second yes.",
                "social_auto", false), Ui.wide(this, 4));
        posting.addView(toggle("Three versions to pick from", "You choose from three ways of writing the post.",
                "post_versions", true), Ui.wide(this, 4));

        LinearLayout when = section("Scheduled", ai.ibiko.R.drawable.ic_calendar);
        java.util.List<ai.ibiko.social.PostPlan> plans = ai.ibiko.social.PostAlarm.plans(this);
        java.util.Collections.sort(plans, (x, y) -> Long.compare(x.at, y.at));
        java.text.DateFormat df = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
        when.addView(Ui.text(this, plans.isEmpty() ? "Nothing scheduled."
                : plans.size() + (plans.size() == 1 ? " post" : " posts") + " \u00B7 tap one to cancel it", 14, Ui.SUB, false),
                Ui.wide(this, 8));
        for (final ai.ibiko.social.PostPlan plan : plans) {
            LinearLayout r = iconRow(ai.ibiko.R.drawable.ic_calendar, df.format(new java.util.Date(plan.at)) + " \u00B7 " + plan.network
                    + " \u00B7 " + plan.repeatWords(), plan.text);
            r.setMinimumHeight(Ui.dp(this, 56));
            Ui.press(r);
            r.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setMessage("Cancel this scheduled post?\n\n" + plan.text)
                    .setPositiveButton("Cancel it", (d, w) -> {
                        ai.ibiko.social.PostAlarm.cancel(this, plan.id);
                        fill();
                    })
                    .setNegativeButton("Keep", null)
                    .show());
            when.addView(r);
        }

        java.util.List<String> done = new java.util.ArrayList<String>();
        for (String line : ai.ibiko.act.ActionLog.read(getFilesDir())) {
            String[] f = line.split("\t", -1);
            if (f.length >= 6 && f[1].matches("post|comment|share|schedule|pause|sign-out") && done.size() < 8) {
                done.add(line);
            }
        }
        LinearLayout recent = section("Recent", ai.ibiko.R.drawable.ic_history);
        recent.addView(Ui.text(this, done.isEmpty() ? "Nothing posted from Ibiko yet." : "The latest things Ibiko did with your accounts.",
                14, Ui.SUB, false), Ui.wide(this, 8));
        int shown = showActivity ? done.size() : Math.min(3, done.size());
        for (int i = 0; i < shown; i++) {
            String[] f = done.get(i).split("\t", -1);
            String detail = f[5];
            boolean noise = detail.contains("buttons:") || detail.contains("composer") || detail.length() > 90;
            recent.addView(iconRow(ai.ibiko.R.drawable.ic_history, f[0] + " \u00B7 " + f[2] + " \u00B7 " + f[4], noise ? "" : detail));
        }
        if (!showActivity && done.size() > 3) {
            TextView more = Ui.text(this, "Show " + (done.size() - 3) + " earlier", 15, Ui.ACCENT, false);
            more.setGravity(Gravity.CENTER_VERTICAL);
            more.setMinHeight(Ui.dp(this, 48));
            Ui.press(more);
            more.setOnClickListener(v -> {
                showActivity = true;
                fill();
            });
            recent.addView(more);
        }

        LinearLayout safe = section("Pace and limits", ai.ibiko.R.drawable.ic_key);
        LinearLayout pace = new LinearLayout(this);
        pace.setPadding(0, Ui.dp(this, 8), 0, 0);
        for (final String[] c : new String[][]{{"Careful", "careful"}, {"Normal", "normal"}}) {
            boolean picked = c[1].equals(prefs.getString("social_pace", "normal"));
            TextView pill = Ui.text(this, c[0], 14, picked ? Ui.BG : Ui.TEXT, picked);
            pill.setBackground(Ui.round(this, picked ? Ui.TEXT : Ui.FIELD, 0, 16));
            pill.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
            pill.setGravity(Gravity.CENTER);
            pill.setMinHeight(Ui.dp(this, 44));
            pill.setSelected(picked);
            pill.setContentDescription(c[0] + " pace" + (picked ? ", selected" : ""));
            pill.setOnClickListener(v -> {
                prefs.edit().putString("social_pace", c[1]).apply();
                SocialWeb.limits(this);
                fill();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            pace.addView(pill, lp);
        }
        safe.addView(pace);
        safe.addView(Ui.text(this, "Careful is half of Normal. A warning pauses that account until you resume it.",
                14, Ui.SUB, false), Ui.wide(this, 10));
        safe.addView(Ui.text(this, "A day: Facebook " + limits.cap(Platform.FACEBOOK, SocialLimits.Kind.POST, true) + " posts and "
                + limits.cap(Platform.FACEBOOK, SocialLimits.Kind.COMMENT, true) + " comments. X "
                + limits.cap(Platform.X, SocialLimits.Kind.POST, true) + " posts and "
                + limits.cap(Platform.X, SocialLimits.Kind.COMMENT, true) + " comments. Ibiko never tags people you didn't name.",
                14, Ui.SUB, false), Ui.wide(this, 6));
        safe.addView(toggle("Look at what people post in fact checks", "Fact checks may read posts. Posts are claims, not proof.",
                "social_factcheck", true), Ui.wide(this, 8));
    }

    /**
     * Campaigns: with the switch on, a brief becomes a whole plan (the brain builds it in the chat, you approve it), and
     * the approved plan runs by itself from the accounts chosen.
     */
    private void campaigns() {
        LinearLayout card = section("Campaigns", ai.ibiko.R.drawable.ic_calendar);
        card.addView(toggle("Run campaigns", "A short brief becomes a plan you approve once. Then it posts itself.",
                "social_campaigns", false), Ui.wide(this, 4));
        if (!prefs.getBoolean("social_campaigns", false)) {
            return;
        }
        int running = 0, upcoming = 0, past = 0;
        long now = System.currentTimeMillis();
        for (ai.ibiko.social.campaign.Campaign c : ai.ibiko.social.campaign.CampaignRunner.store(this).all()) {
            boolean planning = ai.ibiko.social.campaign.CampaignDraft.planning(c.id) != null;
            planningNow |= planning;
            switch (ai.ibiko.social.campaign.CampaignBoard.bucket(c, planning, now)) {
                case RUNNING:
                    running++;
                    break;
                case UPCOMING:
                    upcoming++;
                    break;
                default:
                    past++;
            }
        }
        LinearLayout open = iconRow(ai.ibiko.R.drawable.ic_calendar, "Open the campaigns dashboard",
                running + " running · " + upcoming + " coming up · " + past + " past");
        open.setMinimumHeight(Ui.dp(this, 56));
        Ui.press(open);
        open.setOnClickListener(v -> startActivity(new Intent(this, CampaignsActivity.class)));
        card.addView(open);
        TextView add = Ui.text(this, "New campaign", 15, Ui.ACCENT, false);
        add.setGravity(Gravity.CENTER_VERTICAL);
        add.setMinHeight(Ui.dp(this, 48));
        Ui.press(add);
        add.setOnClickListener(v -> newCampaign());
        card.addView(add);
        int products = ai.ibiko.social.campaign.CampaignRunner.catalog(this).all().size();
        LinearLayout catalog = iconRow(ai.ibiko.R.drawable.ic_image, "Products",
                products == 0 ? "Photos and prices campaigns can show"
                        : products + (products == 1 ? " product" : " products"));
        catalog.setMinimumHeight(Ui.dp(this, 52));
        Ui.press(catalog);
        catalog.setOnClickListener(v -> startActivity(new Intent(this, CatalogActivity.class)));
        card.addView(catalog);
        leads();
    }

    /** The Leads screen: totals at the top, then those waiting, those pitched, and the ones already handled. */
    private void leadsScreen() {
        java.util.List<ai.ibiko.social.campaign.Lead> all = new java.util.ArrayList<ai.ibiko.social.campaign.Lead>();
        for (ai.ibiko.social.campaign.Lead l : ai.ibiko.social.campaign.LeadSender.store(this).all()) {
            if (mine(l)) {
                all.add(l);
            }
        }
        int[] n = ai.ibiko.social.campaign.LeadSender.tally(all, System.currentTimeMillis());
        LinearLayout tiles = new LinearLayout(this);
        String[][] t = {{String.valueOf(n[0]), "waiting"}, {String.valueOf(n[1]), "pitched"}, {String.valueOf(n[2]), "talking"},
                {String.valueOf(n[3]), "bought"}};
        for (int i = 0; i < t.length; i++) {
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(Ui.round(this, Ui.SURFACE, 0, 14));
            int p = Ui.dp(this, 10);
            tile.setPadding(p, p, p, p);
            tile.addView(Ui.text(this, t[i][0], 20, Ui.TEXT, true));
            tile.addView(Ui.text(this, t[i][1], 12, Ui.SUB, false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMarginStart(i == 0 ? 0 : Ui.dp(this, 8));
            tiles.addView(tile, lp);
        }
        body.addView(tiles, Ui.wide(this, 8));
        if (n[4] > 0) {
            body.addView(Ui.text(this, n[4] + (n[4] == 1 ? " person is" : " people are") + " due a follow-up.", 14, Ui.ACCENT, true),
                    Ui.wide(this, 10));
        }
        leads();
        handled(all);
    }

    /** Leads already handled (dismissed, or a send that failed), the latest first, so nothing found is lost. */
    private void handled(java.util.List<ai.ibiko.social.campaign.Lead> all) {
        java.util.List<ai.ibiko.social.campaign.Lead> done = new java.util.ArrayList<ai.ibiko.social.campaign.Lead>();
        for (ai.ibiko.social.campaign.Lead l : all) {
            if (l.state == ai.ibiko.social.campaign.Lead.State.DISMISSED || l.state == ai.ibiko.social.campaign.Lead.State.FAILED) {
                done.add(l);
            }
        }
        if (done.isEmpty()) {
            return;
        }
        done.sort((x, y) -> Long.compare(y.at, x.at));
        LinearLayout card = section("Handled", ai.ibiko.R.drawable.ic_people);
        for (int i = 0; i < done.size() && i < 30; i++) {
            final ai.ibiko.social.campaign.Lead l = done.get(i);
            LinearLayout r = iconRow(l.network.equals("x") ? ai.ibiko.R.drawable.ic_net_x : ai.ibiko.R.drawable.ic_net_facebook,
                    (l.state == ai.ibiko.social.campaign.Lead.State.FAILED ? "Didn't send" + (l.result.isEmpty() ? "" : " · " + l.result)
                            : "Dismissed") + " · " + Math.round(l.fit * 100) + "% fit",
                    l.snippet.length() > 120 ? l.snippet.substring(0, 120) + "…" : l.snippet);
            r.setMinimumHeight(Ui.dp(this, 52));
            Ui.press(r);
            r.setOnClickListener(v -> lead(l));
            card.addView(r);
        }
    }

    /** People the campaigns found who may need the offer, each with the reply drafted for them: Send, Edit, Dismiss. */
    private void leads() {
        LinearLayout card = section("Leads", ai.ibiko.R.drawable.ic_people);
        leadsCard = card;
        java.util.List<ai.ibiko.social.campaign.Lead> waiting = new java.util.ArrayList<ai.ibiko.social.campaign.Lead>();
        int sent = 0;
        long now = System.currentTimeMillis();
        java.util.Map<String, Integer> range = new java.util.HashMap<String, Integer>();
        for (ai.ibiko.social.campaign.Campaign c : ai.ibiko.social.campaign.CampaignRunner.store(this).all()) {
            range.put(c.id, c.leadDays);
        }
        dateRange(card, range);
        for (ai.ibiko.social.campaign.Lead l : ai.ibiko.social.campaign.LeadSender.store(this).all()) {
            if (!mine(l)) {
                continue;
            }
            Integer days = range.get(l.campaign);
            if (l.state == ai.ibiko.social.campaign.Lead.State.NEW && l.kind == ai.ibiko.social.campaign.Lead.Kind.LEAD
                    && l.posted > 0 && !ai.ibiko.social.campaign.PostAge.inRange(l.posted, false, days == null ? 0 : days, now)) {
                continue; // found before the range was narrowed: too old now
            }
            if (l.state == ai.ibiko.social.campaign.Lead.State.NEW) {
                waiting.add(l); // people who may need the offer, and replies to comments waiting for a tap
            } else if (l.state == ai.ibiko.social.campaign.Lead.State.SENT) {
                sent++;
            }
        }
        // replies to people who spoke to the business first (they are waiting for an answer), then leads by fit
        waiting.sort((x, y) -> x.kind != y.kind ? (x.kind == ai.ibiko.social.campaign.Lead.Kind.REPLY ? -1 : 1)
                : Double.compare(y.fit, x.fit));
        card.addView(Ui.text(this, waiting.isEmpty() ? "No leads yet. A running campaign looks for people who need your offer."
                + (sent > 0 ? " Sent so far: " + sent + "." : "")
                : waiting.size() + " waiting, best fit first" + (sent > 0 ? " \u00B7 " + sent + " sent" : ""), 14, Ui.SUB, false), Ui.wide(this, 8));
        followUps(card);
        for (int i = 0; i < waiting.size() && i < 30; i++) {
            final ai.ibiko.social.campaign.Lead l = waiting.get(i);
            boolean reply = l.kind == ai.ibiko.social.campaign.Lead.Kind.REPLY;
            LinearLayout r = iconRow(l.network.equals("x") ? ai.ibiko.R.drawable.ic_net_x : ai.ibiko.R.drawable.ic_net_facebook,
                    reply ? "Reply waiting · " + (l.topic.isEmpty() ? "a comment" : l.topic) + " · tap to read and send"
                            : Math.round(l.fit * 100) + "% fit · " + (l.posted > 0 ? "posted "
                            + ai.ibiko.social.campaign.PostAge.shown(l.posted, now) + " · " : "")
                            + (l.why.isEmpty() ? "may need your offer" : l.why),
                    l.snippet.length() > 140 ? l.snippet.substring(0, 140) + "…" : l.snippet);
            r.setMinimumHeight(Ui.dp(this, 52));
            Ui.press(r);
            r.setOnClickListener(v -> lead(l));
            card.addView(r);
        }
    }

    /** People pitched, where each stands (Contacted, Talking, Bought…), those due a follow-up first. */
    private void followUps(LinearLayout card) {
        final long now = System.currentTimeMillis();
        java.util.List<ai.ibiko.social.campaign.Lead> pitched = new java.util.ArrayList<ai.ibiko.social.campaign.Lead>();
        int bought = 0;
        for (ai.ibiko.social.campaign.Lead l : ai.ibiko.social.campaign.LeadSender.store(this).all()) {
            if (mine(l) && l.kind == ai.ibiko.social.campaign.Lead.Kind.LEAD && l.state == ai.ibiko.social.campaign.Lead.State.SENT) {
                pitched.add(l);
                bought += l.stage == ai.ibiko.social.campaign.Lead.Stage.BOUGHT ? 1 : 0;
            }
        }
        if (pitched.isEmpty()) {
            return;
        }
        pitched.sort((x, y) -> {
            int dx = x.dueFollowUp(now) ? 0 : open(x) ? 1 : 2, dy = y.dueFollowUp(now) ? 0 : open(y) ? 1 : 2;
            return dx != dy ? Integer.compare(dx, dy) : Long.compare(y.sentAt, x.sentAt);
        });
        int due = 0;
        for (ai.ibiko.social.campaign.Lead l : pitched) {
            due += l.dueFollowUp(now) ? 1 : 0;
        }
        card.addView(Ui.text(this, "Pitched: " + pitched.size() + (bought > 0 ? " · " + bought + " bought" : "")
                + (due > 0 ? " · " + due + " due a follow-up" : "") + ". Tap one to mark how it went.", 13, Ui.SUB, false), Ui.wide(this, 8));
        for (int i = 0; i < pitched.size() && i < 15; i++) {
            final ai.ibiko.social.campaign.Lead l = pitched.get(i);
            String head = (l.dueFollowUp(now) ? "Follow up · " : "") + l.stageShown()
                    + (l.note.isEmpty() ? "" : " · " + l.note);
            LinearLayout r = iconRow(l.network.equals("x") ? ai.ibiko.R.drawable.ic_net_x : ai.ibiko.R.drawable.ic_net_facebook,
                    head, l.snippet.length() > 120 ? l.snippet.substring(0, 120) + "…" : l.snippet);
            r.setMinimumHeight(Ui.dp(this, 52));
            Ui.press(r);
            r.setOnClickListener(v -> stage(l));
            card.addView(r);
        }
    }

    private static boolean open(ai.ibiko.social.campaign.Lead l) {
        return l.stage == ai.ibiko.social.campaign.Lead.Stage.CONTACTED || l.stage == ai.ibiko.social.campaign.Lead.Stage.TALKING;
    }

    /** How it went with someone pitched: a stage, a note, or their post to follow up on. */
    private void stage(final ai.ibiko.social.campaign.Lead l) {
        final String[] labels = {"They replied: talking", "They bought", "Not interested", "Still waiting: remind me in 2 days",
                "Add a note", "Open their post to follow up"};
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(l.stageShown())
                .setItems(labels, (d, which) -> {
                    long now = System.currentTimeMillis();
                    switch (which) {
                        case 0:
                            l.moveTo(ai.ibiko.social.campaign.Lead.Stage.TALKING, now);
                            break;
                        case 1:
                            l.moveTo(ai.ibiko.social.campaign.Lead.Stage.BOUGHT, now);
                            break;
                        case 2:
                            l.moveTo(ai.ibiko.social.campaign.Lead.Stage.NOT_INTERESTED, now);
                            break;
                        case 3:
                            l.moveTo(l.stage, now);
                            l.remindedAt = 0;
                            break;
                        case 4:
                            note(l);
                            return;
                        default:
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(l.url)));
                            } catch (RuntimeException ignored) {
                                // no browser
                            }
                            return;
                    }
                    keepLead(l);
                })
                .show();
    }

    private void note(final ai.ibiko.social.campaign.Lead l) {
        final android.widget.EditText box = Ui.field(this, "E.g. asked for the price in blue", l.note, false, true);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        box.setMinLines(3);
        LinearLayout wrap = new LinearLayout(this);
        int p = Ui.dp(this, 20);
        wrap.setPadding(p, Ui.dp(this, 8), p, 0);
        wrap.addView(box, new LinearLayout.LayoutParams(-1, -2));
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Note")
                .setView(wrap)
                .setPositiveButton("Save", (d, w) -> {
                    String t = box.getText().toString().replaceAll("\\s+", " ").trim();
                    l.note = t.length() > 120 ? t.substring(0, 120) : t;
                    keepLead(l);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void keepLead(ai.ibiko.social.campaign.Lead l) {
        try {
            ai.ibiko.social.campaign.LeadSender.store(this).put(l);
        } catch (java.io.IOException ignored) {
            // shown as it was
        }
        fill();
    }

    /** One lead: the post, the reply drafted for it (edit it here), and Send, Dismiss or Open the post. */
    private void lead(final ai.ibiko.social.campaign.Lead l) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        box.addView(Ui.text(this, "Their post" + (l.mood.isEmpty() ? "" : " \u00B7 " + l.mood
                + ("negative".equals(l.mood) ? ": a complaint or upset, answer with care" : "")), 13,
                "negative".equals(l.mood) ? Ui.AMBER : Ui.SUB, false));
        box.addView(Ui.text(this, l.snippet, 14, Ui.TEXT, false), Ui.wide(this, 4));
        box.addView(Ui.text(this, "Your reply, under their post", 13, Ui.SUB, false), Ui.wide(this, 14));
        final android.widget.EditText reply = Ui.field(this, "Reply", l.reply, false, true);
        reply.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        reply.setMinLines(4);
        reply.setMaxLines(10);
        box.addView(reply, Ui.wide(this, 4));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(Math.round(l.fit * 100) + "% fit" + (l.posted > 0 ? " · posted "
                        + ai.ibiko.social.campaign.PostAge.shown(l.posted, System.currentTimeMillis()) : ""))
                .setView(sv)
                .setPositiveButton("Send", (d, w) -> {
                    l.reply = reply.getText().toString().trim();
                    android.widget.Toast.makeText(this, "Sending…", android.widget.Toast.LENGTH_SHORT).show();
                    ai.ibiko.Background.job(() -> {
                        ai.ibiko.social.SocialPoster.Result r = ai.ibiko.social.campaign.LeadSender.send(getApplicationContext(), l);
                        runOnUiThread(() -> {
                            android.widget.Toast.makeText(this, r.said, android.widget.Toast.LENGTH_LONG).show();
                            if (!isFinishing()) {
                                fill();
                            }
                        });
                    }, "ibiko-lead-send").start();
                })
                .setNegativeButton("Dismiss", (d, w) -> {
                    l.state = ai.ibiko.social.campaign.Lead.State.DISMISSED;
                    try {
                        ai.ibiko.social.campaign.LeadSender.store(this).put(l);
                    } catch (java.io.IOException ignored) {
                        // shown again next time
                    }
                    fill();
                })
                .setNeutralButton("Open post", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(l.url)));
                    } catch (RuntimeException ignored) {
                        // no browser
                    }
                })
                .show();
    }

    /** The wizard collects the brief. The campaign is still planned by the brain, and nothing posts before approval. */
    private void newCampaign() {
        startActivity(new Intent(this, CampaignWizardActivity.class));
    }

    /** To the chat, nothing put in its message box (whatever was typed there stays). */
    private void backToChat() {
        if (getCallingActivity() != null) {
            setResult(RESULT_OK);
        } else {
            startActivity(new Intent(this, ai.ibiko.MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
    }

    /** A new name for the account ("Work", "Shop page"): how it shows here, in Connectors and in replies. */
    private void rename(final SocialAccounts.Account a) {
        final android.widget.EditText field = Ui.field(this, "Name", a.label, false, false);
        LinearLayout box = new LinearLayout(this);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        box.addView(field, new LinearLayout.LayoutParams(-1, -2));
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Rename " + a.platform.shown + " account")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    SocialWeb.accounts(this).rename(a.id, field.getText().toString());
                    fill();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void remove(final SocialAccounts.Account a) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage("Remove " + a.label + " (" + a.platform.shown + ") from Ibiko? Its sign-in on this device is deleted.")
                .setPositiveButton("Remove", (d, w) -> {
                    SocialWeb.remove(this, a.id);
                    ai.ibiko.act.ActionLog.add(getFilesDir(), "sign-out", a.platform.shown + " · " + a.label, "user", "removed", "");
                    fill();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** The network's icon (Ibiko's own line icons, not the networks' logos). */
    static int icon(Platform p) {
        switch (p) {
            case FACEBOOK:
                return ai.ibiko.R.drawable.ic_net_facebook;
            case X:
                return ai.ibiko.R.drawable.ic_net_x;
            case INSTAGRAM:
                return ai.ibiko.R.drawable.ic_net_instagram;
            case REDDIT:
                return ai.ibiko.R.drawable.ic_net_reddit;
            case TELEGRAM:
                return ai.ibiko.R.drawable.ic_net_telegram;
            case THREADS:
                return ai.ibiko.R.drawable.ic_net_threads;
            default:
                return ai.ibiko.R.drawable.ic_people;
        }
    }

    /** The standard actions for the account in use. They scroll sideways so a narrow phone doesn't crush them. */
    private android.view.View actions(final Platform p, final SocialAccounts.Account a) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        boolean posts = p == Platform.FACEBOOK || p == Platform.X;
        if (posts) {
            row.addView(chip(ai.ibiko.R.drawable.ic_edit, "Write a post", () -> ask("Write a " + p.shown + " post about ")));
        }
        row.addView(chip(ai.ibiko.R.drawable.ic_open, "Open", () -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(p.home)));
            } catch (RuntimeException ignored) {
                // no browser
            }
        }));
        if (p != Platform.TELEGRAM) {
            row.addView(chip(ai.ibiko.R.drawable.ic_search, "Trending", () -> ask("What's trending on " + p.shown + "?")));
        }
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        return scroll;
    }

    /** Back to the chat with words ready in the message box, for the user to finish and send. */
    private void ask(String words) {
        if (getCallingActivity() != null) {
            setResult(RESULT_OK, new Intent().putExtra("compose", words));
        } else {
            // opened from Tools or Connectors, not for a result: the words were dropped and the chips did nothing. They
            // wait for the chat, which is brought to the front (any screen above it closes)
            ShareActivity.offerText(words);
            startActivity(new Intent(this, ai.ibiko.MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
    }

    /** How old a post may be to become a lead: one choice for the campaign shown, or for every campaign. */
    private void dateRange(LinearLayout card, java.util.Map<String, Integer> range) {
        String only = getIntent().getStringExtra(EXTRA_CAMPAIGN);
        Integer cur = only == null || only.isEmpty() ? null : range.get(only);
        if (cur == null && !range.isEmpty()) {
            java.util.Set<Integer> all = new java.util.HashSet<Integer>(range.values());
            cur = all.size() == 1 ? all.iterator().next() : -1; // -1: the campaigns differ
        }
        if (cur == null) {
            return; // no campaign: nothing finds leads
        }
        card.addView(Ui.text(this, "Posts from the last", 14, Ui.SUB, false), Ui.wide(this, 8));
        android.widget.HorizontalScrollView sv = new android.widget.HorizontalScrollView(this);
        sv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        int[] days = {7, 30, 90, 365, 0};
        String[] names = {"7 days", "30 days", "90 days", "Year", "Any age"};
        for (int i = 0; i < days.length; i++) {
            final int d = days[i];
            row.addView(chip(ai.ibiko.R.drawable.ic_calendar, names[i], () -> {
                ai.ibiko.social.campaign.CampaignStore s = ai.ibiko.social.campaign.CampaignRunner.store(this);
                try {
                    for (ai.ibiko.social.campaign.Campaign c : s.all()) {
                        if (only == null || only.isEmpty() || only.equals(c.id)) {
                            c.leadDays = d;
                            s.put(c);
                        }
                    }
                } catch (java.io.IOException e) {
                    android.widget.Toast.makeText(this, "Couldn't save the range. Try again.", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                recreate();
            }));
        }
        sv.addView(row);
        card.addView(sv, Ui.wide(this, 8));
    }

    private android.view.View chip(int icon, String label, Runnable tap) {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(Ui.round(this, Ui.FIELD, 0, 16));
        c.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setColorFilter(Ui.ACCENT);
        c.addView(i, new LinearLayout.LayoutParams(Ui.dp(this, ai.ibiko.IconSize.INLINE), Ui.dp(this, ai.ibiko.IconSize.INLINE)));
        TextView t = Ui.text(this, label, 13, Ui.TEXT, false);
        t.setPadding(Ui.dp(this, 6), 0, 0, 0);
        c.addView(t);
        c.setMinimumHeight(Ui.dp(this, 44));
        c.setContentDescription(label);
        Ui.press(c);
        c.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 8);
        c.setLayoutParams(lp);
        return c;
    }

    /** A line with an icon, a title and a line under it. */
    private LinearLayout iconRow(int icon, String title, String under) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        r.setMinimumHeight(Ui.dp(this, 52));
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setColorFilter(Ui.ACCENT);
        r.addView(i, new LinearLayout.LayoutParams(Ui.dp(this, ai.ibiko.IconSize.STANDARD), Ui.dp(this, ai.ibiko.IconSize.STANDARD)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(this, 12), 0, 0, 0);
        words.addView(Ui.text(this, title, 15, Ui.TEXT, false));
        if (under != null && !under.isEmpty()) {
            TextView sub = Ui.text(this, under, 14, Ui.SUB, false);
            sub.setMaxLines(2);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(sub);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        return r;
    }

    private LinearLayout section(String name, int icon) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 2), Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 8));
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setColorFilter(Ui.ACCENT);
        head.addView(i, new LinearLayout.LayoutParams(Ui.dp(this, ai.ibiko.IconSize.STANDARD), Ui.dp(this, ai.ibiko.IconSize.STANDARD)));
        TextView t = Ui.text(this, name, 15, Ui.TEXT, true);
        t.setPadding(Ui.dp(this, 10), 0, 0, 0);
        head.addView(t);
        body.addView(head);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.SURFACE, 0, 20));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 10));
        body.addView(card, Ui.wide(this, 8));
        return card;
    }

    private LinearLayout row(String what, boolean inUse, String under, final Runnable remove, final Runnable rename) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(this, 64));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(0, Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        LinearLayout name = new LinearLayout(this);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.addView(Ui.text(this, what, 16, Ui.TEXT, false));
        if (inUse) {
            ImageView check = new ImageView(this); // the standard check mark: the account in use
            check.setImageResource(ai.ibiko.R.drawable.ic_check);
            check.setColorFilter(Ui.ACCENT);
            check.setContentDescription("In use");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, ai.ibiko.IconSize.INLINE), Ui.dp(this, ai.ibiko.IconSize.INLINE));
            lp.leftMargin = Ui.dp(this, 8);
            name.addView(check, lp);
        }
        words.addView(name);
        TextView sub = Ui.text(this, under, 14, Ui.SUB, false);
        sub.setMaxLines(2);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(sub);
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView edit = new ImageView(this);
        edit.setImageResource(ai.ibiko.R.drawable.ic_edit);
        edit.setColorFilter(Ui.ACCENT);
        int ep = Ui.dp(this, 12);
        edit.setPadding(ep, ep, ep, ep);
        edit.setContentDescription("Rename " + what);
        edit.setOnClickListener(v -> rename.run());
        Ui.press(edit);
        r.addView(edit, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        ImageView x = new ImageView(this);
        x.setImageResource(ai.ibiko.R.drawable.ic_close);
        x.setColorFilter(Ui.ACCENT);
        int p = Ui.dp(this, 12);
        x.setPadding(p, p, p, p);
        x.setContentDescription("Remove " + what);
        x.setOnClickListener(v -> remove.run());
        Ui.press(x);
        r.addView(x, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        return r;
    }

    private android.view.View toggle(String title, String about, final String key, boolean def) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        r.setMinimumHeight(Ui.dp(this, 64));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(0, 0, Ui.dp(this, 16), 0);
        words.addView(Ui.text(this, title, 16, Ui.TEXT, false));
        words.addView(Ui.text(this, about, 14, Ui.SUB, false), Ui.wide(this, 4));
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        final com.google.android.material.switchmaterial.SwitchMaterial sw = new com.google.android.material.switchmaterial.SwitchMaterial(this);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setContentDescription(title);
        sw.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.CORAL, Ui.FIELD}));
        sw.setOnCheckedChangeListener((b, on) -> {
            if (on && "social_auto".equals(key) && !prefs.getBoolean(key, false)) {
                // posting without a yes is a big step: a stray tap on the row turned it on unasked
                b.setChecked(false);
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Post without asking?")
                        .setMessage("Posts and comments you ask for will go out from your account at once, without showing"
                                + " them to you first. Still only what you ask for, within the daily limits.")
                        .setPositiveButton("Turn on", (d, w) -> {
                            prefs.edit().putBoolean(key, true).apply();
                            fill();
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                return;
            }
            prefs.edit().putBoolean(key, on).apply();
            if ("social_campaigns".equals(key)) {
                b.post(this::fill); // the campaigns list shows or hides with its switch
            }
        });
        r.addView(sw);
        r.setOnClickListener(v -> sw.toggle());
        Ui.press(r);
        return r;
    }
}
