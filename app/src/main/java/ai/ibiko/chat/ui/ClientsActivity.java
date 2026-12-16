package ai.ibiko.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.TimeZone;

import ai.ibiko.marketing.ClientReport;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.DealStore;
import ai.ibiko.marketing.Workspace;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Sales;

/**
 * Clients and reports: the businesses the owner runs (their own and clients' for a fee), what clients pay each month,
 * and each business's monthly report, ready to send.
 */
public class ClientsActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    private LinearLayout body;
    private String shown;
    private int back;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        head.addView(Ui.back(this, v -> finish()));
        head.addView(Ui.text(this, "Clients and reports", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, null);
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
        List<Brand> all = CampaignRunner.brands(this).all();
        long fees = 0;
        int clients = 0;
        for (Brand b : all) {
            if (b.client) {
                clients++;
                fees += b.fee;
            }
        }
        body.addView(Cards.row(this,
                Cards.statTile(this, "Clients", String.valueOf(clients), clients == 1 ? "business" : "businesses"),
                Cards.statTile(this, "They pay you", Sales.naira(fees), "each month")), Ui.wide(this, 12));
        TextView add = Ui.button(this, "Add a client", true);
        add.setTag("clients_add");
        add.setOnClickListener(v -> startActivity(new Intent(this, BusinessSetupActivity.class)
                .putExtra(BusinessSetupActivity.EXTRA_NEW, true).putExtra(BusinessSetupActivity.EXTRA_CLIENT, true)));
        body.addView(add, Ui.wide(this, 8));
        if (all.isEmpty()) {
            return;
        }
        Brand pick = null;
        for (Brand b : all) {
            if (b.id.equals(shown)) {
                pick = b;
            }
        }
        if (pick == null) {
            pick = CampaignRunner.brands(this).current();
        }
        if (pick == null) {
            pick = all.get(0);
        }
        body.addView(Cards.label(this, "Monthly report for"), Ui.wide(this, 18));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        for (final Brand b : all) {
            String n = b.name.trim().isEmpty() ? "My business" : b.name.trim();
            android.view.View t = Choice.row(this, n + (b.client ? " \u00b7 Client" + (b.fee > 0 ? ", " + Sales.naira(b.fee) + " a month" : "")
                    : " \u00b7 Your own business"), b.id.equals(pick.id));
            t.setTag("clients_pick_" + b.id);
            t.setOnClickListener(v -> {
                shown = b.id;
                draw();
            });
            names.addView(t, Ui.wide(this, 6));
        }
        body.addView(names);
        LinearLayout months = new LinearLayout(this);
        String[] labels = {"This month", "Last month"};
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView m = Ui.button(this, labels[i], back == i);
            m.setTag("clients_month_" + i);
            m.setOnClickListener(v -> {
                back = k;
                draw();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMarginStart(i == 0 ? 0 : Ui.dp(this, 8));
            months.addView(m, lp);
        }
        body.addView(months, Ui.wide(this, 12));
        final String text = report(pick, back);
        LinearLayout card = Cards.box(this);
        TextView preview = Ui.text(this, text, 15, Ui.TEXT, false);
        preview.setTag("clients_report");
        preview.setLineSpacing(0, 1.15f);
        preview.setTextIsSelectable(true);
        card.addView(preview);
        body.addView(card, Ui.wide(this, 10));
        TextView send = Ui.button(this, "Send the report", true);
        send.setTag("clients_send");
        send.setOnClickListener(v -> {
            try {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text), "Send the report with"));
            } catch (RuntimeException e) {
                Toast.makeText(this, "It couldn't be sent.", Toast.LENGTH_SHORT).show();
            }
        });
        body.addView(send, Ui.wide(this, 8));
        final Brand edit = pick;
        TextView settings = Ui.button(this, "Edit this business", false);
        settings.setOnClickListener(v -> {
            try {
                CampaignRunner.brands(this).use(edit.id);
            } catch (IOException e) {
                return;
            }
            startActivity(new Intent(this, BusinessSetupActivity.class));
        });
        body.addView(settings, Ui.wide(this, 8));
    }

    /** One business's report for this month ({@code back} 0) or an earlier one, from its own workspace. */
    String report(Brand b, int back) {
        TimeZone zone = TimeZone.getDefault();
        long from = ClientReport.monthStart(System.currentTimeMillis(), back, zone);
        File files = getFilesDir();
        ClientReport r = ClientReport.build(b, CampaignRunner.store(this).all(),
                new Sales(Workspace.file(files, b, "sales.json")).all(),
                new CustomerStore(Workspace.file(files, b, "agent/customers.json")).all(),
                new DealStore(Workspace.file(files, b, "agent/deals.json")).all(), from, zone);
        return r.text(b.name);
    }
}
