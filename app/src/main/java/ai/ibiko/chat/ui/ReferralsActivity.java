package ai.ibiko.chat.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Newsletter;
import ai.ibiko.marketing.Referrals;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.WhatsApp;

/**
 * Keep customers coming back: referral links with the rewards owed, and the newsletter for customers who agreed to get
 * news (by email in one message, or on WhatsApp one at a time). Opened from the Inbox.
 */
public final class ReferralsActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    static final String REWARD = "referral_reward";
    private LinearLayout body;
    private CustomerStore store;
    private SharedPreferences prefs;
    private String news = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        store = CustomerStore.of(this);
        prefs = getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        if (savedInstanceState != null) {
            news = savedInstanceState.getString("news", "");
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
        head.addView(Ui.text(this, "Referrals and news", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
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

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("news", news);
    }

    private Brand brand() {
        return CampaignRunner.brands(this).current();
    }

    String reward() {
        String r = prefs.getString(REWARD, "");
        return r == null || r.trim().isEmpty() ? Referrals.DEFAULT_REWARD : r.trim();
    }

    void draw() {
        body.removeAllViews();
        List<Customer> all = store.all();
        body.addView(referrals(all), Ui.wide(this, 4));
        body.addView(newsletter(all), Ui.wide(this, 12));
    }

    private LinearLayout referrals(List<Customer> all) {
        LinearLayout card = Cards.box(this);
        card.setTag("referrals");
        card.addView(Cards.label(this, "Referrals"));
        card.addView(Ui.text(this, "Customers who bought get their own link to pass on. When a friend who came through it"
                + " buys, they get your reward: " + reward() + ".", 13, Ui.SUB, false), Ui.wide(this, 4));
        TextView change = Ui.button(this, "Change the reward", false);
        change.setTag("referral_reward");
        change.setOnClickListener(v -> editReward());
        card.addView(change, Ui.wide(this, 8));
        List<Referrals.Row> board = Referrals.board(all);
        for (final Referrals.Row r : board) {
            TextView line = Ui.text(this, Referrals.line(r), 14, Ui.TEXT, false);
            line.setTag("referral_" + r.who.id);
            card.addView(line, Ui.wide(this, 10));
            if (r.owed() > 0) {
                TextView give = Ui.button(this, "Reward given", true);
                give.setTag("referral_give_" + r.who.id);
                give.setOnClickListener(v -> {
                    r.who.rewarded++;
                    save(r.who);
                    draw();
                });
                card.addView(give, Ui.wide(this, 6));
            }
        }
        int invited = 0;
        for (final Customer c : all) {
            if (c.stage.ordinal() < Customer.Stage.PAID.ordinal() || c.phone.trim().isEmpty() || invited >= 10) {
                continue;
            }
            invited++;
            TextView invite = Ui.button(this, "Invite " + who(c) + " to refer friends", false);
            invite.setTag("referral_invite_" + c.id);
            invite.setOnClickListener(v -> invite(c));
            card.addView(invite, Ui.wide(this, 8));
        }
        if (board.isEmpty() && invited == 0) {
            card.addView(Ui.text(this, "Once you record a sale in the Inbox, you can invite that customer here.", 13, Ui.SUB,
                    false), Ui.wide(this, 8));
        }
        return card;
    }

    private LinearLayout newsletter(List<Customer> all) {
        LinearLayout card = Cards.box(this);
        card.setTag("newsletter");
        card.addView(Cards.label(this, "Newsletter"));
        final List<Customer> audience = Newsletter.audience(all);
        final List<String> emails = Newsletter.emails(audience);
        card.addView(Ui.text(this, audience.isEmpty()
                ? "Nobody has agreed to get news yet. When a customer says yes, tick \"Agreed to get news\" on their card in the Inbox."
                : audience.size() + (audience.size() == 1 ? " customer has" : " customers have") + " agreed to get news. Only they get it;"
                        + " anyone who replies STOP is taken off.", 13, Ui.SUB, false), Ui.wide(this, 4));
        if (audience.isEmpty()) {
            return card;
        }
        if (news.isEmpty()) {
            Brand b = brand();
            List<String> products = new ArrayList<String>();
            for (Product p : CampaignRunner.catalog(this).all()) {
                if (!p.soldOut()) {
                    products.add(p.name);
                }
            }
            news = Newsletter.draft(b == null ? "" : b.name, products);
        }
        final EditText words = Ui.field(this, "The newsletter", news, false, true);
        words.setTag("news_text");
        words.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(android.text.Editable s) {
                news = s.toString();
            }
        });
        card.addView(words, Ui.wide(this, 8));
        if (!emails.isEmpty()) {
            TextView mail = Ui.button(this, "Send by email (" + emails.size() + ")", true);
            mail.setTag("news_email");
            mail.setOnClickListener(v -> email(emails));
            card.addView(mail, Ui.wide(this, 8));
        }
        for (final Customer c : audience) {
            if (c.phone.trim().isEmpty()) {
                continue;
            }
            TextView wa = Ui.button(this, "Send on WhatsApp to " + who(c), false);
            wa.setTag("news_wa_" + c.id);
            wa.setOnClickListener(v -> whatsapp(c, news));
            card.addView(wa, Ui.wide(this, 8));
        }
        return card;
    }

    private static String who(Customer c) {
        return c.name.trim().isEmpty() ? c.phone.trim() : c.name.trim();
    }

    private void editReward() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        final EditText reward = Ui.field(this, "Reward (e.g. ₦1,000 off)", reward(), false, false);
        box.addView(reward);
        new AlertDialog.Builder(this).setTitle("The reward for a friend who buys").setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    prefs.edit().putString(REWARD, reward.getText().toString().trim()).apply();
                    draw();
                }).setNegativeButton("Cancel", null).show();
    }

    void invite(Customer c) {
        Brand b = brand();
        String link = Referrals.link(b == null ? "" : b.whatsapp, c);
        if (link == null) {
            Toast.makeText(this, "Add your business's WhatsApp number in Brand first.", Toast.LENGTH_SHORT).show();
            return;
        }
        whatsapp(c, Referrals.invite(c, b == null ? "" : b.name, reward(), link));
    }

    private void whatsapp(Customer c, String text) {
        String link = WhatsApp.link(c.phone, text);
        if (link == null) {
            Toast.makeText(this, "That number doesn't look right.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "WhatsApp couldn't be opened.", Toast.LENGTH_SHORT).show();
            return;
        }
        c.said(text, System.currentTimeMillis());
        save(c);
    }

    private void email(List<String> to) {
        Intent mail = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                .putExtra(Intent.EXTRA_BCC, to.toArray(new String[0]))
                .putExtra(Intent.EXTRA_SUBJECT, "News from " + (brand() == null ? "us" : brand().name))
                .putExtra(Intent.EXTRA_TEXT, news);
        try {
            startActivity(mail);
        } catch (RuntimeException e) {
            Toast.makeText(this, "No email app is set up.", Toast.LENGTH_SHORT).show();
        }
    }

    private void save(Customer c) {
        try {
            store.put(c);
        } catch (IOException e) {
            Toast.makeText(this, "The customer couldn't be saved.", Toast.LENGTH_SHORT).show();
        }
    }
}
