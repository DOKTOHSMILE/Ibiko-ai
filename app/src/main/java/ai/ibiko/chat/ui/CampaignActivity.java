package ai.ibiko.chat.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.text.DateFormat;
import java.util.Calendar;

import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignBoard;
import ai.ibiko.social.campaign.CampaignDraft;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Results;

/**
 * One campaign: its state and dates, what to do with it (review, pause, resume, its chat, delete), how it is doing,
 * the brief it was made from, and every post by day with its time, account, state, responses and link. Tap a post
 * to see its picture, edit it, take it out, share it or try it again.
 */
public final class CampaignActivity extends AppCompatActivity {
    public static final String EXTRA_ID = "campaign";
    private LinearLayout body;
    private TextView title;
    private String id;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        id = getIntent().getStringExtra(EXTRA_ID);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        ImageView back = Ui.icon(this, ai.ibiko.R.drawable.ic_arrow_back, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        back.setContentDescription("Back to campaigns");
        int cp = Ui.dp(this, 12);
        back.setPadding(cp, cp, cp, cp);
        back.setOnClickListener(v -> finish());
        Ui.press(back);
        head.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        title = Ui.text(this, "Campaign", 19, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 48), 1));
        root.addView(head);
        ScrollView scroll = new ScrollView(this);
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

    private void fill() {
        body.removeAllViews();
        Campaign live = id == null ? null : CampaignRunner.store(this).get(id);
        // deleted with its history kept: shown from the archive, to read (and erase)
        final boolean gone = live == null;
        final Campaign c = live != null ? live : id == null ? null : CampaignRunner.archive(this).get(id);
        if (c == null) {
            finish(); // erased meanwhile
            return;
        }
        long now = System.currentTimeMillis();
        boolean planning = CampaignDraft.planning(c.id) != null;
        title.setText(c.name.isEmpty() ? "Campaign" : c.name);
        String state = CampaignBoard.state(c, planning, now);
        DateFormat day = DateFormat.getDateInstance(DateFormat.MEDIUM);
        long[] span = CampaignBoard.span(c);
        body.addView(Ui.text(this, state + (span[0] == 0 ? "" : " · " + day.format(new java.util.Date(span[0])) + " – "
                + day.format(new java.util.Date(span[1]))) + (CampaignBoard.networks(c).isEmpty() ? ""
                : " · " + String.join(", ", CampaignBoard.networks(c))), 14, Ui.SUB, false), Ui.wide(this, 2));

        if (gone) {
            body.addView(Ui.text(this, "Deleted on " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(new java.util.Date(c.deletedAt))
                    + ". Its history is kept: its posts, results, leads and chats.", 14, Ui.SUB, false), Ui.wide(this, 8));
            TextView erase = action("Erase its history", false, v -> CampaignMenu.confirmErase(this, c, this::finish));
            body.addView(erase, Ui.wide(this, 10));
        }
        // what can be done with it now
        LinearLayout acts = new LinearLayout(this);
        if (gone) {
            acts.setVisibility(View.GONE);
        }
        if (c.status == Campaign.Status.DRAFT && !c.items.isEmpty()) {
            acts.addView(action("Review and approve", true, v -> CampaignReview.show(this, c, this::fill)), grow(0));
        } else if (c.status == Campaign.Status.ACTIVE) {
            acts.addView(action("Pause", false, v -> {
                CampaignRunner.setRunning(this, c.id, false);
                fill();
            }), grow(0));
        } else if (c.status == Campaign.Status.PAUSED) {
            acts.addView(action("Resume", true, v -> {
                CampaignRunner.setRunning(this, c.id, true);
                fill();
            }), grow(0));
        }
        acts.addView(action("Chat", false, v -> startActivity(ai.ibiko.CampaignRoom.intent(this, c.id))),
                grow(acts.getChildCount() > 0 ? 8 : 0));
        acts.addView(action("Paid ads", false, v -> AdsActivity.open(this, c)), grow(8));
        acts.addView(action("Delete", false, v -> CampaignMenu.confirmDelete(this, c, this::finish)),
                grow(acts.getChildCount() > 0 ? 8 : 0));
        body.addView(acts, Ui.wide(this, 14));

        // how it is doing
        Results results = CampaignRunner.results(this);
        if (!c.items.isEmpty()) {
            // the numbers as pictures: totals, then posts and what people did, day by day and by network
            java.util.List<CampaignChart.Row> days = CampaignChart.days(c, results, java.util.TimeZone.getDefault());
            body.addView(tiles(days), Ui.wide(this, 16));
            body.addView(CampaignChart.card(this, "Posts each day", days, false), Ui.wide(this, 12));
            body.addView(CampaignChart.card(this, "What people did each day", days, true), Ui.wide(this, 12));
            java.util.List<CampaignChart.Row> nets = CampaignChart.networks(c, results);
            if (nets.size() > 1) {
                body.addView(CampaignChart.card(this, "By network", nets, true), Ui.wide(this, 12));
            }
        }
        if (c.status == Campaign.Status.DONE || c.deletedAt > 0) {
            // finished: the next one, planned from what worked here (the request goes in the chat's box to change and send)
            TextView next = action("Plan the next one from what worked", true, v -> startActivity(ai.ibiko.CampaignRoom.create(this,
                    ai.ibiko.social.campaign.CampaignBest.followUp(c, CampaignRunner.results(this), java.util.TimeZone.getDefault()))));
            next.setTag("follow_up");
            body.addView(next, Ui.wide(this, 12));
        }
        String best = ai.ibiko.social.campaign.CampaignBest.words(c, results, java.util.TimeZone.getDefault());
        if (!best.isEmpty()) {
            body.addView(card("What works best", best), Ui.wide(this, 12)); // its best post and best time of day
        }
        if (c.status == Campaign.Status.ACTIVE) {
            // what would stop a post (signed-out account, picture not drawn, the phone's settings), each with its fix
            body.addView(HealthCard.of(this, c, ai.ibiko.social.campaign.CampaignHealth.check(this, c), this::fill),
                    Ui.wide(this, 12));
        }
        body.addView(card("How it's doing", results.summary(c, java.util.TimeZone.getDefault())), Ui.wide(this, 16));
        body.addView(briefCard(c), Ui.wide(this, 12)); // what Ibiko knows about it, each line editable
        if (c.deletedAt == 0 && toGo(c) > 0) {
            TextView fix = action("Fix a mistake in the posts", false, v -> fixMistakes(c.id));
            fix.setTag("campaign_fix");
            body.addView(fix, Ui.wide(this, 8));
        }
        if (!c.items.isEmpty()) {
            TextView download = action("Download posts and pictures", false, v -> download(c));
            download.setTag("campaign_download");
            body.addView(download, Ui.wide(this, 8));
            if (c.status == Campaign.Status.ACTIVE) {
                TextView cal = action(c.calendar ? "In your calendar \u00b7 update or take out" : "Add its posts to my calendar",
                        false, v -> calendar(c));
                cal.setTag("campaign_calendar");
                body.addView(cal, Ui.wide(this, 8));
            }
        }
        body.addView(funnelCard(c), Ui.wide(this, 12));
        body.addView(leadsCard(c), Ui.wide(this, 12));
        if (!c.ads.isEmpty()) {
            body.addView(adsCard(c), Ui.wide(this, 12));
        }
        body.addView(card("Made from", CampaignBoard.brief(c, SocialWeb.accounts(this)).replaceFirst("^New social media campaign\\s*", "")),
                Ui.wide(this, 12));

        // every post, as a grid of their pictures (many at a glance); a tap opens one full size
        int out = 0, failed = 0;
        for (Campaign.Item it : c.items) {
            out += it.state == Campaign.State.POSTED ? 1 : 0;
            failed += it.state == Campaign.State.FAILED ? 1 : 0;
        }
        body.addView(Ui.text(this, "Posts · " + c.items.size() + (out > 0 ? " · " + out + " out" : "")
                + (failed > 0 ? " · " + failed + " didn't go out" : ""), 16, Ui.TEXT, true), Ui.wide(this, 20));
        java.util.List<Campaign.Item> inOrder = new java.util.ArrayList<Campaign.Item>(c.items);
        inOrder.sort((x, y) -> Long.compare(x.at, y.at));
        PostGrid.add(this, c, inOrder, results, body, this::fill);
    }

    /** The people this campaign found: counts, the best few waiting, and the way to all of them. */
    private View leadsCard(final Campaign c) {
        java.util.List<ai.ibiko.social.campaign.Lead> mine = new java.util.ArrayList<ai.ibiko.social.campaign.Lead>();
        for (ai.ibiko.social.campaign.Lead l : ai.ibiko.social.campaign.LeadSender.store(this, c).all()) {
            if (c.id.equals(l.campaign)) {
                mine.add(l);
            }
        }
        int[] n = ai.ibiko.social.campaign.LeadSender.tally(mine, System.currentTimeMillis());
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
        int p = Ui.dp(this, 14);
        card.setPadding(p, p, p, p);
        card.addView(Ui.text(this, "Leads", 13, Ui.SUB, true));
        card.addView(Ui.text(this, mine.isEmpty() ? "None yet. While the campaign runs, Ibiko looks for people who need the offer."
                : n[0] + " waiting \u00B7 " + n[1] + " pitched \u00B7 " + n[2] + " talking \u00B7 " + n[3] + " bought"
                + (n[4] > 0 ? " \u00B7 " + n[4] + " due a follow-up" : ""), 15, Ui.TEXT, true), Ui.wide(this, 6));
        java.util.List<ai.ibiko.social.campaign.Lead> waiting = new java.util.ArrayList<ai.ibiko.social.campaign.Lead>();
        for (ai.ibiko.social.campaign.Lead l : mine) {
            if (l.state == ai.ibiko.social.campaign.Lead.State.NEW) {
                waiting.add(l);
            }
        }
        waiting.sort((x, y) -> Double.compare(y.fit, x.fit));
        for (int i = 0; i < Math.min(3, waiting.size()); i++) {
            ai.ibiko.social.campaign.Lead l = waiting.get(i);
            String s = l.snippet.replaceAll("\\s+", " ").trim();
            card.addView(Ui.text(this, Math.round(l.fit * 100) + "% fit \u00B7 " + CampaignRunner.shown(l.network) + ": \u201c"
                    + (s.length() > 90 ? s.substring(0, 90) + "\u2026" : s) + "\u201d", 13, Ui.TEXT, false), Ui.wide(this, 6));
        }
        if (!mine.isEmpty()) {
            TextView all = action("See all leads", n[0] + n[4] > 0, v -> startActivity(SocialActivity.leads(this, c.id)));
            card.addView(all, Ui.wide(this, 10));
        }
        return card;
    }

    /** The campaign's totals at a glance: posts out, views, reactions, comments and shares. */
    private View tiles(java.util.List<CampaignChart.Row> days) {
        int out = 0, views = 0, reactions = 0, talk = 0;
        for (CampaignChart.Row r : days) {
            out += r.out;
            views += r.views;
            reactions += r.reactions;
            talk += r.talk;
        }
        LinearLayout row = new LinearLayout(this);
        String[][] t = {{compact(out), "posts out"}, {compact(views), "views"},
                {compact(reactions), "reactions"}, {compact(talk), "comments"}};
        for (int i = 0; i < t.length; i++) {
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(Ui.round(this, Ui.SURFACE, 0, 14));
            int p = Ui.dp(this, 6);
            tile.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 10));
            // one line each, shrunk to fit a narrow tile, never wrapped or cut through the next tile
            TextView number = Ui.text(this, t[i][0], 20, Ui.TEXT, true);
            TextView label = Ui.text(this, t[i][1], 12, Ui.SUB, false);
            for (TextView v : new TextView[]{number, label}) {
                v.setMaxLines(1);
                v.setGravity(Gravity.CENTER);
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(v, 9, v == number ? 20 : 12, 1,
                        android.util.TypedValue.COMPLEX_UNIT_SP);
                tile.addView(v, new LinearLayout.LayoutParams(-1, -2));
            }
            row.addView(tile, grow(i == 0 ? 0 : 6));
        }
        return row;
    }

    /** 950, 12.3k, 4.5M: a number short enough for a tile. */
    static String compact(int n) {
        if (n < 10_000) {
            return String.valueOf(n);
        }
        if (n < 1_000_000) {
            return String.format(java.util.Locale.US, "%.1fk", n / 1000.0).replace(".0k", "k");
        }
        return String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0).replace(".0M", "M");
    }

    private LinearLayout.LayoutParams grow(int startDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f); // as tall as the tallest in the row
        lp.setMarginStart(Ui.dp(this, startDp));
        return lp;
    }

    private TextView action(String label, boolean primary, View.OnClickListener tap) {
        TextView b = Ui.button(this, label, primary);
        b.setTextSize(14);
        b.setOnClickListener(tap);
        Ui.press(b);
        return b;
    }

    /**
     * The goal and the funnel: how far it has got, leads found, chats started from the posts (with which post brought
     * them), interested and customers; each chat a tap away from its next stage. Counting WhatsApp chats needs the
     * person's notification access, asked for here.
     */
    private View funnelCard(final Campaign c) {
        final ai.ibiko.social.campaign.Funnel f = CampaignRunner.funnel(this);
        java.util.List<ai.ibiko.social.campaign.Lead> leads = ai.ibiko.social.campaign.LeadSender.store(this, c).all();
        int[] n = f.counts(c, leads);
        int[] goal = f.progress(c, leads);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
        int p = Ui.dp(this, 14);
        card.setPadding(p, p, p, p);
        card.addView(Ui.text(this, "Goal and funnel", 13, Ui.SUB, true));
        if (goal[1] > 0) {
            String kind = "leads".equals(c.goalKind) ? "leads found" : "customers".equals(c.goalKind) ? "customers" : "WhatsApp chats";
            card.addView(Ui.text(this, goal[0] + " of " + goal[1] + " " + kind + " (" + Math.min(100, goal[0] * 100 / goal[1]) + "%)",
                    17, Ui.TEXT, true), Ui.wide(this, 6));
            android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(goal[1]);
            bar.setProgress(Math.min(goal[0], goal[1]));
            card.addView(bar, Ui.wide(this, 6));
        }
        card.addView(Ui.text(this, n[0] + " leads found \u00B7 " + n[1] + " contacted \u00B7 " + n[2] + " chats \u00B7 " + n[3]
                + " interested \u00B7 " + n[4] + (n[4] == 1 ? " customer" : " customers"), 14, Ui.TEXT, false), Ui.wide(this, 8));
        // which posts brought chats, best first
        java.util.List<Campaign.Item> bringing = new java.util.ArrayList<Campaign.Item>();
        for (Campaign.Item it : c.items) {
            if (f.chatsFrom(it.id) > 0) {
                bringing.add(it);
            }
        }
        bringing.sort((x, y) -> f.chatsFrom(y.id) - f.chatsFrom(x.id));
        for (int i = 0; i < Math.min(3, bringing.size()); i++) {
            Campaign.Item it = bringing.get(i);
            String t = it.text.replaceAll("https?://\\S+", "").replaceAll("\\s+", " ").trim();
            card.addView(Ui.text(this, f.chatsFrom(it.id) + " from \u201c" + (t.length() > 60 ? t.substring(0, 60) + "\u2026" : t)
                    + "\u201d (ref " + ai.ibiko.social.campaign.Funnel.ref(c, it) + ")", 13, Ui.SUB, false), Ui.wide(this, 6));
        }
        for (final ai.ibiko.social.campaign.Funnel.Chat ch : f.of(c.id)) {
            TextView row = Ui.text(this, ch.who + " \u00B7 " + stageName(ch.stage) + (ch.amount.isEmpty() ? "" : " \u00B7 " + ch.amount)
                    + "\n" + ch.first, 14, Ui.TEXT, false);
            row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            row.setOnClickListener(v -> moveChat(f, ch));
            Ui.press(row);
            card.addView(row);
        }
        if (!c.brief.whatsapp.isEmpty() && !ai.ibiko.social.campaign.WhatsAppChats.allowed(this)) {
            TextView on = Ui.text(this, "Count WhatsApp chats from the posts: turn on", 15, Ui.ACCENT, true);
            on.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            on.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setMessage("Each post's WhatsApp link starts the chat with a short reference (like \u201cref "
                            + ai.ibiko.social.campaign.Funnel.code(c.id) + "-3\u201d). With notification access, Ibiko sees new"
                            + " WhatsApp messages and counts only the ones carrying a reference, as a chat from that post. Every"
                            + " other message is ignored and nothing is kept or sent anywhere.\n\nOn the next screen, turn Ibiko on.")
                    .setPositiveButton("Open settings", (d, w) -> ai.ibiko.social.campaign.WhatsAppChats.ask(this))
                    .setNegativeButton("Not now", null)
                    .show());
            card.addView(on);
        }
        return card;
    }

    private static String stageName(ai.ibiko.social.campaign.Funnel.Stage s) {
        switch (s) {
            case INTERESTED:
                return "interested";
            case CUSTOMER:
                return "customer";
            case LOST:
                return "not interested";
            default:
                return "talking";
        }
    }

    /** Moves a chat to its next stage; a customer is asked what they paid. */
    private void moveChat(final ai.ibiko.social.campaign.Funnel f, final ai.ibiko.social.campaign.Funnel.Chat ch) {
        final ai.ibiko.social.campaign.Funnel.Stage[] all = ai.ibiko.social.campaign.Funnel.Stage.values();
        String[] names = new String[all.length];
        for (int i = 0; i < all.length; i++) {
            names[i] = stageName(all[i]);
        }
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(ch.who).setItems(names, (d, which) -> {
            if (all[which] == ai.ibiko.social.campaign.Funnel.Stage.CUSTOMER) {
                final android.widget.EditText paid = Ui.field(this, "What they paid (optional)", ch.amount, false, false);
                new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("A customer").setView(paid)
                        .setPositiveButton("Save", (d2, w2) -> keepStage(f, ch, all[which], paid.getText().toString()))
                        .setNegativeButton("Cancel", null).show();
            } else {
                keepStage(f, ch, all[which], "");
            }
        }).show();
    }

    private void keepStage(ai.ibiko.social.campaign.Funnel f, ai.ibiko.social.campaign.Funnel.Chat ch,
            ai.ibiko.social.campaign.Funnel.Stage s, String amount) {
        f.stage(ch.id, s, amount);
        try {
            f.save();
        } catch (java.io.IOException ignored) {
            // shown as changed until the app closes
        }
        fill();
    }

    /** The paid ads planned from chat: each network's amount and its pay-and-start button. */
    private View adsCard(Campaign c) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
        int p = Ui.dp(this, 14);
        card.setPadding(p, p, p, p);
        java.util.Map<String, Object> root = ai.ibiko.brain.MiniJson.obj(ai.ibiko.brain.MiniJson.parse(c.ads));
        String cur = ai.ibiko.brain.MiniJson.str(root.get("currency"), "");
        int days = Math.max(1, (int) ai.ibiko.brain.MiniJson.num(root.get("days"), 7));
        long total = (long) ai.ibiko.brain.MiniJson.num(root.get("budget"), 0);
        card.addView(Ui.text(this, "Paid ads plan" + (total > 0 ? " \u00B7 " + ai.ibiko.social.campaign.CampaignCommand.money(total, cur)
                + " over " + days + (days == 1 ? " day" : " days") : ""), 13, Ui.SUB, true));
        for (Object o : ai.ibiko.brain.MiniJson.list(root.get("ads"))) {
            java.util.Map<String, Object> e = ai.ibiko.brain.MiniJson.obj(o);
            final ai.ibiko.social.campaign.AdPlan.Network n;
            try {
                n = ai.ibiko.social.campaign.AdPlan.Network.valueOf(ai.ibiko.brain.MiniJson.str(e.get("network"), ""));
            } catch (IllegalArgumentException bad) {
                continue;
            }
            long b = (long) ai.ibiko.brain.MiniJson.num(e.get("budget"), 0);
            card.addView(Ui.text(this, n.shown + (b > 0 ? " \u00B7 " + ai.ibiko.social.campaign.CampaignCommand.money(b, cur) : "")
                    + " \u00B7 " + ai.ibiko.brain.MiniJson.str(e.get("status"), ""), 14, Ui.TEXT, true), Ui.wide(this, 10));
            String h = ai.ibiko.brain.MiniJson.str(e.get("headline"), "");
            if (!h.isEmpty()) {
                card.addView(Ui.text(this, h, 14, Ui.TEXT, false), Ui.wide(this, 4));
            }
            card.addView(action("Pay & launch on " + n.shown, true, v -> open(n.billing)), Ui.wide(this, 6));
        }
        card.addView(Ui.text(this, "Each network shows the exact charge and takes payment in your own ads account. Tell Ibiko"
                + " in chat when one is live.", 12, Ui.SUB, false), Ui.wide(this, 8));
        return card;
    }

    private void open(String url) {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, url, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** The brief's fields as the card shows and edits them: {label, key}. */
    static final String[][] BRIEF = {{"Business", "business"}, {"What it offers", "offer"}, {"Who it's for", "audience"},
            {"Where", "market"}, {"Goal", "goal"}, {"Tone", "tone"}, {"WhatsApp number", "whatsapp"}, {"Link", "link"},
            {"Facts to mention", "facts"}, {"Avoid", "avoid"}};

    static String briefValue(Campaign.Brief b, String key) {
        switch (key) {
            case "business": return b.business;
            case "offer": return b.offer;
            case "audience": return b.audience;
            case "market": return b.market;
            case "goal": return b.goal;
            case "tone": return b.tone;
            case "whatsapp": return b.whatsapp;
            case "link": return b.link;
            case "facts": return b.facts;
            default: return b.avoid;
        }
    }

    static void setBrief(Campaign.Brief b, String key, String v) {
        switch (key) {
            case "business": b.business = v; break;
            case "offer": b.offer = v; break;
            case "audience": b.audience = v; break;
            case "market": b.market = v; break;
            case "goal": b.goal = v; break;
            case "tone": b.tone = v; break;
            case "whatsapp": b.whatsapp = v; break;
            case "link": b.link = v; break;
            case "facts": b.facts = v; break;
            default: b.avoid = v;
        }
    }

    /**
     * "About this campaign": everything Ibiko works from (business, audience, place, WhatsApp number, posts a day,
     * networks), in one place; a tap on a line changes it. Posts still to be written use the new words.
     */
    private View briefCard(final Campaign c) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
        int p = Ui.dp(this, 14);
        card.setPadding(p, p, p, p);
        card.setTag("brief_card");
        card.addView(Ui.text(this, "About this campaign", 13, Ui.SUB, true));
        java.util.List<String> nets = new java.util.ArrayList<String>();
        for (Campaign.Item it : c.items) {
            if (!it.network.isEmpty() && !nets.contains(CampaignRunner.shown(it.network))) {
                nets.add(CampaignRunner.shown(it.network)); // the networks its posts go to
            }
        }
        for (String h : c.handoff) {
            if (!nets.contains(CampaignRunner.shown(h))) {
                nets.add(CampaignRunner.shown(h));
            }
        }
        card.addView(Ui.text(this, c.days + (c.days == 1 ? " day, " : " days, ") + c.perDay + (c.perDay == 1 ? " post" : " posts")
                + " a day on each account" + (nets.isEmpty() ? "" : " \u00B7 " + android.text.TextUtils.join(", ", nets)), 14, Ui.TEXT, false),
                Ui.wide(this, 6));
        boolean editable = c.deletedAt == 0 && c.status != Campaign.Status.DONE;
        for (final String[] f : BRIEF) {
            final String v = briefValue(c.brief, f[1]);
            TextView row = Ui.text(this, f[0] + ": " + (v.isEmpty() ? "not given" : v), 14, v.isEmpty() ? Ui.SUB : Ui.TEXT, false);
            row.setMaxLines(3);
            row.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            row.setMinHeight(Ui.dp(this, 40));
            if (editable) {
                row.setContentDescription(f[0] + ": " + (v.isEmpty() ? "not given" : v) + ". Change it");
                row.setOnClickListener(x -> editBrief(c.id, f[0], f[1], v));
                Ui.press(row);
            }
            card.addView(row);
        }
        final boolean hasLogo = ai.ibiko.social.campaign.CampaignArt.logo(this, c) != null;
        TextView logo = Ui.text(this, "Logo: " + (hasLogo ? "added (on posters and videos)" : "not given"), 14, hasLogo ? Ui.TEXT : Ui.SUB, false);
        logo.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        logo.setMinHeight(Ui.dp(this, 40));
        if (editable) {
            logo.setContentDescription("Logo: " + (hasLogo ? "added" : "not given") + ". Choose one");
            logo.setOnClickListener(x -> {
                if (!hasLogo) {
                    pickLogo();
                    return;
                }
                new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Logo")
                        .setItems(new String[] {"Choose another", "Remove it"}, (d, which) -> {
                            if (which == 0) {
                                pickLogo();
                            } else {
                                Campaign fresh = CampaignRunner.store(this).get(id);
                                if (fresh != null) {
                                    ai.ibiko.social.campaign.CampaignArt.logoFile(this, fresh.brief, fresh.id).delete();
                                }
                                fill();
                            }
                        }).show();
            });
            Ui.press(logo);
        }
        card.addView(logo);
        return card;
    }

    private static final int LOGO_ASK = 7303;

    private void pickLogo() {
        android.content.Intent pick = new android.content.Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        try {
            startActivityForResult(pick, LOGO_ASK);
        } catch (android.content.ActivityNotFoundException e) {
            startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).setType("image/*"), LOGO_ASK);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request != LOGO_ASK || result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final android.net.Uri uri = data.getData();
        final Campaign c = CampaignRunner.store(this).get(id);
        if (c == null) {
            return;
        }
        final android.content.Context app = getApplicationContext();
        ai.ibiko.Background.job(() -> {
            boolean ok = ai.ibiko.social.campaign.CampaignArt.keepLogo(app, c.brief, c.id, uri);
            runOnUiThread(() -> {
                android.widget.Toast.makeText(this, ok ? "Logo added: it goes on the posters and videos made from now."
                        : "That picture couldn't be read.", android.widget.Toast.LENGTH_LONG).show();
                fill();
            });
        }, "ibiko-logo").start();
    }

    private void editBrief(final String campaignId, String label, final String key, String now) {
        final android.widget.EditText box = new android.widget.EditText(this);
        box.setText(now);
        box.setSelection(box.length());
        box.setInputType("whatsapp".equals(key) ? android.text.InputType.TYPE_CLASS_PHONE
                : android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if ("whatsapp".equals(key)) {
            box.setHint("+234 800 000 0000");
        }
        LinearLayout wrap = new LinearLayout(this);
        int p = Ui.dp(this, 20);
        wrap.setPadding(p, Ui.dp(this, 8), p, 0);
        wrap.addView(box, new LinearLayout.LayoutParams(-1, -2));
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(label)
                .setView(wrap)
                .setPositiveButton("Save", (d, w) -> {
                    String v = box.getText() == null ? "" : box.getText().toString().trim();
                    if ("whatsapp".equals(key)) {
                        v = v.replaceAll("[\\s\\-()]", "");
                        if (!v.isEmpty() && !v.startsWith("+")) {
                            android.widget.Toast.makeText(this, "Add the country code, starting with +", android.widget.Toast.LENGTH_LONG).show();
                            return;
                        }
                    }
                    Campaign fresh = CampaignRunner.store(this).get(campaignId);
                    if (fresh == null) {
                        return;
                    }
                    String was = briefValue(fresh.brief, key);
                    setBrief(fresh.brief, key, v);
                    int renamed = 0;
                    java.util.List<Campaign.Item> redraw = new java.util.ArrayList<Campaign.Item>();
                    if ("business".equals(key) && !was.trim().isEmpty() && !v.isEmpty()) {
                        // a misspelt name is fixed in every post still to go, and on their pictures
                        renamed = ai.ibiko.social.campaign.SpellFix.replace(fresh, was, v, redraw);
                        ai.ibiko.social.campaign.SpellFix.redraw(fresh, redraw);
                    }
                    try {
                        CampaignRunner.store(this).put(fresh);
                    } catch (java.io.IOException e) {
                        android.widget.Toast.makeText(this, "It couldn't be saved. Try again.", android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    fill();
                    if ("business".equals(key)) {
                        if (renamed > 0) {
                            android.widget.Toast.makeText(this, "The name is changed in " + renamed + (renamed == 1 ? " post" : " posts")
                                    + " still to go.", android.widget.Toast.LENGTH_LONG).show();
                        }
                        return;
                    }
                    offerRewrite(fresh, label, v);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** The campaign's posts, plan and pictures in one zip, then sent wherever the person picks (Drive, WhatsApp, email). */
    /** Puts the posts still to go in the phone's calendar (asking for the calendar first), updates them, or takes them out. */
    private void calendar(final Campaign c) {
        if (!ai.ibiko.social.campaign.CampaignCalendar.allowed(this)) {
            calendarAsked = c.id;
            requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR,
                    android.Manifest.permission.WRITE_CALENDAR}, CALENDAR_ASK);
            return;
        }
        if (!c.calendar) {
            putInCalendar(c.id, true);
            return;
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Posts in your calendar")
                .setMessage("Each post still to go is an event with a reminder at its time. Tap its link to open Ibiko"
                        + " if a post hasn't gone out.")
                .setPositiveButton("Update", (d, w) -> putInCalendar(c.id, true))
                .setNeutralButton("Take out", (d, w) -> putInCalendar(c.id, false))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** A fix from the health card that belongs on this page: the calendar, or the posts list. */
    void fixFromHealth(ai.ibiko.social.campaign.CampaignHealth.Fix f) {
        Campaign c = id == null ? null : CampaignRunner.store(this).get(id);
        if (c == null) {
            return;
        }
        if (f == ai.ibiko.social.campaign.CampaignHealth.Fix.CALENDAR) {
            calendar(c);
        } else {
            startActivity(new Intent(this, TodayActivity.class)); // late posts: move them or let them go, there
        }
    }

    private static final int CALENDAR_ASK = 7302;
    private String calendarAsked;

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == CALENDAR_ASK && calendarAsked != null) {
            if (ai.ibiko.social.campaign.CampaignCalendar.allowed(this)) {
                putInCalendar(calendarAsked, true);
            } else {
                android.widget.Toast.makeText(this, "Ibiko needs the calendar to put posts in it.",
                        android.widget.Toast.LENGTH_LONG).show();
            }
            calendarAsked = null;
        }
    }

    private void putInCalendar(final String campaignId, final boolean on) {
        final android.content.Context app = getApplicationContext();
        ai.ibiko.Background.job(() -> {
            int n = ai.ibiko.social.campaign.CampaignRunner.setCalendar(app, campaignId, on);
            runOnUiThread(() -> {
                String said = !on ? "Its posts are out of your calendar."
                        : n == ai.ibiko.social.campaign.CampaignCalendar.NO_CALENDAR
                        ? "No calendar on this phone takes new events. Add a Google account's calendar, then try again."
                        : n == ai.ibiko.social.campaign.CampaignCalendar.NO_PERMISSION ? "Ibiko needs the calendar."
                        : n + (n == 1 ? " post is" : " posts are") + " in your calendar, each with a reminder at its time.";
                android.widget.Toast.makeText(this, said, android.widget.Toast.LENGTH_LONG).show();
                if (!isFinishing()) {
                    fill();
                }
            });
        }, "ibiko-calendar").start();
    }

    private void download(final Campaign c) {
        android.widget.Toast.makeText(this, "Making the zip\u2026", android.widget.Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        ai.ibiko.Background.job(() -> {
            java.io.File out = new java.io.File(new java.io.File(app.getFilesDir(), "exports"),
                    ai.ibiko.social.campaign.CampaignExport.fileName(c));
            int pics = -1;
            try {
                pics = ai.ibiko.social.campaign.CampaignExport.write(c, out, it -> {
                    java.io.File f = it.imagePath.isEmpty() ? null : new java.io.File(it.imagePath);
                    if (f != null && f.isFile()) {
                        return f;
                    }
                    java.io.File drawn = new java.io.File(new java.io.File(new java.io.File(app.getFilesDir(), "campaigns"),
                            c.id.replaceAll("[^A-Za-z0-9_-]", "_")), it.id.replaceAll("[^A-Za-z0-9_-]", "_") + ".jpg");
                    return drawn.isFile() ? drawn : null;
                }, java.util.TimeZone.getDefault());
            } catch (java.io.IOException e) {
                pics = -1;
            }
            final int got = pics;
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                if (got < 0) {
                    android.widget.Toast.makeText(this, "The zip couldn't be made. Try again?", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                android.net.Uri uri = ai.ibiko.main.Shareable.uri(this, out);
                Intent send = new Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
                        .putExtra(Intent.EXTRA_SUBJECT, c.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(send, c.items.size() + " posts, " + got + (got == 1 ? " picture" : " pictures")));
            });
        }, "ibiko-campaign-zip").start();
    }

    /** Posts still to go out, written before the brief changed. */
    static int toGo(Campaign c) {
        int n = 0;
        for (Campaign.Item it : c.items) {
            n += it.state == Campaign.State.PLANNED && !it.text.trim().isEmpty() ? 1 : 0;
        }
        return n;
    }

    /** What the studio is asked after a brief change: the posts still to go, rewritten with the new detail. */
    static String rewriteAsk(String label, String value) {
        return "The campaign's " + label.toLowerCase(java.util.Locale.ROOT) + " is now: "
                + (value.isEmpty() ? "(none)" : "\u201c" + value + "\u201d") + ". Rewrite the posts that haven't gone out"
                + " yet so they use it; leave posts already out as they are.";
    }

    /** After a brief change: the posts not out yet can be rewritten with it, in the campaign's studio. */
    private void offerRewrite(final Campaign c, String label, String value) {
        int n = toGo(c);
        if (n == 0) {
            return;
        }
        final String ask = rewriteAsk(label, value);
        final android.content.Context app = getApplicationContext();
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Rewrite the " + n + (n == 1 ? " post" : " posts") + " still to go?")
                .setMessage("They were written before this change. Ibiko can rewrite them so they use it. Posts already"
                        + " out stay as they are; nothing goes out before you approve.")
                .setPositiveButton("Rewrite them", (d, w) -> {
                    ai.ibiko.social.campaign.CampaignStudio.instruct(app, c.id, ask, () -> runOnUiThread(() -> {
                        if (!isFinishing()) {
                            fill();
                            android.widget.Toast.makeText(this, "Rewritten: read them in All posts.", android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }));
                    android.widget.Toast.makeText(this, "Rewriting\u2026 you can leave this screen.", android.widget.Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Keep them", null)
                .show();
    }

    /** Mistakes in the posts still to go: the AI fixes spelling, or one word is replaced in every post. */
    private void fixMistakes(final String campaignId) {
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Fix a mistake in the posts")
                .setItems(new String[] {"Fix spelling in every post (AI)", "Replace a word in every post"}, (d, which) -> {
                    if (which == 0) {
                        fixSpelling(campaignId);
                    } else {
                        replaceWord(campaignId);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void fixSpelling(final String campaignId) {
        final android.content.Context app = getApplicationContext();
        android.widget.Toast.makeText(this, "Checking the spelling\u2026 you can leave this screen.", android.widget.Toast.LENGTH_SHORT).show();
        ai.ibiko.Background.job(() -> {
            Campaign fresh = CampaignRunner.store(app).get(campaignId);
            if (fresh == null) {
                return;
            }
            java.util.List<Campaign.Item> redraw = new java.util.ArrayList<Campaign.Item>();
            int n = ai.ibiko.social.campaign.SpellFix.fixAll(fresh, ai.ibiko.social.campaign.CampaignStudio.brain(app), redraw);
            String said;
            try {
                if (n > 0) {
                    // the AI took a while: the fixes go onto the campaign as it is now, post by post
                    Campaign now = CampaignRunner.store(app).get(campaignId);
                    if (now == null) {
                        return;
                    }
                    java.util.List<Campaign.Item> draw = new java.util.ArrayList<Campaign.Item>();
                    for (Campaign.Item fixed : fresh.items) {
                        for (Campaign.Item it : now.items) {
                            boolean changed = !it.text.equals(fixed.text) || !it.headline.equals(fixed.headline)
                                    || !it.line.equals(fixed.line);
                            if (it.id.equals(fixed.id) && it.state == fixed.state && changed) {
                                it.text = fixed.text;
                                it.headline = fixed.headline;
                                it.line = fixed.line;
                                if (redraw.contains(fixed)) {
                                    draw.add(it);
                                }
                            }
                        }
                    }
                    ai.ibiko.social.campaign.SpellFix.redraw(now, draw);
                    CampaignRunner.store(app).put(now);
                }
                said = n == 0 ? "No spelling mistakes found." : "Spelling fixed in " + n + (n == 1 ? " post." : " posts.");
            } catch (java.io.IOException e) {
                said = "The fixes couldn't be saved. Try again.";
            }
            final String toast = said;
            runOnUiThread(() -> {
                android.widget.Toast.makeText(app, toast, android.widget.Toast.LENGTH_LONG).show();
                if (!isFinishing()) {
                    fill();
                }
            });
        }, "ibiko-spell-all").start();
    }

    private void replaceWord(final String campaignId) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        final android.widget.EditText from = Ui.field(this, "The wrong word, e.g. Adaa's Shoes", "", false, false);
        from.setTag("fix_from");
        final android.widget.EditText to = Ui.field(this, "What it should be, e.g. Ada's Shoes", "", false, false);
        to.setTag("fix_to");
        box.addView(Ui.text(this, "Replace", 13, Ui.SUB, true));
        box.addView(from, Ui.wide(this, 4));
        box.addView(Ui.text(this, "With", 13, Ui.SUB, true), Ui.wide(this, 10));
        box.addView(to, Ui.wide(this, 4));
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Replace a word in every post").setView(box)
                .setPositiveButton("Replace", (d, w) -> {
                    Campaign fresh = CampaignRunner.store(this).get(campaignId);
                    if (fresh == null) {
                        return;
                    }
                    java.util.List<Campaign.Item> redraw = new java.util.ArrayList<Campaign.Item>();
                    int n = ai.ibiko.social.campaign.SpellFix.replace(fresh, from.getText().toString(), to.getText().toString(), redraw);
                    ai.ibiko.social.campaign.SpellFix.redraw(fresh, redraw);
                    try {
                        if (n > 0) {
                            CampaignRunner.store(this).put(fresh);
                        }
                        android.widget.Toast.makeText(this, n == 0 ? "That word isn't in the posts still to go."
                                : "Replaced in " + n + (n == 1 ? " post." : " posts."), android.widget.Toast.LENGTH_LONG).show();
                    } catch (java.io.IOException e) {
                        android.widget.Toast.makeText(this, "It couldn't be saved. Try again.", android.widget.Toast.LENGTH_SHORT).show();
                    }
                    fill();
                }).setNegativeButton("Cancel", null).show();
    }

    private View card(String head, String text) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.SURFACE, 0, 20));
        int p = Ui.dp(this, 16);
        card.setPadding(p, p, p, p);
        card.addView(Ui.heading(this, head));
        card.addView(Ui.text(this, text, 14, Ui.TEXT, false), Ui.wide(this, 8));
        return card;
    }
}
