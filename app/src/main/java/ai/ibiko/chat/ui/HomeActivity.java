package ai.ibiko.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.ReplyDraft;
import ai.ibiko.social.campaign.Sales;
import ai.ibiko.social.campaign.SalesBot;
import ai.ibiko.social.campaign.TodayPlan;
import ai.ibiko.social.campaign.TodaySummary;

/**
 * The marketing Home: three lines (the goal and sales so far, what needs a tap, what goes out today), then the week's
 * actions: plan a week, tap Sold, draft a WhatsApp reply, and stop everything at once.
 */
public final class HomeActivity extends AppCompatActivity {
    /** The campaigns the emergency stop paused, so Resume starts exactly those again. */
    static final String PREFS = "ibiko_home", STOPPED = "stopped";
    /** In the "ibiko" settings: whether Ibiko opens on Home once a business is set up. */
    public static final String FIRST = "home_first";

    /** Whether Ibiko opens on Home: a business or campaign is set up, and the person hasn't turned it off. */
    public static boolean opensFirst(android.content.Context c) {
        if (!c.getSharedPreferences("ibiko", MODE_PRIVATE).getBoolean(FIRST, true)) {
            return false;
        }
        try {
            return !ai.ibiko.social.campaign.CampaignRunner.brands(c).all().isEmpty()
                    || !ai.ibiko.social.campaign.CampaignRunner.store(c).all().isEmpty();
        } catch (RuntimeException e) {
            return false; // never keeps the app from opening
        }
    }

    private LinearLayout body;
    private final TimeZone zone = TimeZone.getDefault();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_close, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Close");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        head.addView(Ui.text(this, "Home", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    void draw() {
        body.removeAllViews();
        long now = System.currentTimeMillis();
        List<Campaign> all = CampaignRunner.store(this).all();
        List<Sales.Sale> sales = CampaignRunner.sales(this).all();
        long week = now - 7L * 24 * 3600_000L;

        // 1. the goal, and sales so far
        Campaign goal = null;
        for (Campaign c : all) {
            if (c.status == Campaign.Status.ACTIVE && c.goalTarget > 0) {
                goal = c;
                break;
            }
        }
        String sold = "Sold this week: " + Sales.count(sales, week) + " (" + Sales.naira(Sales.total(sales, week)) + ")";
        if (all.isEmpty()) {
            body.addView(Cards.emptyState(this, "Your marketing starts here", "Tell Ibiko what you sell and what you want"
                    + " (e.g. \u201cget 30 customers this month\u201d). It plans a week of posts for you to approve.",
                    "Plan my first week", v -> startActivity(new Intent(this, CampaignsActivity.class))), Ui.wide(this, 12));
        } else if (goal == null) {
            body.addView(Cards.goalBar(this, "No goal set yet. Plan a week and say what you want, e.g. \u201cget 30 customers this month\u201d.",
                    0, 0, "", sold), Ui.wide(this, 12));
        } else {
            body.addView(Cards.goalBar(this, goal.name, goalDone(goal, sales, now), goal.goalTarget, goal.goalKind, sold),
                    Ui.wide(this, 12));
        }

        // this week at a glance
        int posted = 0, failed = 0;
        for (Campaign c : all) {
            for (Campaign.Item it : c.items) {
                if (it.state == Campaign.State.POSTED && it.postedAt >= week) {
                    posted++;
                } else if (it.state == Campaign.State.FAILED && it.at >= week) {
                    failed++;
                }
            }
        }
        body.addView(Cards.row(this, Cards.statTile(this, "Posted", String.valueOf(posted), "this week"),
                Cards.statTile(this, "Sold", Sales.naira(Sales.total(sales, week)), Sales.count(sales, week) + " sales"),
                Cards.statTile(this, "Failed", String.valueOf(failed), failed == 0 ? "all good" : "see Today")), Ui.wide(this, 12));

        // 2. what needs a tap
        TodayPlan plan = TodayPlan.of(all, now, zone);
        StringBuilder need = new StringBuilder();
        for (int i = 0; i < plan.needs.size() && i < 3; i++) {
            need.append(i == 0 ? "" : "\n").append("\u2022 ").append(TodayPlan.why(plan.needs.get(i)));
        }
        if (plan.needs.size() > 3) {
            need.append("\n\u2026 and ").append(plan.needs.size() - 3).append(" more");
        }
        body.addView(Cards.actionCard(this, "Needs you", plan.needs.isEmpty() ? "Nothing right now." : need.toString(),
                plan.needs.isEmpty() ? null : "Review and approve",
                v -> startActivity(new Intent(this, TodayActivity.class))), Ui.wide(this, 12));

