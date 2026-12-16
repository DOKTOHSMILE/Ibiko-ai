package ai.ibiko.chat.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Prospector;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/**
 * The Prospector, opened from the Inbox: opportunity alerts and customer insight from the owner's own customers, and
 * two web searches (people asking for the product; other sellers and their prices). It only finds: the owner decides
 * whom to contact.
 */
public final class ProspectorActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    private LinearLayout body;
    private List<Prospector.Find> demand, rivals;
    private boolean searching;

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
        head.addView(Ui.text(this, "Find customers", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.INBOX);
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    private Product lead() {
        for (Product p : CampaignRunner.catalog(this).all()) {
            if (!p.soldOut()) {
                return p;
            }
        }
        return null;
    }

    void draw() {
        body.removeAllViews();
        List<ai.ibiko.marketing.Customer> customers = CustomerStore.of(this).all();
        long now = System.currentTimeMillis();
        section("Opportunity alerts", "prospect_alerts", Prospector.alerts(customers, CampaignRunner.catalog(this).all(), now),
                "Nothing needs you today. Alerts appear when a customer is ready to buy, goes quiet, or is due to buy again.");
        section("Customer insight", "prospect_insight", Prospector.insight(customers),
                "Add customers in the Inbox and Ibiko shows what they have in common.");
        final Product p = lead();
        final String city = getSharedPreferences(BusinessSetupActivity.PREFS, MODE_PRIVATE).getString(BusinessSetupActivity.CITY, "");
        if (p == null) {
            body.addView(Cards.emptyState(this, "Add a product to search", "Demand finding and competitor radar search the web"
                    + " for your product.", "Add a product", v -> startActivity(new Intent(this, CatalogActivity.class))),
                    Ui.wide(this, 12));
            return;
        }
        section("People asking for " + p.name.trim(), "prospect_demand", demand,
                "Search the web for people asking where to buy it" + (city.isEmpty() ? "." : " in " + city + "."));
        section("Other sellers", "prospect_rivals", rivals, "See who else sells it and at what price.");
        TextView go = Ui.button(this, searching ? "Searching…" : "Search the web for " + p.name.trim(), true);
        go.setTag("prospect_search");
        go.setEnabled(!searching);
        go.setOnClickListener(v -> search(p, city));
        body.addView(go, Ui.wide(this, 12));
        body.addView(Ui.text(this, "Ibiko only finds them. Reply to people yourself, from your own account.", 12, Ui.SUB, false),
                Ui.wide(this, 6));
    }

    private void section(String title, String tag, List<Prospector.Find> finds, String none) {
        LinearLayout card = Cards.box(this);
        card.setTag(tag);
        card.addView(Cards.label(this, title));
        if (finds == null || finds.isEmpty()) {
            card.addView(Ui.text(this, none, 14, Ui.SUB, false), Ui.wide(this, 6));
        } else {
            for (final Prospector.Find f : finds) {
                TextView t = Ui.text(this, f.title + "\n" + f.detail, 14, Ui.TEXT, false);
                if (!f.url.isEmpty()) {
                    t.setTextColor(Ui.ACCENT);
                    t.setOnClickListener(v -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(f.url)));
                        } catch (RuntimeException ignored) {
                            // no browser
                        }
                    });
                }
                card.addView(t, Ui.wide(this, 8));
            }
        }
        body.addView(card, Ui.wide(this, 12));
    }

    private void search(final Product p, final String city) {
        searching = true;
        draw();
        final android.content.Context app = getApplicationContext();
        final long price = parse(p.price);
        new Thread(() -> {
            final ai.ibiko.net.WebSearch.Settings web = new ai.ibiko.connect.ConnectorStore(app).webSearch();
            ai.ibiko.marketing.ResearchAgent.Search s =
                    (q, most) -> ai.ibiko.net.WebSearch.search(q, ai.ibiko.connect.Connectors.https(), web, most);
            final List<Prospector.Find> d = Prospector.demand(p.name, city, s);
            final List<Prospector.Find> r = Prospector.competitors(p.name, city, price, s);
            runOnUiThread(() -> {
                searching = false;
                demand = d.isEmpty() ? new ArrayList<Prospector.Find>() : d;
                rivals = r;
                if (!isFinishing()) {
                    draw();
                    if (d.isEmpty() && r.isEmpty()) {
                        android.widget.Toast.makeText(this, "Nothing found. Check web search in Settings › Web and services.",
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                }
            });
        }, "prospector").start();
    }

    private static long parse(String s) {
        String d = s == null ? "" : s.replaceAll("[^0-9]", "");
        return d.isEmpty() || d.length() > 12 ? 0 : Long.parseLong(d);
    }
}
