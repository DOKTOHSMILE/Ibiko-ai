package ai.ibiko.chat.ui;

import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.IOException;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * The business itself: its name, what it sells and who buys. Only the name is required. Products, posts and
 * networks are their own screens. Filled in again later, it edits the same business.
 */
public final class BusinessSetupActivity extends AppCompatActivity {
    /** Where the goal and budget are kept (the campaign planner reads the goal; the agent's caps the budget). */
    public static final String PREFS = "ibiko_business", GOAL = "goal", BUDGET = "budget", CITY = "city";
    /** Starts a new business instead of editing the current one. */
    public static final String EXTRA_NEW = "new_business";
    /** With {@link #EXTRA_NEW}: the new business is a client's, run for a fee. */
    public static final String EXTRA_CLIENT = "client_business";

    private LinearLayout body;
    private EditText name, sells, buyers, whatsapp, city, goal, budget, fee;
    private com.google.android.material.switchmaterial.SwitchMaterial client;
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

        // the frame (scroll, body) is res/layout/screen_business_setup.xml; the form is drawn into the body
        Screen s = Screen.of(this, ai.ibiko.R.layout.screen_business_setup);
        LinearLayout root = s.column();
        body = s.body;

        body.addView(Ui.text(this, "Only the name is required. Products and networks have their own screens.",
                14, Ui.SUB, false));

        name = field("Business name", "As customers should see it", brand.name, false);
        name.setTag("setup_name");
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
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
        body.addView(logoRow, Ui.wide(this, 12));
        showLogo();
        sells = field("What you sell (optional)", "Women's shoes and bags, made in Aba", brand.about, true);
        buyers = field("Who buys (optional)", "Working women in Lagos, 25 to 40", brand.audience, true);
        whatsapp = field("WhatsApp for orders (optional)", "+234 803 123 4567", brand.whatsapp, false);
        whatsapp.setInputType(InputType.TYPE_CLASS_PHONE);
        city = field("City or area (optional)", "Lekki, Lagos", p.getString(CITY, ""), false);
        goal = field("This month's goal (optional)", "30 new customers", p.getString(GOAL, ""), false);
        budget = field("Ad budget this month, in naira (optional)", "50000", p.getString(BUDGET, ""), false);
        Ui.money(budget);

        client = new com.google.android.material.switchmaterial.SwitchMaterial(this);
        client.setText("This is a client's business");
        client.setTextColor(Ui.TEXT);
        client.setMinHeight(Ui.dp(this, 48));
        client.setTag("setup_client");
        client.setChecked(brand.client || (getIntent().getBooleanExtra(EXTRA_NEW, false) && getIntent().getBooleanExtra(EXTRA_CLIENT, false)));
        body.addView(client, Ui.wide(this, 16));
        fee = field("What they pay you each month", "30000", brand.fee > 0 ? String.valueOf(brand.fee) : "", false);
        Ui.money(fee);
        fee.setTag("setup_fee");
        final android.view.View feeLabel = body.getChildAt(body.indexOfChild(fee) - 1);
        Runnable showFee = () -> {
            int shown = client.isChecked() ? android.view.View.VISIBLE : android.view.View.GONE;
            fee.setVisibility(shown);
            feeLabel.setVisibility(shown);
        };
        client.setOnCheckedChangeListener((b, on) -> showFee.run());
        showFee.run();

        TextView go = Ui.button(this, "Save", true);
        go.setTag("setup_save");
        go.setOnClickListener(v -> {
            if (save()) {
                finish();
            }
        });
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        int side = Ui.dp(this, 16);
        gp.leftMargin = side;
        gp.rightMargin = side;
        gp.topMargin = Ui.dp(this, 8);
        gp.bottomMargin = Ui.dp(this, 8);
        root.addView(go, gp);
        TabBar.attach(this, root, TabBar.HOME);
        setContentView(root);
        Ui.fitInsets(root);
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

    /** Saves the business and the goal; false (and says why) when the name is missing or it can't save. */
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
        brand.client = client.isChecked();
        try {
            brand.fee = t(fee).isEmpty() ? 0 : Long.parseLong(t(fee).replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            brand.fee = 0;
        }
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