        // 3. today
        TodaySummary t = TodaySummary.of(all, now, zone);
        String next = t.next > 0 ? "Next: " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date(t.next))
                + (t.nextNetwork.isEmpty() ? "" : " on " + CampaignRunner.shown(t.nextNetwork)) : "";
        android.widget.LinearLayout today = Cards.actionCard(this, "Today", t.posted + " posted, " + t.toGo + " to go"
                + (t.failed > 0 ? ", " + t.failed + " failed" : "") + (t.late > 0 ? ", " + t.late + " late" : "")
                + (next.isEmpty() ? "" : "\n" + next), null, null);
        today.setOnClickListener(v -> startActivity(new Intent(this, TodayActivity.class)));
        body.addView(today, Ui.wide(this, 12));

        // actions
        TextView chat = Ui.button(this, "Chat with Ibiko", false);
        chat.setTag("home_chat");
        chat.setOnClickListener(v -> finish()); // the chat is underneath
        body.addView(chat, Ui.wide(this, 16));
        TextView plan7 = Ui.button(this, "Plan a week of posts", true);
        plan7.setOnClickListener(v -> startActivity(new Intent(this, CampaignsActivity.class)));
        body.addView(plan7, Ui.wide(this, 10));
        TextView soldBtn = Ui.button(this, "Sold! Record a sale", true);
        soldBtn.setOnClickListener(v -> sold(all));
        body.addView(soldBtn, Ui.wide(this, 10));
        TextView reply = Ui.button(this, "Draft a WhatsApp reply", false);
        reply.setOnClickListener(v -> reply());
        body.addView(reply, Ui.wide(this, 10));
        boolean stopped = !getSharedPreferences(PREFS, MODE_PRIVATE).getStringSet(STOPPED, new java.util.HashSet<String>()).isEmpty();
        TextView stop = Ui.button(this, stopped ? "Resume the stopped campaigns" : "Stop everything", false);
        stop.setOnClickListener(v -> stop(all, stopped));
        body.addView(stop, Ui.wide(this, 10));
        body.addView(Ui.text(this, "Products, posts and results: Settings › Social media and campaigns.", 12, Ui.SUB, false), Ui.wide(this, 14));
    }

    /** How far the goal is: its sales (in naira for a money goal), else every sale this month. */
    static double goalDone(Campaign goal, List<Sales.Sale> sales, long now) {
        boolean money = goal.goalKind.contains("\u20a6") || goal.goalKind.toLowerCase(java.util.Locale.ROOT).contains("naira");
        double tagged = 0, month = 0;
        for (Sales.Sale s : sales) {
            double v = money ? s.amount : 1;
            if (goal.id.equals(s.campaign)) {
                tagged += v;
            }
            if (s.at >= now - 30L * 24 * 3600_000L) {
                month += v;
            }
        }
        return tagged > 0 ? tagged : month;
    }

    /** Emergency stop: pauses every running campaign at once; Resume starts the same ones again. */
    private void stop(List<Campaign> all, boolean stopped) {
        android.content.SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (stopped) {
            for (String id : p.getStringSet(STOPPED, new java.util.HashSet<String>())) {
                CampaignRunner.setRunning(this, id, true);
            }
            p.edit().remove(STOPPED).apply();
            draw();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Stop everything?")
                .setMessage("Every running campaign pauses now: no posts go out until you tap Resume.")
                .setPositiveButton("Stop", (d, w) -> {
                    java.util.Set<String> ids = new java.util.HashSet<String>();
                    for (Campaign c : all) {
                        if (c.status == Campaign.Status.ACTIVE) {
                            ids.add(c.id);
                            CampaignRunner.setRunning(this, c.id, false);
                        }
                    }
                    p.edit().putStringSet(STOPPED, ids).apply();
                    android.widget.Toast.makeText(this, ids.size() + " campaigns paused.", android.widget.Toast.LENGTH_SHORT).show();
                    draw();
                }).setNegativeButton("Cancel", null).show();
    }

    /** Sold: the amount, the product, and the post that brought it (if they know). */
    private void sold(List<Campaign> all) {
        final List<Product> products = CampaignRunner.catalog(this).all();
        final List<String[]> posts = new ArrayList<String[]>(); // {campaign id, item id, label}
        long since = System.currentTimeMillis() - 14L * 24 * 3600_000L;
        for (Campaign c : all) {
            for (Campaign.Item it : c.items) {
                if (it.state == Campaign.State.POSTED && it.postedAt >= since) {
                    String w = it.text.replaceAll("\\s+", " ").trim();
                    posts.add(new String[]{c.id, it.id, it.code() + " · " + CampaignRunner.shown(it.network) + " · "
                            + (w.length() > 40 ? w.substring(0, 40) + "…" : w)});
                }
            }
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        final android.widget.EditText amount = Ui.field(this, "Amount in naira, e.g. 18000", "", false, false);
        amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        box.addView(amount);
        final android.widget.Spinner product = spinner(names(products, "Which product? (not sure)"));
        box.addView(product, Ui.wide(this, 8));
        List<String> postNames = new ArrayList<String>();
        postNames.add("Which post brought it? (not sure)");
        for (String[] x : posts) {
            postNames.add(x[2]);
        }
        final android.widget.Spinner post = spinner(postNames);
        box.addView(post, Ui.wide(this, 8));
        product.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> a, android.view.View v, int i, long id) {
                if (i > 0 && amount.getText().toString().trim().isEmpty()) {
                    String digits = products.get(i - 1).price.replaceAll("[^0-9]", "");
                    if (digits.length() > 0 && digits.length() <= 12) {
                        amount.setText(digits); // the catalog's price, to change if it sold for less
                    }
                }
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> a) {
            }
        });
        new AlertDialog.Builder(this).setTitle("Record a sale").setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    Sales.Sale s = new Sales.Sale();
                    s.at = System.currentTimeMillis();
                    try {
                        s.amount = Long.parseLong(amount.getText().toString().replaceAll("[^0-9]", ""));
                    } catch (NumberFormatException e) {
                        s.amount = 0;
                    }
                    int pi = product.getSelectedItemPosition();
                    s.product = pi > 0 ? products.get(pi - 1).id : "";
                    int qi = post.getSelectedItemPosition();
                    if (qi > 0) {
                        s.campaign = posts.get(qi - 1)[0];
                        s.item = posts.get(qi - 1)[1];
                    }
                    try {
                        CampaignRunner.sales(this).add(s);
                        android.widget.Toast.makeText(this, "Sale saved. Next week's plan learns from it.", android.widget.Toast.LENGTH_SHORT).show();
                    } catch (java.io.IOException e) {
                        android.widget.Toast.makeText(this, "The sale couldn't be saved.", android.widget.Toast.LENGTH_SHORT).show();
                    }
                    draw();
                }).setNegativeButton("Cancel", null).show();
    }

    /** A reply drafted from the business's facts and products; the owner sends it from their own WhatsApp. */
    private void reply() {
        final List<Product> products = CampaignRunner.catalog(this).all();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        final android.widget.EditText message = Ui.field(this, "Paste the customer's message", "", false, true);
        box.addView(message);
        final android.widget.Spinner product = spinner(names(products, "About which product? (any)"));
        box.addView(product, Ui.wide(this, 8));
        new AlertDialog.Builder(this).setTitle("Draft a WhatsApp reply").setView(box)
                .setPositiveButton("Draft", (d, w) -> {
                    final String said = message.getText().toString();
                    final int pi = product.getSelectedItemPosition();
                    final android.content.Context app = getApplicationContext();
                    android.widget.Toast.makeText(this, "Drafting…", android.widget.Toast.LENGTH_SHORT).show();
                    ai.ibiko.Background.run("ibiko-reply-draft", () -> {
                        Brand b = null;
                        for (Brand x : CampaignRunner.brands(app).all()) {
                            b = x;
                            break;
                        }
                        SalesBot.Draft dr = null;
                        try {
                            dr = ReplyDraft.draft(ai.ibiko.social.campaign.CampaignStudio.brain(app), b, products,
                                    pi > 0 ? products.get(pi - 1).id : "", said);
                        } catch (RuntimeException ignored) {
                            // shown as not drafted
                        }
                        final SalesBot.Draft got = dr;
                        runOnUiThread(() -> showDraft(got));
                    });
                }).setNegativeButton("Cancel", null).show();
    }

    private void showDraft(SalesBot.Draft d) {
        if (d == null) {
            new AlertDialog.Builder(this).setTitle("No draft").setMessage("Ibiko couldn't draft a reply. Check that an AI model is set"
                    + " up in Settings, and that the message isn't empty.").setPositiveButton("OK", null).show();
            return;
        }
        final String text = d.reply;
        new AlertDialog.Builder(this).setTitle(d.handover ? "Draft (this one needs you: check it)" : "Draft reply").setMessage(text)
                .setPositiveButton("Send in WhatsApp", (x, w) -> {
                    Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                    for (String pkg : ai.ibiko.social.campaign.WhatsApp.APPS) {
                        try {
                            startActivity(new Intent(send).setPackage(pkg));
                            return;
                        } catch (RuntimeException ignored) {
                            // not installed: the next
                        }
                    }
                    startActivity(Intent.createChooser(send, "Send with"));
                })
                .setNeutralButton("Copy", (x, w) -> {
                    android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("reply", text));
                    }
                    android.widget.Toast.makeText(this, "Copied.", android.widget.Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Close", null).show();
    }

    private android.widget.Spinner spinner(List<String> items) {
        android.widget.Spinner s = new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> a = new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        return s;
    }

    private static List<String> names(List<Product> products, String first) {
        List<String> out = new ArrayList<String>();
        out.add(first);
        for (Product p : products) {
            out.add(p.line().length() > 50 ? p.line().substring(0, 50) + "…" : p.line());
        }
        return out;
    }
}
