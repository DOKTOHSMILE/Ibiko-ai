package ai.ibiko.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/**
 * Setting up the business in one place: what it is and who buys, its first product, the goal and monthly budget,
 * how it talks, then a network to post to, and "Plan my first week". Filled in again later, it edits the same business.
 */
public final class BusinessSetupActivity extends AppCompatActivity {
    /** Where the goal and budget are kept (the campaign planner reads the goal; the agent's caps the budget). */
    public static final String PREFS = "ibiko_business", GOAL = "goal", BUDGET = "budget", CITY = "city";
    /** Starts a new business instead of editing the current one. */
    public static final String EXTRA_NEW = "new_business";
    /** With {@link #EXTRA_NEW}: the new business is a client's, run for a fee. */
    public static final String EXTRA_CLIENT = "client_business";

    private LinearLayout body;
    private EditText name, sells, buyers, whatsapp, city, product, price, goal, budget, colours, fee;
    private android.widget.Switch client;
    private RadioGroup voice;
    private Brand brand;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        Brand now = getIntent().getBooleanExtra(EXTRA_NEW, false) ? null : CampaignRunner.brands(this).current();
        brand = now == null ? new Brand() : now;
        android.content.SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, pad, pad, Ui.dp(this, 32));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.HOME);
        setContentView(root);
        Ui.fitInsets(root);

        body.addView(Ui.text(this, "Set up your business", 19, Ui.TEXT, true));
        body.addView(Ui.text(this, "Five short steps. Ibiko uses these to plan posts that sell; you approve everything before it goes out.",
                14, Ui.SUB, false), Ui.wide(this, 6));

        step("1. Your business");
        name = field("Business name", "E.g. Ada's Shoes", brand.name, false);
        sells = field("What you sell", "E.g. Women's shoes and bags, made in Aba", brand.about, true);
        buyers = field("Who buys", "E.g. Working women in Lagos, 25 to 40", brand.audience, true);
        whatsapp = field("WhatsApp number for orders", "E.g. 0803 123 4567", brand.whatsapp, false);
        whatsapp.setInputType(InputType.TYPE_CLASS_PHONE);
        city = field("City or area you serve", "E.g. Lekki, Lagos; nationwide delivery", p.getString(CITY, ""), false);
        client = new android.widget.Switch(this);
        client.setText("A client's business: I run it for them");
        client.setTextColor(Ui.TEXT);
        client.setMinHeight(Ui.dp(this, 48));
        client.setTag("setup_client");
        client.setChecked(brand.client || (getIntent().getBooleanExtra(EXTRA_NEW, false) && getIntent().getBooleanExtra(EXTRA_CLIENT, false)));
        body.addView(client, Ui.wide(this, 12));
        fee = field("What they pay you each month, in naira", "E.g. 30000", brand.fee > 0 ? String.valueOf(brand.fee) : "", false);
        fee.setInputType(InputType.TYPE_CLASS_NUMBER);
        fee.setTag("setup_fee");
        body.addView(Ui.text(this, "A client's customers, deals and sales are kept apart from yours.", 12, Ui.SUB, false),
                Ui.wide(this, 4));

        step("2. Your first product");
        product = field("Product name", "E.g. Leather block heels", "", false);
        price = field("Price", "E.g. ₦18,000", "", false);
        body.addView(Ui.text(this, "Add photos, stock and more products later in Products.", 12, Ui.SUB, false), Ui.wide(this, 4));

        step("3. Goal and budget");
        goal = field("What you want this month", "E.g. 30 new customers, or sell ₦500,000", p.getString(GOAL, ""), false);
        budget = field("Monthly budget for ads, in naira (0 if none)", "E.g. 50000", p.getString(BUDGET, ""), false);
        budget.setInputType(InputType.TYPE_CLASS_NUMBER);

        step("4. How you talk");
        voice = new RadioGroup(this);
        String[] voices = {"Standard English", "Nigerian English", "Pidgin"};
        int nigerian = 0;
        for (int i = 0; i < voices.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(voices[i]);
            r.setTextColor(Ui.TEXT);
            r.setId(android.view.View.generateViewId());
            if (i == 1) {
                nigerian = r.getId();
            }
            r.setMinHeight(Ui.dp(this, 48));
            voice.addView(r);
            if (brand.voice.toLowerCase(java.util.Locale.ROOT).contains(voices[i].toLowerCase(java.util.Locale.ROOT).split(" ")[0])) {
                voice.check(r.getId());
            }
        }
        if (voice.getCheckedRadioButtonId() == -1) {
            voice.check(nigerian);
        }
        body.addView(voice, Ui.wide(this, 6));
        colours = field("Brand colours (optional)", "E.g. #7B2CBF, gold", brand.colours, false);

        step("5. Where to post");
        body.addView(Ui.text(this, "Connect your Facebook Page (its ID and key) or sign in to a network. You can do this now or later.",
                14, Ui.SUB, false), Ui.wide(this, 6));
        TextView connect = Ui.button(this, "Connect a network", false);
        connect.setOnClickListener(v -> startActivity(new Intent(this, SettingsSocialActivity.class)));
        body.addView(connect, Ui.wide(this, 8));

        TextView go = Ui.button(this, "Save and plan my first week", true);
        go.setTag("setup_save");
        go.setOnClickListener(v -> {
            if (save()) {
                startActivity(new Intent(this, CampaignWizardActivity.class));
                finish();
            }
        });
        body.addView(go, Ui.wide(this, 24));
    }

    private void step(String title) {
        TextView t = Ui.text(this, title, 17, Ui.TEXT, true);
        body.addView(t, Ui.wide(this, 24));
    }

    private EditText field(String label, String hint, String value, boolean multi) {
        EditText e = Ui.field(this, hint, value, false, multi);
        e.setId(android.view.View.generateViewId());
        TextView l = Ui.text(this, label, 13, Ui.SUB, true);
        l.setLabelFor(e.getId());
        body.addView(l, Ui.wide(this, 12));
        body.addView(e, Ui.wide(this, 4));
        return e;
    }

    private static String t(EditText e) {
        return e.getText().toString().trim();
    }

    /** Saves the business, the product and the goal; false (and says why) when the name is missing or it can't save. */
    boolean save() {
        if (t(name).isEmpty()) {
            name.setError("Give your business a name");
            name.requestFocus();
            return false;
        }
        brand.name = t(name);
        brand.about = t(sells);
        brand.audience = t(buyers);
        brand.whatsapp = t(whatsapp);
        brand.colours = t(colours);
        brand.client = client.isChecked();
        try {
            brand.fee = t(fee).isEmpty() ? 0 : Long.parseLong(t(fee).replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            brand.fee = 0;
        }
        RadioButton picked = findViewById(voice.getCheckedRadioButtonId());
        brand.voice = voiceLine(picked == null ? "" : picked.getText().toString(), brand.voice);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(GOAL, t(goal)).putString(BUDGET, t(budget))
                .putString(CITY, t(city)).apply();
        try {
            CampaignRunner.brands(this).put(brand);
            CampaignRunner.brands(this).use(brand.id);
            if (!t(product).isEmpty()) {
                Product p = new Product();
                p.id = "p" + System.currentTimeMillis();
                p.name = t(product);
                p.price = t(price);
                CampaignRunner.catalog(this).put(p);
            }
            return true;
        } catch (IOException e) {
            Toast.makeText(this, "Not saved: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** The brand's voice with the chosen language first, keeping anything else the owner wrote about their tone. */
    public static String voiceLine(String language, String old) {
        String rest = old == null ? "" : old.replaceAll("(?i)^(standard english|nigerian english|pidgin)[.;,]?\\s*", "").trim();
        if (language.isEmpty()) {
            return rest;
        }
        return language + (rest.isEmpty() ? "" : ". " + rest);
    }
}
