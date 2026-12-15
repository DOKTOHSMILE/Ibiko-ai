package ai.ibiko.chat.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.List;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Inbox;
import ai.ibiko.marketing.Readiness;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.ReplyDraft;
import ai.ibiko.social.campaign.SalesBot;
import ai.ibiko.social.campaign.WhatsApp;

/**
 * The Inbox tab: customer cards (All, Leads readiest first, Messages) with the 9 stages and readiness, follow-ups for
 * stalled customers to approve, and Comments from the social pages. Nothing is sent by Ibiko: an approved reply opens
 * in the owner's own WhatsApp, ready to send.
 */
public class InboxActivity extends TabsActivity {
    @Override
    protected String startTab() {
        return TabBar.INBOX;
    }

    /** The page itself: the screen's own code, shown in the tab screen's pager. */
    static final class Page extends TabPage {
        Page(TabsActivity host) {
            super(host, TabBar.INBOX);
        }

        private LinearLayout body;
        private Inbox.Tab tab = Inbox.Tab.ALL;
        private CustomerStore store;

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            Ui.init(this);
            store = CustomerStore.of(this);
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(Ui.BG);
            int pad = Ui.dp(this, 16);
            TextView title = Ui.text(this, "Inbox", 19, Ui.TEXT, true);
            title.setPadding(pad, Ui.dp(this, 16), pad, Ui.dp(this, 4));
            if (host.closable(this)) { // its own screen: a back arrow before the title
                LinearLayout top = new LinearLayout(this);
                top.setGravity(Gravity.CENTER_VERTICAL);
                top.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), 0, 0);
                top.addView(Ui.back(this, v -> finish()));
                title.setPadding(0, 0, pad, 0);
                top.addView(title);
                root.addView(top);
            } else {
                root.addView(title);
            }
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 4));
            TextView add = Ui.button(this, "Add a customer", false);
            add.setTag("inbox_add");
            add.setOnClickListener(v -> edit(null));
            head.addView(add, new LinearLayout.LayoutParams(0, -2, 1.4f));
            TextView find = Ui.button(this, "Find", false);
            find.setTag("inbox_prospect");
            find.setContentDescription("Find customers");
            find.setOnClickListener(v -> startActivity(new Intent(this, ProspectorActivity.class)));
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, -2, 1f);
            fl.leftMargin = Ui.dp(this, 8);
            head.addView(find, fl);
            TextView refer = Ui.button(this, "Refer", false);
            refer.setTag("inbox_referrals");
            refer.setContentDescription("Referrals and newsletter");
            refer.setOnClickListener(v -> startActivity(new Intent(this, ReferralsActivity.class)));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1f);
            rl.leftMargin = Ui.dp(this, 8);
            head.addView(refer, rl);
            root.addView(head);
            body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(pad, 0, pad, Ui.dp(this, 24));
            ScrollView scroll = new ScrollView(this);
            scroll.addView(body);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
            setContentView(root);
        }

        @Override
        protected void onResume() {
            super.onResume();
            draw();
        }

        /** One switch, no settings: WhatsApp chats come into the Inbox, or a card offers to bring them in. */
        private void whatsapp() {
            if (!ai.ibiko.marketing.WhatsAppInbox.on(this)) {
                LinearLayout card = Cards.actionCard(this, "WhatsApp", "Bring your WhatsApp chats in here: each new person"
                        + " becomes a customer, and Ibiko helps you reply and follow up. Group chats are never read.",
                        "Bring in WhatsApp chats", v -> {
                            ai.ibiko.marketing.WhatsAppInbox.set(this, true);
                            if (!ai.ibiko.social.campaign.WhatsAppChats.allowed(this)) {
                                ai.ibiko.social.campaign.WhatsAppChats.ask(this);
                            }
                            draw();
                        });
                card.setTag("inbox_whatsapp_on");
                body.addView(card, Ui.wide(this, 12));
            } else if (!ai.ibiko.social.campaign.WhatsAppChats.allowed(this)) {
                LinearLayout card = Cards.actionCard(this, "WhatsApp", "One step left: allow Ibiko to see notifications, so"
                        + " new WhatsApp messages can reach your Inbox.", "Allow", v -> ai.ibiko.social.campaign.WhatsAppChats.ask(this));
                card.setTag("inbox_whatsapp_allow");
                body.addView(card, Ui.wide(this, 12));
            } else {
                TextView off = Ui.text(this, "WhatsApp chats come in here automatically · Turn off", 13, Ui.SUB, false);
                off.setTag("inbox_whatsapp_off");
                off.setMinHeight(Ui.dp(this, 48));
                off.setGravity(Gravity.CENTER_VERTICAL);
                off.setOnClickListener(v -> {
                    ai.ibiko.marketing.WhatsAppInbox.set(this, false);
                    draw();
                });
                body.addView(off, Ui.wide(this, 4));
            }
        }

        void draw() {
            body.removeAllViews();
            LinearLayout chips = new LinearLayout(this);
            for (final Inbox.Tab t : Inbox.Tab.values()) {
                TextView chip = Ui.oneLine(Ui.text(this, t.shown, 14, t == tab ? Ui.TEXT : Ui.SUB, t == tab));
                chip.setTag("inbox_" + t.name().toLowerCase(java.util.Locale.ROOT));
                chip.setGravity(Gravity.CENTER);
                chip.setMinHeight(Ui.dp(this, 48));
                chip.setBackground(Ui.round(this, t == tab ? Ui.CARD_ON : Ui.CARD, Ui.BORDER, 22));
                chip.setOnClickListener(v -> {
                    tab = t;
                    draw();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.rightMargin = Ui.dp(this, 6);
                chips.addView(chip, lp);
            }
            body.addView(chips, Ui.wide(this, 8));

            if (tab == Inbox.Tab.COMMENTS) {
                body.addView(Cards.actionCard(this, "Comments", "Comments and messages from your Facebook and Instagram posts,"
                        + " with replies to approve.", "Open comments", v -> startActivity(SocialActivity.leads(this, null))),
                        Ui.wide(this, 12));
                return;
            }
            whatsapp();
            List<Customer> all = store.all();
            long now = System.currentTimeMillis();
            if (tab != Inbox.Tab.MESSAGES) {
                for (final Readiness.Stalled s : Readiness.stalled(all, now, null)) {
                    String who = s.customer.name.trim().isEmpty() ? s.customer.phone : s.customer.name.trim();
                    LinearLayout card = Cards.actionCard(this, "Follow up", who + " · quiet " + (s.quietMs / 86_400_000L) + " days\n"
                            + "Likely reason: " + s.objection + "\n\nDraft: " + s.followUp, "Approve and open WhatsApp",
                            v -> send(s.customer, s.followUp));
                    card.setTag("follow_up");
                    body.addView(card, Ui.wide(this, 12));
                }
            }
            List<String> channels = Inbox.channels(all);
            if (!channels.contains(from)) {
                from = "";
            }
            if (channels.size() > 1) {
                body.addView(fromRow(channels), Ui.wide(this, 4));
            }
            List<Customer> shown = Inbox.list(all, tab, from);
            if (shown.isEmpty() && !from.isEmpty()) {
                body.addView(Ui.text(this, "No one from " + from + " here.", 14, Ui.SUB, false), Ui.wide(this, 12));
                return;
            }
            if (shown.isEmpty()) {
                body.addView(Cards.emptyState(this, tab == Inbox.Tab.LEADS ? "No open leads" : "No customers yet",
                        "When someone messages you on WhatsApp, add them here and paste what they said. Ibiko tracks how ready they"
                                + " are to buy and drafts your replies.", "Add a customer", v -> edit(null)), Ui.wide(this, 12));
                return;
            }
            List<Customer> ordered = new java.util.ArrayList<Customer>(shown);
            ordered.sort((x, y) -> Boolean.compare(ai.ibiko.marketing.Mood.UNHAPPY.equals(ai.ibiko.marketing.Mood.of(y)),
                    ai.ibiko.marketing.Mood.UNHAPPY.equals(ai.ibiko.marketing.Mood.of(x)))); // complaints first, order kept
            for (final Customer c : ordered) {
                body.addView(card(c), Ui.wide(this, 10));
            }
        }

        /** "" for every channel, or one of {@link Inbox#channels}. */
        private String from = "";

        /** Where they came from: Everywhere, WhatsApp, Posts, Ads and tests, Referrals. Scrolls sideways on a narrow phone. */
        private android.view.View fromRow(List<String> channels) {
            LinearLayout row = new LinearLayout(this);
            List<String> all = new java.util.ArrayList<String>();
            all.add("");
            all.addAll(channels);
            for (final String ch : all) {
                boolean on = ch.equals(from);
                TextView chip = Ui.text(this, ch.isEmpty() ? "Everywhere" : ch, 13, on ? Ui.TEXT : Ui.SUB, on);
                chip.setTag("from_" + (ch.isEmpty() ? "all" : ch.toLowerCase(java.util.Locale.ROOT).replace(' ', '_')));
                chip.setGravity(Gravity.CENTER);
                chip.setMinHeight(Ui.dp(this, 48));
                chip.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
                chip.setBackground(Ui.round(this, on ? Ui.CARD_ON : Ui.CARD, Ui.BORDER, 22));
                chip.setContentDescription("Show customers from " + (ch.isEmpty() ? "everywhere" : ch) + (on ? ", selected" : ""));
                chip.setOnClickListener(v -> {
                    from = ch;
                    draw();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(this, 6);
                row.addView(chip, lp);
            }
            android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setTag("inbox_from");
            scroll.addView(row);
            return scroll;
        }

        private LinearLayout card(final Customer c) {
            LinearLayout card = Cards.box(this);
            card.setTag("customer_" + c.id);
            String mood = ai.ibiko.marketing.Mood.of(c);
            if (!mood.isEmpty()) {
                boolean bad = ai.ibiko.marketing.Mood.UNHAPPY.equals(mood);
                TextView chip = Ui.text(this, mood, 12, bad ? 0xFF0E0E14 : Ui.TEXT, true);
                chip.setTag("mood_" + c.id);
                chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3));
                chip.setBackground(Ui.round(this, bad ? Ui.AMBER : Ui.CARD_ON, 0, 12));
                chip.setContentDescription("Mood: " + mood);
                LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2);
                ml.bottomMargin = Ui.dp(this, 6);
                card.addView(chip, ml);
            }
            card.addView(Ui.text(this, Inbox.card(c), 15, Ui.TEXT, false));
            LinearLayout row = new LinearLayout(this);
            TextView reply = Ui.button(this, "They wrote…", true);
            reply.setTag("customer_reply");
            reply.setOnClickListener(v -> heard(c));
            row.addView(reply, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView sold = Ui.button(this, c.stage.ordinal() >= Customer.Stage.PAID.ordinal() ? "Sold again" : "Sold", false);
            sold.setTag("customer_sold");
            sold.setOnClickListener(v -> sold(c));
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1f);
            sl.leftMargin = Ui.dp(this, 8);
            row.addView(sold, sl);
            TextView more = Ui.button(this, "Edit", false);
            more.setOnClickListener(v -> edit(c));
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -2, 1f);
            ml.leftMargin = Ui.dp(this, 8);
            row.addView(more, ml);
            card.addView(row, Ui.wide(this, 10));
            TextView source = Ui.button(this, c.product.trim().isEmpty() ? "Find a product for them" : "Find “" + c.product.trim() + "” elsewhere", false);
            source.setTag("customer_source");
            source.setOnClickListener(v -> startActivity(DealsActivity.forCustomer(this, c.id, c.product)));
            card.addView(Ui.oneLine(source), Ui.wide(this, 8));
            return card;
        }

        private void save(Customer c) {
            try {
                store.put(c);
            } catch (IOException e) {
                Toast.makeText(this, "The customer couldn't be saved.", Toast.LENGTH_SHORT).show();
            }
        }

        /** Add or change a customer card. */
        void edit(final Customer given) {
            final Customer c = given == null ? new Customer() : given;
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(this, 20);
            box.setPadding(p, Ui.dp(this, 8), p, 0);
            final EditText name = Ui.field(this, "Name", c.name, false, false);
            final EditText phone = Ui.field(this, "WhatsApp number", c.phone, false, false);
            phone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
            final EditText area = Ui.field(this, "Area (e.g. Yaba)", c.area, false, false);
            final EditText product = Ui.field(this, "What they want", c.product, false, false);
            final EditText said = Ui.field(this, "What they said (paste it)", "", false, true);
            final EditText email = Ui.field(this, "Email (optional)", c.email, false, false);
            email.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            final android.widget.CheckBox optIn = new android.widget.CheckBox(this);
            optIn.setText("Agreed to get news");
            optIn.setTextColor(Ui.TEXT);
            optIn.setChecked(c.optIn);
            optIn.setTag("customer_opt_in");
            final android.widget.CheckBox notFit = new android.widget.CheckBox(this);
            notFit.setText("Not a fit (won't buy: leave them out of Leads and follow-ups)");
            notFit.setTextColor(Ui.TEXT);
            notFit.setChecked(c.notFit);
            notFit.setTag("customer_not_fit");
            box.addView(name);
            box.addView(phone, Ui.wide(this, 6));
            box.addView(area, Ui.wide(this, 6));
            box.addView(product, Ui.wide(this, 6));
            box.addView(email, Ui.wide(this, 6));
            box.addView(optIn, Ui.wide(this, 6));
            if (given != null) {
                box.addView(notFit, Ui.wide(this, 2));
            }
            if (given == null) {
                box.addView(said, Ui.wide(this, 6));
            }
            new AlertDialog.Builder(this).setTitle(given == null ? "Add a customer" : "Edit customer").setView(box)
                    .setPositiveButton("Save", (d, w) -> {
                        long now = System.currentTimeMillis();
                        Customer known = given == null ? store.byPhone(phone.getText().toString()) : null;
                        Customer t = known != null ? known : c;
                        if (t.id.isEmpty()) {
                            t.id = Inbox.newId(now, phone.getText().toString());
                            t.at = now;
                            t.lastAt = now;
                            t.source = "WhatsApp";
                        }
                        t.name = name.getText().toString().trim();
                        t.phone = phone.getText().toString().trim();
                        t.area = area.getText().toString().trim();
                        t.product = product.getText().toString().trim();
                        t.email = email.getText().toString().trim();
                        t.optIn = optIn.isChecked();
                        if (given != null) {
                            t.notFit = notFit.isChecked();
                        }
                        t.heard(said.getText().toString(), now);
                        save(t);
                        draw();
                    }).setNegativeButton("Cancel", null).show();
        }

        /** The customer's new message: added to their card, then a reply drafted for approval. */
        private void heard(final Customer c) {
            final EditText said = Ui.field(this, "Paste what they wrote", "", false, true);
            LinearLayout box = new LinearLayout(this);
            int p = Ui.dp(this, 20);
            box.setPadding(p, Ui.dp(this, 8), p, 0);
            box.addView(said, new LinearLayout.LayoutParams(-1, -2));
            new AlertDialog.Builder(this).setTitle("What did they write?").setView(box)
                    .setPositiveButton("Draft a reply", (d, w) -> {
                        final String text = said.getText().toString();
                        c.heard(text, System.currentTimeMillis());
                        save(c);
                        draw();
                        draft(c, text);
                    }).setNegativeButton("Cancel", null).show();
        }

        private void draft(final Customer c, final String message) {
            final android.content.Context app = getApplicationContext();
            Toast.makeText(this, "Drafting…", Toast.LENGTH_SHORT).show();
            ai.ibiko.Background.run("ibiko-inbox-draft", () -> {
                Brand b = CampaignRunner.brands(app).current();
                List<Product> products = CampaignRunner.catalog(app).all();
                SalesBot.Draft dr = null;
                try {
                    dr = ReplyDraft.draft(ai.ibiko.social.campaign.CampaignStudio.brain(app), b, products, "", message);
                } catch (RuntimeException ignored) {
                    // shown as not drafted
                }
                final SalesBot.Draft got = dr;
                runOnUiThread(() -> {
                    if (isFinishing()) {
                        return;
                    }
                    if (got == null) {
                        new AlertDialog.Builder(this).setTitle("No draft").setMessage("Ibiko couldn't draft a reply. Check that an AI"
                                + " model is set up in Settings.").setPositiveButton("OK", null).show();
                        return;
                    }
                    approve(c, got.reply, got.handover);
                });
            });
        }

        /** The draft to approve (and change) before it opens in WhatsApp. */
        private void approve(final Customer c, String text, boolean handover) {
            final EditText words = Ui.field(this, "Reply", text, false, true);
            LinearLayout box = new LinearLayout(this);
            int p = Ui.dp(this, 20);
            box.setPadding(p, Ui.dp(this, 8), p, 0);
            box.addView(words, new LinearLayout.LayoutParams(-1, -2));
            new AlertDialog.Builder(this).setTitle(handover ? "Check this one yourself" : "Approve the reply").setView(box)
                    .setPositiveButton("Open in WhatsApp", (d, w) -> send(c, words.getText().toString()))
                    .setNegativeButton("Cancel", null).show();
        }

        /** Opens the approved words in the owner's WhatsApp to this customer, and notes them on the card. */
        void send(Customer c, String text) {
            String link = WhatsApp.link(c.phone, text);
            Intent open = link != null ? new Intent(Intent.ACTION_VIEW, Uri.parse(link))
                    : new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
            try {
                startActivity(link != null ? open : Intent.createChooser(open, "Send with"));
            } catch (RuntimeException e) {
                Toast.makeText(this, "WhatsApp couldn't be opened.", Toast.LENGTH_SHORT).show();
                return;
            }
            c.said(text, System.currentTimeMillis());
            save(c);
        }

        private void sold(final Customer c) {
            final EditText amount = Ui.field(this, "Amount paid (₦)", "", false, false);
            amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            LinearLayout box = new LinearLayout(this);
            int p = Ui.dp(this, 20);
            box.setPadding(p, Ui.dp(this, 8), p, 0);
            box.addView(amount, new LinearLayout.LayoutParams(-1, -2));
            new AlertDialog.Builder(this).setTitle("Record the sale").setView(box)
                    .setPositiveButton("Save", (d, w) -> {
                        long n = 0;
                        try {
                            n = Long.parseLong(amount.getText().toString().replaceAll("\\D", ""));
                        } catch (NumberFormatException ignored) {
                            // recorded without an amount
                        }
                        c.bought(n, System.currentTimeMillis());
                        save(c);
                        draw();
                    }).setNegativeButton("Cancel", null).show();
        }
    }
}
