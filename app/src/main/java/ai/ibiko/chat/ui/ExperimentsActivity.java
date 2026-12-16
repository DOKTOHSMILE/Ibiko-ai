package ai.ibiko.chat.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.List;

import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Experiment;
import ai.ibiko.marketing.MarketingMemory;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/**
 * Experiments: 3 versions of a post for one product, each with its own WhatsApp tracking link, judged on the
 * enquiries and sales its link brought (customers added in the Inbox). Opened from Results, or from a product's posts
 * with {@link #EXTRA_PRODUCT} to start one.
 */
public final class ExperimentsActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    public static final String EXTRA_PRODUCT = "product";
    private LinearLayout body;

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
        ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_arrow_back, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Back");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        head.addView(Ui.text(this, "Experiments", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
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
        String id = getIntent().getStringExtra(EXTRA_PRODUCT);
        if (savedInstanceState == null && id != null) {
            for (Product p : CampaignRunner.catalog(this).all()) {
                if (p.id.equals(id)) {
                    start(p);
                }
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    private String whatsapp() {
        Brand b = CampaignRunner.brands(this).current();
        return b == null ? "" : b.whatsapp;
    }

    /** Starts a new experiment of 3 versions for the product. */
    void start(Product p) {
        List<Experiment> all = Experiment.load(Experiment.file(this));
        long now = System.currentTimeMillis();
        all.add(Experiment.of(p, whatsapp(), now, now ^ new java.util.Random().nextLong()));
        try {
            Experiment.save(Experiment.file(this), all);
        } catch (IOException e) {
            Toast.makeText(this, "The experiment couldn't be saved.", Toast.LENGTH_SHORT).show();
        }
    }

    void draw() {
        body.removeAllViews();
        body.addView(Ui.text(this, "Post each version on its own day or page. Its link opens WhatsApp with a code; when"
                + " the customer messages you, add them in the Inbox and their code counts for that version.", 13, Ui.SUB, false),
                Ui.wide(this, 4));
        List<Experiment> all = Experiment.load(Experiment.file(this));
        List<ai.ibiko.marketing.Customer> customers = CustomerStore.of(this).all();
        for (int i = all.size() - 1; i >= 0; i--) {
            body.addView(card(all.get(i), customers), Ui.wide(this, 12));
        }
        List<Product> products = CampaignRunner.catalog(this).all();
        if (products.isEmpty()) {
            body.addView(Cards.emptyState(this, "No products yet", "Add a product, then test 3 versions of its post.",
                    "Add a product", v -> startActivity(new Intent(this, CatalogActivity.class))), Ui.wide(this, 12));
            return;
        }
        LinearLayout pick = Cards.box(this);
        pick.addView(Cards.label(this, "Start a test"));
        for (final Product p : products) {
            if (p.soldOut()) {
                continue;
            }
            TextView b = Ui.button(this, "Test 3 versions: " + p.name.trim(), false);
            b.setTag("experiment_start_" + p.id);
            b.setOnClickListener(v -> {
                start(p);
                draw();
            });
            pick.addView(b, Ui.wide(this, 8));
        }
        body.addView(pick, Ui.wide(this, 12));
    }

    private LinearLayout card(final Experiment e, List<ai.ibiko.marketing.Customer> customers) {
        e.count(customers);
        LinearLayout card = Cards.box(this);
        card.setTag("experiment_" + e.id);
        card.addView(Cards.label(this, e.product));
        TextView verdict = Ui.text(this, e.verdict(), 15, e.winner() != null ? Ui.GREEN : Ui.TEXT, true);
        verdict.setTag("experiment_verdict");
        card.addView(verdict, Ui.wide(this, 4));
        for (final Experiment.Version v : e.versions) {
            card.addView(Ui.text(this, v.angle + " · ref " + v.code + " · " + v.enquiries + " enquiries · " + v.sales + " sales"
                    + (v.revenue > 0 ? " · ₦" + String.format(java.util.Locale.US, "%,d", v.revenue) : ""), 13, Ui.ACCENT, true),
                    Ui.wide(this, 10));
            card.addView(Ui.text(this, v.text, 14, Ui.TEXT, false), Ui.wide(this, 4));
            LinearLayout row = new LinearLayout(this);
            TextView copy = Ui.button(this, "Copy", false);
            copy.setOnClickListener(x -> {
                ClipboardManager cm = getSystemService(ClipboardManager.class);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText(v.angle, v.text));
                }
                Toast.makeText(this, "Copied.", Toast.LENGTH_SHORT).show();
            });
            row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView share = Ui.button(this, "Share", false);
            share.setOnClickListener(x -> {
                try {
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, v.text), "Post with"));
                } catch (RuntimeException ignored) {
                    // nothing to share with
                }
            });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1f);
            sl.leftMargin = Ui.dp(this, 8);
            row.addView(share, sl);
            card.addView(row, Ui.wide(this, 6));
        }
        final MarketingMemory.Fact lesson = e.lesson(System.currentTimeMillis());
        if (lesson != null) {
            TextView keep = Ui.button(this, "Use this in the next plan", true);
            keep.setTag("experiment_keep");
            keep.setOnClickListener(x -> {
                try {
                    MarketingMemory.of(this).learn(lesson);
                    Toast.makeText(this, "Saved. The next plan uses it.", Toast.LENGTH_SHORT).show();
                } catch (IOException ex) {
                    Toast.makeText(this, "It couldn't be saved.", Toast.LENGTH_SHORT).show();
                }
            });
            card.addView(keep, Ui.wide(this, 10));
        }
        return card;
    }
}
