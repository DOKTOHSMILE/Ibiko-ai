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

import java.io.File;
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
    private com.google.android.material.switchmaterial.SwitchMaterial client;
    private RadioGroup voice;
    private Brand brand;
    private TextView logoRow;
    private static final int LOGO = 7411;

    /** The business's logo file: its own once saved, a draft until then. */
    private File logo() {
        return brand.id.isEmpty() ? new File(getCacheDir(), "new-business-logo.png")
                : ai.ibiko.social.campaign.CampaignArt.brandLogo(this, brand.id);
    }

    private void showLogo() {
        boolean has = logo().isFile();
        logoRow.setText(has ? "Business logo: added \u00b7 view or change" : "Add your business logo (optional)");
        logoRow.setContentDescription(has ? "Business logo added. View it, change the space around it or remove it" : "Add your business logo");
    }

    private void pickLogo() {
        try {
            startActivityForResult(new android.content.Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*"), LOGO);
        } catch (android.content.ActivityNotFoundException e) {
            startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).setType("image/*"), LOGO);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request != LOGO || result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final android.net.Uri uri = data.getData();
        final File out = logo();
        ai.ibiko.Background.job(() -> {
            boolean ok = ai.ibiko.social.campaign.CampaignArt.keepLogoAt(getApplicationContext(), uri, out);
            runOnUiThread(() -> {
                if (!ok) {
                    Toast.makeText(this, "That picture couldn't be read.", Toast.LENGTH_SHORT).show();
                }
                showLogo();
                if (ok) {
                    LogoViewer.show(this, out, this::pickLogo, this::showLogo);
                }
            });
        }, "ibiko-business-logo").start();
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        Brand now = getIntent().getBooleanExtra(EXTRA_NEW, false) ? null : CampaignRunner.brands(this).current();
        brand = now == null ? new Brand() : now;
        if (saved == null && brand.id.isEmpty()) {
            ai.ibiko.social.campaign.CampaignArt.removeLogo(logo()); // a logo left from a business never saved
        }
        android.content.SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, pad, pad, Ui.dp(this, 32));
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.HOME);
        setContentView(root);
        Ui.fitInsets(root);

        body.addView(Ui.text(this, "Set up your business", 19, Ui.TEXT, true));
        body.addView(Ui.text(this, "Five short steps. Ibiko uses these to plan posts that sell; you approve everything before it goes out.",
                14, Ui.SUB, false), Ui.wide(this, 6));

        step("1. Your business");
        name = field("Business name, spelled as customers should see it", "E.g. Ada's Shoes", brand.name, false);
        name.setTag("setup_name");
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        body.addView(Ui.text(this, "It goes on your posts and pictures. You can change it here any time.", 12, Ui.SUB, false),
                Ui.wide(this, 4));
        logoRow = Ui.button(this, "", false);
        logoRow.setTag("setup_logo");
        logoRow.setOnClickListener(v -> {
            File f = logo();
            if (f.isFile()) {
                LogoViewer.show(this, f, this::pickLogo, this::showLogo);
            } else {
                pickLogo();
            }
        });
        body.addView(logoRow, Ui.wide(this, 10));
        showLogo();
        sells = field("What you sell", "E.g. Women's shoes and bags, made in Aba", brand.about, true);
        buyers = field("Who buys", "E.g. Working women in Lagos, 25 to 40", brand.audience, true);
        whatsapp = field("WhatsApp number for orders, with + and country code", "E.g. +234 803 123 4567", brand.whatsapp, false);
        whatsapp.setInputType(InputType.TYPE_CLASS_PHONE);
        city = field("City or area you serve", "E.g. Lekki, Lagos; nationwide delivery", p.getString(CITY, ""), false);
        client = new com.google.android.material.switchmaterial.SwitchMaterial(this);
        client.setText("A client's business: I run it for them");
        client.setTextColor(Ui.TEXT);
        client.setMinHeight(Ui.dp(this, 48));
        client.setTag("setup_client");
        client.setChecked(brand.client || (getIntent().getBooleanExtra(EXTRA_NEW, false) && getIntent().getBooleanExtra(EXTRA_CLIENT, false)));
        body.addView(client, Ui.wide(this, 12));
        fee = field("What they pay you each month, in naira", "E.g. 30000", brand.fee > 0 ? String.valueOf(brand.fee) : "", false);
        Ui.money(fee);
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
        Ui.money(budget);

        step("4. How you talk");
        voice = new RadioGroup(this);
        String[] voices = {"Standard English", "Nigerian English"};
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
            name.setError("Give your business a name, as customers should see it");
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
            File draft = new File(getCacheDir(), "new-business-logo.png");
            CampaignRunner.brands(this).put(brand);
            CampaignRunner.brands(this).use(brand.id);
            if (draft.isFile()) { // a logo picked before the business had its id
                File to = ai.ibiko.social.campaign.CampaignArt.brandLogo(this, brand.id);
                to.getParentFile().mkdirs();
                draft.renameTo(to);
                new File(draft.getPath() + ".pad").renameTo(new File(to.getPath() + ".pad"));
            }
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
