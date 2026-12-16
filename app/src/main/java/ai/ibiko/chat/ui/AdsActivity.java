package ai.ibiko.chat.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import ai.ibiko.social.campaign.AdPlan;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.CampaignStudio;
import ai.ibiko.social.campaign.Results;

/**
 * Ads Studio: a campaign as paid ads on several networks at once. The person picks the networks and a total budget;
 * Ibiko writes each network's ad to its own limits, suggests who to target and shares the budget out (by what each
 * network's posts drew). Then each part is a tap to copy, the pictures go to the gallery, and the network's Ads Manager
 * opens, where the person sets it up and pays. Nothing is spent from here.
 */
public final class AdsActivity extends AppCompatActivity {
    static final String CAMPAIGN = "campaign";
    private LinearLayout body;
    private Campaign c;
    private final Map<AdPlan.Network, CheckBox> picks = new EnumMap<AdPlan.Network, CheckBox>(AdPlan.Network.class);
    private EditText budget, days, unit;

    static void open(android.app.Activity a, Campaign c) {
        a.startActivity(new Intent(a, AdsActivity.class).putExtra(CAMPAIGN, c.id));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        c = CampaignRunner.store(this).get(getIntent().getStringExtra(CAMPAIGN));
        if (c == null) {
            finish();
            return;
        }
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.setBackgroundColor(Ui.BG);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        body.setPadding(pad, pad, pad, pad);
        scroll.addView(body);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.RESULTS);
        setContentView(root);
        Ui.fitInsets(root);
        body.addView(Ui.text(this, "Run as paid ads", 24, Ui.TEXT, true));
        body.addView(Ui.text(this, "Ibiko writes each network's ad to its limits, suggests who to target and shares your budget"
                + " out. You set it up and pay in each network's own Ads Manager, opened from here: nothing is spent in Ibiko.",
                14, Ui.SUB, false), Ui.wide(this, 8));
        body.addView(Ui.text(this, "Networks", 15, Ui.TEXT, true), Ui.wide(this, 18));
        for (AdPlan.Network n : AdPlan.Network.values()) {
            CheckBox cb = new CheckBox(this);
            cb.setText(n.shown);
            cb.setTextColor(Ui.TEXT);
            cb.setChecked(n == AdPlan.Network.META || n == AdPlan.Network.GOOGLE);
            picks.put(n, cb);
            body.addView(cb);
        }
        body.addView(Ui.text(this, "Total budget, days, and the currency", 15, Ui.TEXT, true), Ui.wide(this, 14));
        LinearLayout row = new LinearLayout(this);
        budget = Ui.field(this, "e.g. 50000", "", false, false);
        Ui.money(budget);
        days = Ui.field(this, "7", "7", false, false);
        days.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        unit = Ui.field(this, "₦", "₦", false, false);
        row.addView(budget, new LinearLayout.LayoutParams(0, -2, 2f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginStart(Ui.dp(this, 8));
        row.addView(days, lp);
        LinearLayout.LayoutParams lu = new LinearLayout.LayoutParams(0, -2, 1f);
        lu.setMarginStart(Ui.dp(this, 8));
        row.addView(unit, lu);
        body.addView(row, Ui.wide(this, 6));
        TextView go = Ui.button(this, "Write the ads", true);
        go.setOnClickListener(v -> write(go));
        body.addView(go, Ui.wide(this, 16));
    }

    private void write(TextView go) {
        final List<AdPlan.Network> chosen = new ArrayList<AdPlan.Network>();
        for (Map.Entry<AdPlan.Network, CheckBox> e : picks.entrySet()) {
            if (e.getValue().isChecked()) {
                chosen.add(e.getKey());
            }
        }
        final long total = amount(budget);
        final int d = number(days, 7, 1, 365);
        if (chosen.isEmpty() || total <= 0) {
            Toast.makeText(this, chosen.isEmpty() ? "Pick at least one network." : "Enter the total budget.", Toast.LENGTH_SHORT).show();
            return;
        }
        final ai.ibiko.social.campaign.CampaignPlanner.Brain brain = CampaignStudio.brain(this);
        if (brain == null) {
            Toast.makeText(this, "Writing ads needs a brain: choose an API model, or download one for the phone.", Toast.LENGTH_LONG).show();
            return;
        }
        go.setEnabled(false);
        go.setText("Writing the ads…");
        final Map<AdPlan.Network, Integer> drew = drew();
        ai.ibiko.Background.job(() -> {
            final List<AdPlan.Ad> ads = AdPlan.make(c, chosen, total, drew, brain);
            runOnUiThread(() -> {
                go.setEnabled(true);
                go.setText("Write them again");
                show(ads, d);
            });
        }, "ibiko-ads").start();
    }

    /** What each network's posts drew in this campaign (Facebook's for Facebook & Instagram), for the budget split. */
    private Map<AdPlan.Network, Integer> drew() {
        Results r = CampaignRunner.results(this);
        Map<AdPlan.Network, Integer> out = new EnumMap<AdPlan.Network, Integer>(AdPlan.Network.class);
        for (Campaign.Item it : c.items) {
            if (it.state != Campaign.State.POSTED) {
                continue;
            }
            AdPlan.Network n = "x".equals(it.network) ? AdPlan.Network.X : "linkedin".equals(it.network) ? AdPlan.Network.LINKEDIN
                    : AdPlan.Network.META;
            out.merge(n, r.of(it.id).score(), Integer::sum);
        }
        return out;
    }

    private final List<android.view.View> shown = new ArrayList<android.view.View>();

    private void show(List<AdPlan.Ad> ads, int d) {
        for (android.view.View v : shown) {
            body.removeView(v);
        }
        shown.clear();
        if (ads.isEmpty()) {
            add(Ui.text(this, "No ad came back usable. Try again, or choose another model.", 14, Ui.SUB, false));
            return;
        }
        String u = unit.getText().toString().trim();
        TextView pics = Ui.text(this, "Save the campaign's pictures to the gallery", 15, Ui.ACCENT, true);
        pics.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
        pics.setOnClickListener(v -> savePictures());
        add(pics);
        for (final AdPlan.Ad ad : ads) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.round(this, Ui.SURFACE, 0, 18));
            int p = Ui.dp(this, 14);
            card.setPadding(p, p, p, p);
            card.addView(Ui.text(this, ad.network.shown, 17, Ui.TEXT, true));
            card.addView(Ui.text(this, u + String.format(java.util.Locale.US, "%,d", ad.budget) + " in all · about " + u
                    + String.format(java.util.Locale.US, "%,d", ad.budget / Math.max(1, d)) + " a day for " + d + " days", 13, Ui.SUB, false),
                    Ui.wide(this, 4));
            for (String h : ad.headlines) {
                card.addView(copyable("Headline", h), Ui.wide(this, 8));
            }
            card.addView(copyable("Main text", ad.text), Ui.wide(this, 8));
            if (!ad.description.isEmpty()) {
                card.addView(copyable("Description", ad.description), Ui.wide(this, 8));
            }
            card.addView(copyable("Button", ad.action), Ui.wide(this, 8));
            if (!ad.audience.isEmpty()) {
                card.addView(copyable("Audience", ad.audience), Ui.wide(this, 8));
            }
            TextView open = Ui.button(this, "Open " + ad.network.shown + " Ads Manager", false);
            open.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(ad.network.manager)));
                } catch (RuntimeException e) {
                    Toast.makeText(this, "No browser to open it in.", Toast.LENGTH_SHORT).show();
                }
            });
            card.addView(open, Ui.wide(this, 12));
            LinearLayout.LayoutParams cl = Ui.wide(this, 14);
            body.addView(card, cl);
            shown.add(card);
        }
    }

    private void add(android.view.View v) {
        body.addView(v);
        shown.add(v);
    }

    /** A part of the ad; a tap copies it. */
    private TextView copyable(final String what, final String words) {
        TextView t = Ui.text(this, what + " · tap to copy\n" + words, 14, Ui.TEXT, false);
        t.setOnClickListener(v -> {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(what, words));
                Toast.makeText(this, what + " copied.", Toast.LENGTH_SHORT).show();
            }
        });
        Ui.press(t);
        return t;
    }

    /** The campaign's pictures (drawn and the person's own) into the gallery, to pick in each Ads Manager. */
    private void savePictures() {
        final android.content.Context app = getApplicationContext();
        Toast.makeText(this, "Saving the pictures…", Toast.LENGTH_SHORT).show();
        ai.ibiko.Background.job(() -> {
            int n = 0;
            for (Campaign.Item it : c.items) {
                java.io.File main = CampaignRunner.pictureOf(app, c, it);
                for (java.io.File f : CampaignRunner.pictures(main, it)) {
                    n += f != null && f.isFile() && PostShareActivity.toGallery(app, f) ? 1 : 0;
                }
                if (n >= 20) {
                    break;
                }
            }
            final int saved = n;
            runOnUiThread(() -> Toast.makeText(app, saved + " pictures are in your gallery (Pictures › Ibiko).",
                    Toast.LENGTH_LONG).show());
        }, "ibiko-ads-pictures").start();
    }

    /** A budget as typed, however big (stored totals are long); 0 when there is none. Too big to hold is the most. */
    static long amount(android.widget.EditText f) {
        String t = f.getText().toString().replaceAll("[,\\s]", "").trim();
        if (!t.matches("\\d+")) {
            return 0;
        }
        try {
            return Long.parseLong(t);
        } catch (NumberFormatException tooBig) {
            return Long.MAX_VALUE / 1000; // still a budget, shared out without overflowing
        }
    }

    static int number(android.widget.EditText f, int fallback, int least, int most) {
        try {
            String t = f.getText().toString().trim();
            int n = t.isEmpty() ? fallback : Integer.parseInt(t);
            return Math.max(least, Math.min(most, n));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
