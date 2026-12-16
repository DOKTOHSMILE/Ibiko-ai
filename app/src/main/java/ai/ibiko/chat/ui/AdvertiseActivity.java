package ai.ibiko.chat.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Experiment;
import ai.ibiko.marketing.PaidCampaign;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/**
 * Advertise a product: the owner names a product, a budget in naira and what they want, and Ibiko prepares a Meta
 * campaign (objective, audience, budget split, 2 ads with tracking codes) to launch in Ads Manager. Ibiko never spends;
 * the owner launches, records what was spent, and each ad's enquiries and sales come from its code. Opened from Results
 * or from a product's posts with {@link #EXTRA_PRODUCT}.
 */
public final class AdvertiseActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    public static final String EXTRA_PRODUCT = "product";
    static final String ADS_MANAGER = "https://adsmanager.facebook.com/adsmanager/manage/campaigns";
    private LinearLayout body;
    private String picked = "";
    private PaidCampaign.Goal goal = PaidCampaign.Goal.MESSAGES;
    private EditText budget, days, area;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
        String given = getIntent().getStringExtra(EXTRA_PRODUCT);
        picked = state != null ? state.getString("picked", "") : given == null ? "" : given;
        if (state != null) {
            try {
                goal = PaidCampaign.Goal.valueOf(state.getString("goal", "MESSAGES"));
            } catch (IllegalArgumentException ignored) {
                goal = PaidCampaign.Goal.MESSAGES;
            }
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_arrow_back, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Back");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        head.addView(Ui.text(this, "Advertise a product", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.RESULTS);
        setContentView(root);
        Ui.fitInsets(root);
        budget = input("Budget (₦)", state, "budget", "", true);
        days = input("Days", state, "days", "7", true);
        area = input("Where (e.g. Lagos: Yaba, Surulere)", state, "area", "", false);
    }

    private EditText input(String hint, Bundle state, String key, String def, boolean number) {
        EditText e = Ui.field(this, hint, state == null ? def : state.getString(key, def), false, false);
        if (number) {
            e.setInputType(InputType.TYPE_CLASS_NUMBER);
        }
        e.setTag("ads_" + key);
        return e;
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("picked", picked);
        out.putString("goal", goal.name());
        out.putString("budget", budget.getText().toString());
        out.putString("days", days.getText().toString());
        out.putString("area", area.getText().toString());
    }

    private Brand brand() {
        return CampaignRunner.brands(this).current();
    }

    void draw() {
        body.removeAllViews();
        List<Customer> customers = CustomerStore.of(this).all();
        List<PaidCampaign> all = PaidCampaign.load(PaidCampaign.file(this));
        body.addView(Ui.text(this, "Ibiko prepares the campaign; you check it and launch it in Meta Ads Manager. Ibiko never"
                + " spends your money.", 13, Ui.SUB, false), Ui.wide(this, 4));
        body.addView(form(), Ui.wide(this, 12));
        for (int i = all.size() - 1; i >= 0; i--) {
            PaidCampaign a = all.get(i);
            a.count(customers);
            body.addView(card(a), Ui.wide(this, 12));
        }
    }

    private LinearLayout form() {
        LinearLayout card = Cards.box(this);
        card.setTag("ads_form");
        card.addView(Cards.label(this, "New campaign"));
        final List<Product> products = CampaignRunner.catalog(this).all();
        if (products.isEmpty()) {
            card.addView(Ui.text(this, "Add a product first; its photo and words make the ads.", 13, Ui.SUB, false), Ui.wide(this, 4));
            TextView add = Ui.button(this, "Add a product", false);
            add.setOnClickListener(v -> startActivity(new Intent(this, CatalogActivity.class)));
            card.addView(add, Ui.wide(this, 8));
            return card;
        }
        card.addView(Ui.text(this, "Which product?", 14, Ui.TEXT, true), Ui.wide(this, 4));
        for (final Product p : products) {
            if (p.soldOut()) {
                continue;
            }
            boolean on = p.id.equals(picked);
            android.view.View b = Choice.row(this, p.name.trim() + (p.price.isEmpty() ? "" : " \u00b7 " + p.price), on);
            b.setTag("ads_product_" + p.id);
            b.setOnClickListener(v -> {
                picked = p.id;
                draw();
            });
            card.addView(b, Ui.wide(this, 6));
        }
        card.addView(Ui.text(this, "What do you want?", 14, Ui.TEXT, true), Ui.wide(this, 12));
        for (final PaidCampaign.Goal g : PaidCampaign.Goal.values()) {
            android.view.View b = Choice.row(this, g.shown, g == goal);
            b.setTag("ads_goal_" + g.name().toLowerCase(Locale.ROOT));
            b.setOnClickListener(v -> {
                goal = g;
                draw();
            });
            card.addView(b, Ui.wide(this, 6));
        }
        for (EditText e : new EditText[] {budget, days, area}) {
            if (e.getParent() instanceof ViewGroup) {
                ((ViewGroup) e.getParent()).removeView(e);
            }
            card.addView(e, Ui.wide(this, e == budget ? 12 : 6));
        }
        TextView make = Ui.button(this, "Prepare the campaign", true);
        make.setTag("ads_prepare");
        make.setOnClickListener(v -> prepare(products));
        card.addView(make, Ui.wide(this, 12));
        return card;
    }

    private static long number(EditText e) {
        String d = e.getText().toString().replaceAll("[^0-9]", "");
        return d.isEmpty() || d.length() > 12 ? 0 : Long.parseLong(d);
    }

    void prepare(List<Product> products) {
        Product p = null;
        for (Product x : products) {
            if (x.id.equals(picked)) {
                p = x;
            }
        }
        if (p == null) {
            Toast.makeText(this, "Pick a product.", Toast.LENGTH_SHORT).show();
            return;
        }
        long money = number(budget);
        if (money <= 0) {
            Toast.makeText(this, "Enter your budget in naira.", Toast.LENGTH_SHORT).show();
            return;
        }
        Brand b = brand();
        long now = System.currentTimeMillis();
        String best = PaidCampaign.best(p.name, Experiment.load(Experiment.file(this)), CustomerStore.of(this).all());
        PaidCampaign plan = PaidCampaign.of(p, b == null ? "" : b.whatsapp, area.getText().toString(), b == null ? "" : b.audience,
                money, (int) Math.max(1, Math.min(PaidCampaign.MOST_DAYS, number(days))), goal, best, now,
                now ^ new java.util.Random().nextLong());
        List<PaidCampaign> all = PaidCampaign.load(PaidCampaign.file(this));
        all.add(plan);
        save(all);
        draw();
    }

    private LinearLayout card(final PaidCampaign a) {
        LinearLayout card = Cards.box(this);
        card.setTag("ad_" + a.id);
        card.addView(Cards.label(this, a.product + " · " + a.status.shown));
        boolean ready = a.status == PaidCampaign.Status.READY;
        if (!ready) {
            TextView res = Ui.text(this, a.results(), 15, Ui.TEXT, true);
            res.setTag("ad_results");
            card.addView(res, Ui.wide(this, 4));
        }
        card.addView(Ui.text(this, a.summary(), 14, Ui.TEXT, false), Ui.wide(this, 6));
        if (!a.warning.isEmpty()) {
            card.addView(Ui.text(this, a.warning, 13, Ui.CORAL, false), Ui.wide(this, 6));
        }
        if (ready) {
            StringBuilder steps = new StringBuilder();
            int n = 1;
            for (String s : a.steps()) {
                steps.append(n++).append(". ").append(s).append('\n');
            }
            card.addView(Ui.text(this, steps.toString().trim(), 13, Ui.SUB, false), Ui.wide(this, 8));
        }
        for (final PaidCampaign.Ad ad : a.ads) {
            String line = ad.angle + " ad (" + ad.share + "%) · ref " + ad.code
                    + (ready ? "" : " · " + ad.enquiries + " enquiries · " + ad.sales + " sales");
            card.addView(Ui.text(this, line, 14, Ui.TEXT, true), Ui.wide(this, 10));
            card.addView(Ui.text(this, ad.text, 13, Ui.SUB, false), Ui.wide(this, 2));
            TextView copy = Ui.button(this, "Copy the words", false);
            copy.setTag("ad_copy_" + ad.code);
            copy.setOnClickListener(v -> {
                ClipboardManager cm = getSystemService(ClipboardManager.class);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText(ad.angle, ad.text));
                    Toast.makeText(this, "Copied.", Toast.LENGTH_SHORT).show();
                }
            });
            card.addView(copy, Ui.wide(this, 6));
        }
        if (ready) {
            card.addView(button("Open Ads Manager", true, "ad_open", v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(ADS_MANAGER)));
                } catch (RuntimeException e) {
                    Toast.makeText(this, "No browser could open Ads Manager.", Toast.LENGTH_SHORT).show();
                }
            }), Ui.wide(this, 12));
            card.addView(button("I launched it", false, "ad_launched", v -> update(a, x -> {
                x.status = PaidCampaign.Status.LAUNCHED;
                x.launchedAt = System.currentTimeMillis();
            })), Ui.wide(this, 8));
        } else {
            card.addView(button("Record what you've spent", false, "ad_spent", v -> spent(a)), Ui.wide(this, 12));
            if (a.status == PaidCampaign.Status.LAUNCHED) {
                card.addView(button("It has ended", false, "ad_end", v -> update(a, x -> x.status = PaidCampaign.Status.ENDED)),
                        Ui.wide(this, 8));
            }
        }
        return card;
    }

    private TextView button(String s, boolean main, String tag, View.OnClickListener click) {
        TextView b = Ui.button(this, s, main);
        b.setTag(tag);
        b.setOnClickListener(click);
        return b;
    }

    private void spent(final PaidCampaign a) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        final EditText amount = Ui.field(this, "Spent so far (₦), from Ads Manager", a.spent > 0 ? String.valueOf(a.spent) : "", false, false);
        Ui.money(amount);
        box.addView(amount);
        new AlertDialog.Builder(this).setTitle("What has it spent?").setView(box)
                .setPositiveButton("Save", (d, w) -> update(a, x -> x.spent = number(amount)))
                .setNegativeButton("Cancel", null).show();
    }

    private interface Change {
        void apply(PaidCampaign a);
    }

    void update(PaidCampaign a, Change change) {
        List<PaidCampaign> all = PaidCampaign.load(PaidCampaign.file(this));
        for (PaidCampaign x : all) {
            if (x.id.equals(a.id)) {
                change.apply(x);
            }
        }
        save(all);
        draw();
    }

    private void save(List<PaidCampaign> all) {
        try {
            PaidCampaign.save(PaidCampaign.file(this), all);
        } catch (IOException e) {
            Toast.makeText(this, "The campaign couldn't be saved.", Toast.LENGTH_SHORT).show();
        }
    }
}
