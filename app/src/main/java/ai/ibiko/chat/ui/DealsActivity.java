package ai.ibiko.chat.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.List;

import ai.ibiko.marketing.Customer;
import ai.ibiko.marketing.CustomerStore;
import ai.ibiko.marketing.Deal;
import ai.ibiko.marketing.DealStore;
import ai.ibiko.marketing.PriceSites;
import ai.ibiko.social.campaign.WhatsApp;

/**
 * Deals the owner brokers. A customer wants something; the owner looks it up on Jiji, Jumia, Konga and the rest, keeps
 * the listings here (private), sets a margin and sends the customer an offer at their own price, with no supplier,
 * site or listing in it. Then the deal goes through its stages: agreed, paid in, supplier paid, delivered.
 */
public class DealsActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    static final String DEAL = "deal", PRODUCT = "product", CUSTOMER = "customer";

    private DealStore store;
    private LinearLayout body;
    private String dealId;

    /** The deals list. */
    public static Intent intent(Context c) {
        return new Intent(c, DealsActivity.class);
    }

    /** One deal, opened straight to its page. */
    public static Intent open(Context c, String dealId) {
        return new Intent(c, DealsActivity.class).putExtra(DEAL, dealId);
    }

    /** A new deal for a customer who wants a product. */
    public static Intent forCustomer(Context c, String customerId, String product) {
        return new Intent(c, DealsActivity.class).putExtra(CUSTOMER, customerId).putExtra(PRODUCT, product);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        store = DealStore.of(this);
        dealId = saved != null ? saved.getString(DEAL) : getIntent().getStringExtra(DEAL);
        if (dealId == null && saved == null && getIntent().hasExtra(CUSTOMER)) {
            dealId = start(getIntent().getStringExtra(PRODUCT), getIntent().getStringExtra(CUSTOMER));
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        head.addView(Ui.back(this, v -> finish()));
        head.addView(Ui.text(this, "Deals", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        ScrollView scroll = new ScrollView(this);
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
        ai.ibiko.marketing.MarketWorker.keep(this); // the 6-hourly marketplace check for open deals
        draw();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(DEAL, dealId);
    }

    /** A new deal, saved; its id (null when it couldn't be saved). */
    String start(String product, String customerId) {
        Deal d = new Deal();
        long now = System.currentTimeMillis();
        d.id = "d" + now;
        d.product = product == null ? "" : product.trim();
        d.customerId = customerId == null ? "" : customerId;
        d.marginPercent = getSharedPreferences("ibiko", MODE_PRIVATE).getFloat("deal_margin", 10f);
        d.at = d.lastAt = now;
        try {
            store.put(d);
            return d.id;
        } catch (IOException e) {
            Toast.makeText(this, "The deal couldn't be saved.", Toast.LENGTH_SHORT).show();
            return null;
        }
    }

    void draw() {
        body.removeAllViews();
        Deal d = dealId == null ? null : store.get(dealId);
        if (d == null) {
            dealId = null;
            list();
        } else {
            deal(d);
        }
    }

    // ---- the list

    private void list() {
        TextView add = Ui.button(this, "New deal", true);
        add.setTag("deal_new");
        add.setOnClickListener(v -> ask());
        body.addView(add, Ui.wide(this, 8));
        List<Deal> all = store.all();
        if (all.isEmpty()) {
            body.addView(Cards.emptyState(this, "No deals yet",
                    "When a customer wants something you don't stock, start a deal: Ibiko finds it on Jiji, Jumia, Konga "
                            + "and more, adds your margin and writes the offer. The supplier stays private to you.",
                    null, null), Ui.wide(this, 16));
            return;
        }
        for (Deal x : all) {
            LinearLayout card = Cards.box(this);
            card.addView(Cards.label(this, x.stage.shown));
            card.addView(Ui.text(this, x.product.isEmpty() ? "(no product)" : x.product, 16, Ui.TEXT, true));
            Customer c = customer(x);
            String line = (c == null ? "" : c.name + " · ") + x.offers.size() + " listing" + (x.offers.size() == 1 ? "" : "s")
                    + (x.cost() > 0 ? " · profit " + Deal.naira(x.profit()) : "");
            card.addView(Ui.text(this, line, 13, Ui.SUB, false));
            if (x.quiet(System.currentTimeMillis())) {
                card.addView(Ui.text(this, "Needs a nudge: " + x.nudge(), 13, Ui.AMBER, true), Ui.wide(this, 4));
            }
            card.setTag("deal_" + x.id);
            card.setOnClickListener(v -> {
                dealId = x.id;
                draw();
            });
            Ui.press(card);
            body.addView(card, Ui.wide(this, 10));
        }
    }

    private void ask() {
        final EditText what = Ui.field(this, "What does the customer want? e.g. iPhone 12 128GB", "", false, false);
        new AlertDialog.Builder(this).setTitle("New deal").setView(pad(what))
                .setPositiveButton("Start", (dlg, w) -> {
                    String p = what.getText().toString().trim();
                    if (p.isEmpty()) {
                        return;
                    }
                    dealId = start(p, null);
                    draw();
                }).setNegativeButton("Cancel", null).show();
    }

    // ---- one deal

    private void deal(final Deal d) {
        TextView all = Ui.text(this, "‹ All deals", 14, Ui.ACCENT, true);
        all.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        all.setOnClickListener(v -> {
            dealId = null;
            draw();
        });
        body.addView(all);
        body.addView(Ui.text(this, d.product, 20, Ui.TEXT, true));
        Customer c = customer(d);
        body.addView(Ui.text(this, (c == null ? "No customer linked" : "For " + c.name) + " · " + d.stage.shown, 13, Ui.SUB, false));

        // find it
        body.addView(Cards.label(this, "Find it on"), Ui.wide(this, 18));
        LinearLayout row = null;
        for (int i = 0; i < PriceSites.SITES.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                body.addView(row, Ui.wide(this, 8));
            }
            final String site = PriceSites.SITES[i][0];
            TextView b = Ui.oneLine(Ui.button(this, site, false));
            b.setTag("site_" + site.toLowerCase(java.util.Locale.ROOT).replace(' ', '_'));
            b.setOnClickListener(v -> startActivity(SourceBrowserActivity.intent(this, d.id, site)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % 2 == 1) {
                lp.leftMargin = Ui.dp(this, 8);
            }
            row.addView(b, lp);
        }
        if (PriceSites.SITES.length % 2 == 1 && row != null) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        if (d.stage == Deal.Stage.SOURCING) {
            body.addView(Ui.text(this, watchLine(d, System.currentTimeMillis()), 13, Ui.SUB, false), Ui.wide(this, 10));
            TextView check = Ui.button(this, "Check now", false);
            check.setTag("deal_check_now");
            check.setOnClickListener(v -> {
                boolean on = ai.ibiko.marketing.MarketWorker.now(this, d.id);
                Toast.makeText(this, on ? "Checking Jiji, Jumia and Konga. New listings show up here." : "Couldn't start the check. Try again.",
                        Toast.LENGTH_SHORT).show();
            });
            body.addView(check, Ui.wide(this, 6));
        }

        // what was found
        body.addView(Cards.label(this, "Listings (only you see these)"), Ui.wide(this, 18));
        if (d.offers.isEmpty()) {
            body.addView(Ui.text(this, "Open a site, find the product, open one listing and tap “Add this listing”.",
                    14, Ui.SUB, false), Ui.wide(this, 6));
        }
        Deal.Offer src = d.source();
        long typical = d.typical();
        for (int i = 0; i < d.offers.size(); i++) {
            final int at = i;
            Deal.Offer o = d.offers.get(i);
            LinearLayout card = Cards.box(this);
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(Ui.text(this, Deal.naira(o.price), 18, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
            if (o == src) {
                top.addView(Cards.chip(this, d.chosen == at ? "Buying" : "Best", Cards.Tone.OK));
            } else if (d.tooCheap(o)) {
                top.addView(Cards.chip(this, "Too cheap: check", Cards.Tone.WARN));
            }
            card.addView(top);
            card.addView(Ui.text(this, o.title, 14, Ui.TEXT, false));
            String meta = o.site + (o.found ? " · found by Ibiko" : "") + (o.condition.isEmpty() ? "" : " · " + o.condition) + (o.seller.isEmpty() ? "" : " · " + o.seller);
            card.addView(Ui.text(this, meta, 12, Ui.SUB, false));
            LinearLayout acts = new LinearLayout(this);
            TextView use = Ui.button(this, "Buy from this", false);
            use.setOnClickListener(v -> {
                d.chosen = at;
                save(d);
            });
            acts.addView(use, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView open = Ui.button(this, "Open", false);
            open.setOnClickListener(v -> view(o.url));
            LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(0, -2, 1f);
            ol.leftMargin = Ui.dp(this, 8);
            acts.addView(open, ol);
            TextView drop = Ui.button(this, "Remove", false);
            drop.setOnClickListener(v -> {
                if (!o.url.isEmpty() && !d.dismissed.contains(o.url)) {
                    d.dismissed.add(o.url); // the background check won't bring it back
                }
                d.offers.remove(at);
                if (d.chosen == at) {
                    d.chosen = -1;
                } else if (d.chosen > at) {
                    d.chosen--;
                }
                save(d);
            });
            acts.addView(drop, ol);
            card.addView(acts, Ui.wide(this, 8));
            if (o.listed > 0 && o.listed != o.price) {
                card.addView(Ui.text(this, "Listed at " + Deal.naira(o.listed) + ", agreed " + Deal.naira(o.price), 12, Ui.GREEN, true), Ui.wide(this, 6));
            }
            LinearLayout talk = new LinearLayout(this);
            TextView ask = Ui.button(this, o.asked > 0 ? "Ask again" : "Ask seller", false);
            ask.setTag("offer_ask_" + at);
            ask.setOnClickListener(v -> askSeller(d, o));
            talk.addView(ask, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView newPrice = Ui.button(this, "New price", false);
            newPrice.setTag("offer_price_" + at);
            newPrice.setOnClickListener(v -> newPrice(d, o));
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
            nl.leftMargin = Ui.dp(this, 8);
            talk.addView(newPrice, nl);
            card.addView(talk, Ui.wide(this, 8));
            body.addView(card, Ui.wide(this, 8));
        }
        if (typical > 0 && d.offers.size() >= 2) {
            body.addView(Ui.text(this, "Typical price: " + Deal.naira(typical), 13, Ui.SUB, false), Ui.wide(this, 6));
        }

        // your price
        body.addView(Cards.label(this, "Your price"), Ui.wide(this, 18));
        LinearLayout tiles = Cards.row(this,
                Cards.statTile(this, "Cost", d.cost() > 0 ? Deal.naira(d.cost()) : "–", "private"),
                Cards.statTile(this, "Customer pays", d.cost() > 0 ? Deal.naira(d.quoted > 0 ? d.quoted : d.price()) : "–",
                        d.quoted > 0 ? "offered" : "with margin"),
                Cards.statTile(this, "Your profit", d.cost() > 0 ? Deal.naira(d.profit()) : "–", ""));
        body.addView(tiles, Ui.wide(this, 8));
        TextView margin = Ui.button(this, "Margin: " + trim(d.marginPercent) + "%" + (d.marginFixed > 0 ? " + " + Deal.naira(d.marginFixed) : ""), false);
        margin.setTag("deal_margin");
        margin.setOnClickListener(v -> margin(d));
        body.addView(margin, Ui.wide(this, 8));

        // offer it
        if (d.cost() > 0) {
            TextView pitch = Ui.button(this, c == null ? "Copy the offer" : "Send the offer to " + first(c.name), true);
            pitch.setTag("deal_pitch");
            pitch.setOnClickListener(v -> pitch(d, c));
            body.addView(pitch, Ui.wide(this, 12));
            body.addView(Ui.text(this, d.pitch(c == null ? "" : c.name, business()), 13, Ui.SUB, false), Ui.wide(this, 6));

            // one find, more buyers
            List<Customer> more = d.prospects(CustomerStore.of(this).all());
            body.addView(Cards.label(this, more.isEmpty() ? "Others who asked for this: none yet" : "Others who asked for this"),
                    Ui.wide(this, 18));
            for (int i = 0; i < Math.min(8, more.size()); i++) {
                final Customer p = more.get(i);
                LinearLayout line = new LinearLayout(this);
                line.setGravity(Gravity.CENTER_VERTICAL);
                String wanted = (p.product + " " + p.interest).trim();
                LinearLayout who = new LinearLayout(this);
                who.setOrientation(LinearLayout.VERTICAL);
                who.addView(Ui.text(this, p.name.isEmpty() ? p.phone : p.name, 15, Ui.TEXT, true));
                who.addView(Ui.oneLine(Ui.text(this, "Wanted: " + wanted, 12, Ui.SUB, false)));
                line.addView(who, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView send = Ui.button(this, "Send offer", false);
                send.setTag("prospect_" + p.id);
                send.setOnClickListener(v -> offerTo(d, p));
                line.addView(send, new LinearLayout.LayoutParams(-2, -2));
                body.addView(line, Ui.wide(this, 8));
            }
            if (!d.pitchedTo.isEmpty()) {
                body.addView(Ui.text(this, "Also offered to " + d.pitchedTo.size() + " other customer" + (d.pitchedTo.size() == 1 ? "" : "s") + ".",
                        13, Ui.SUB, false), Ui.wide(this, 6));
            }
            TextView share = Ui.button(this, "Share as a post or status", false);
            share.setTag("deal_post");
            share.setOnClickListener(v -> {
                try {
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, d.post(business())), "Share with"));
                } catch (RuntimeException e) {
                    Toast.makeText(this, "Nothing to share with.", Toast.LENGTH_SHORT).show();
                }
            });
            body.addView(share, Ui.wide(this, 10));
        }

        // where it is, and the safe next step
        body.addView(Cards.label(this, "Stage: " + d.stage.shown), Ui.wide(this, 18));
        if (d.quiet(System.currentTimeMillis())) {
            LinearLayout nudge = Cards.box(this);
            nudge.setTag("deal_nudge");
            nudge.addView(Cards.chip(this, "Gone quiet", Cards.Tone.WARN), new LinearLayout.LayoutParams(-2, -2));
            nudge.addView(Ui.text(this, d.nudge(), 15, Ui.TEXT, true), Ui.wide(this, 6));
            if (d.followUp("") != null) {
                TextView remind = Ui.button(this, "Send a reminder", true);
                remind.setTag("deal_remind");
                remind.setOnClickListener(v -> remind(d));
                nudge.addView(remind, Ui.wide(this, 10));
            }
            body.addView(nudge, Ui.wide(this, 8));
        }
        if (d.paidIn > 0 || d.paidOut > 0) {
            body.addView(Cards.row(this,
                    Cards.statTile(this, "Customer paid", d.paidIn > 0 ? Deal.naira(d.paidIn) : "–", ""),
                    Cards.statTile(this, "You paid", d.paidOut > 0 ? Deal.naira(d.paidOut) : "–", ""),
                    Cards.statTile(this, "Profit", Deal.naira(d.realProfit()), d.paidIn > 0 && d.paidOut > 0 ? "made" : "so far")),
                    Ui.wide(this, 8));
        }
        if (d.receiptReady()) {
            TextView receipt = Ui.button(this, "Send the customer a receipt", false);
            receipt.setTag("deal_receipt");
            receipt.setOnClickListener(v -> {
                Customer buyer = customer(d);
                send(buyer, d.receipt(buyer == null ? "" : buyer.name, business(), java.util.TimeZone.getDefault()),
                        "Send the receipt with");
            });
            body.addView(receipt, Ui.wide(this, 8));
        }
        final Deal.Stage to = d.next();
        if (to != null) {
            LinearLayout next = Cards.box(this);
            next.addView(Cards.label(this, "Before “" + to.shown + "”"));
            for (String check : Deal.checks(to)) {
                TextView line = Ui.checkLine(this, check, false, 14);
                line.setTextColor(Ui.TEXT);
                next.addView(line, Ui.wide(this, 4));
            }
            TextView go = Ui.button(this, "Done: " + to.shown.toLowerCase(java.util.Locale.ROOT), true);
            go.setTag("deal_next");
            go.setOnClickListener(v -> step(d, to));
            next.addView(go, Ui.wide(this, 10));
            body.addView(next, Ui.wide(this, 8));
        }
        if (d.stage != Deal.Stage.DELIVERED && d.stage != Deal.Stage.CANCELLED) {
            TextView off = Ui.button(this, "Call it off", false);
            off.setOnClickListener(v -> {
                d.step(Deal.Stage.CANCELLED, 0, System.currentTimeMillis());
                save(d);
            });
            body.addView(off, Ui.wide(this, 8));
        }
        TextView del = Ui.text(this, "Delete this deal", 14, Ui.CORAL, true);
        del.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 12));
        del.setOnClickListener(v -> {
            try {
                store.remove(d.id);
            } catch (IOException ignored) {
                // stays listed
            }
            dealId = null;
            draw();
        });
        body.addView(del);
    }

    private void margin(final Deal d) {
        final EditText pct = Ui.field(this, "Percent, e.g. 10", trim(d.marginPercent), false, false);
        pct.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText fixed = Ui.field(this, "Plus a fixed amount in naira (optional)", d.marginFixed > 0 ? String.valueOf(d.marginFixed) : "", false, false);
        Ui.money(fixed);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(pct);
        box.addView(fixed, Ui.wide(this, 8));
        new AlertDialog.Builder(this).setTitle("Your margin").setView(pad(box))
                .setPositiveButton("Save", (dlg, w) -> {
                    try {
                        d.marginPercent = Math.max(0, Double.parseDouble(pct.getText().toString().trim()));
                    } catch (NumberFormatException ignored) {
                        // keeps the old one
                    }
                    String f = fixed.getText().toString().replaceAll("\\D", "");
                    d.marginFixed = f.isEmpty() ? 0 : Long.parseLong(f);
                    d.quoted = 0; // a new margin is a new price
                    getSharedPreferences("ibiko", MODE_PRIVATE).edit().putFloat("deal_margin", (float) d.marginPercent).apply();
                    save(d);
                }).setNegativeButton("Cancel", null).show();
    }

    /** Messages the seller on WhatsApp (asking for their number first when the deal doesn't have it). */
    void askSeller(final Deal d, final Deal.Offer o) {
        if (WhatsApp.link(o.phone, "x") == null) {
            final EditText phone = Ui.field(this, "The seller's WhatsApp number (from the listing)", o.phone, false, false);
            phone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
            new AlertDialog.Builder(this).setTitle("Ask the seller").setView(pad(phone))
                    .setPositiveButton("Next", (dlg, w) -> {
                        o.phone = phone.getText().toString().trim();
                        if (WhatsApp.link(o.phone, "x") == null) {
                            Toast.makeText(this, "That isn't a phone number.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        askSeller(d, o);
                    }).setNegativeButton("Cancel", null).show();
            return;
        }
        String link = WhatsApp.link(o.phone, d.ask(o));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "WhatsApp couldn't be opened.", Toast.LENGTH_SHORT).show();
            return;
        }
        o.asked = System.currentTimeMillis();
        save(d);
    }

    /** The seller agreed a lower price. */
    private void newPrice(final Deal d, final Deal.Offer o) {
        final EditText amount = Ui.field(this, "The price the seller agreed (₦)", "", false, false);
        Ui.money(amount);
        new AlertDialog.Builder(this).setTitle("New price from the seller").setView(pad(amount))
                .setPositiveButton("Save", (dlg, w) -> {
                    String n = amount.getText().toString().replaceAll("\\D", "");
                    if (!n.isEmpty()) {
                        d.agreed(o, Long.parseLong(n));
                        save(d);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    /** Takes the next step; money steps ask the amount (the expected one filled in). */
    void step(final Deal d, final Deal.Stage to) {
        long expect = d.expected(to);
        if (expect <= 0 && to != Deal.Stage.PAID_IN && to != Deal.Stage.SUPPLIER_PAID) {
            stepped(d, to, 0);
            return;
        }
        final EditText amount = Ui.field(this, to == Deal.Stage.PAID_IN ? "What the customer paid you (₦)" : "What you paid the seller (₦)",
                expect > 0 ? String.valueOf(expect) : "", false, false);
        amount.setTag("deal_amount");
        Ui.money(amount);
        new AlertDialog.Builder(this).setTitle(to.shown).setView(pad(amount))
                .setPositiveButton("Save", (dlg, w) -> {
                    String n = amount.getText().toString().replaceAll("\\D", "");
                    stepped(d, to, n.isEmpty() ? 0 : Long.parseLong(n));
                }).setNegativeButton("Cancel", null).show();
    }

    /** Records the step: the customer's payment on their card, the delivery as a sale (once). */
    void stepped(Deal d, Deal.Stage to, long amount) {
        long now = System.currentTimeMillis();
        boolean wasSold = d.soldAt > 0;
        d.step(to, amount, now);
        Customer c = customer(d);
        if (to == Deal.Stage.PAID_IN && amount > 0 && c != null) {
            c.bought(amount, now);
            try {
                CustomerStore.of(this).put(c);
            } catch (IOException ignored) {
                // the deal still holds it
            }
        }
        if (to == Deal.Stage.DELIVERED && !wasSold) {
            ai.ibiko.social.campaign.Sales.Sale sale = new ai.ibiko.social.campaign.Sales.Sale();
            sale.at = now;
            sale.amount = d.paidIn > 0 ? d.paidIn : d.quoted > 0 ? d.quoted : d.price();
            sale.item = "deal:" + d.id;
            try {
                ai.ibiko.social.campaign.CampaignRunner.sales(this).add(sale);
                Toast.makeText(this, "Delivered. " + Deal.naira(sale.amount) + " counted in your sales.", Toast.LENGTH_SHORT).show();
            } catch (IOException e) {
                Toast.makeText(this, "The sale couldn't be counted.", Toast.LENGTH_SHORT).show();
            }
        }
        save(d);
    }

    /** Sends this deal's offer to another customer who asked for it, at the same price. */
    void offerTo(Deal d, Customer p) {
        if (d.quoted <= 0) {
            d.quoted = d.price();
        }
        String text = d.pitch(p.name, business());
        String link = WhatsApp.link(p.phone, text);
        if (link == null) {
            Toast.makeText(this, "No WhatsApp number for " + first(p.name) + ".", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "WhatsApp couldn't be opened.", Toast.LENGTH_SHORT).show();
            return;
        }
        long now = System.currentTimeMillis();
        p.said(text, now);
        try {
            CustomerStore.of(this).put(p);
        } catch (IOException ignored) {
            // the deal still records it
        }
        d.pitchedTo.add(p.id);
        save(d);
    }

    private void pitch(Deal d, Customer c) {
        d.quoted = d.price();
        String text = d.pitch(c == null ? "" : c.name, business());
        if (d.stage == Deal.Stage.SOURCING) {
            d.stage = Deal.Stage.QUOTED;
        }
        save(d);
        String link = c == null ? null : WhatsApp.link(c.phone, text);
        try {
            if (link != null) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
                c.said(text, System.currentTimeMillis());
                CustomerStore.of(this).put(c);
            } else {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text), "Send the offer with"));
            }
        } catch (RuntimeException | IOException e) {
            Toast.makeText(this, "The offer couldn't be sent.", Toast.LENGTH_SHORT).show();
        }
    }

    /** Sends the customer a friendly reminder (on WhatsApp when their number is known); the deal counts as touched. */
    private void remind(Deal d) {
        Customer c = customer(d);
        String text = d.followUp(c == null ? "" : c.name);
        if (text == null) {
            return;
        }
        save(d);
        send(c, text, "Send the reminder with");
    }

    /** Sends the customer a message: on WhatsApp when their number is known, else through any app. */
    private void send(Customer c, String text, String title) {
        if (text == null) {
            return;
        }
        String link = c == null ? null : WhatsApp.link(c.phone, text);
        try {
            if (link != null) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
                c.said(text, System.currentTimeMillis());
                CustomerStore.of(this).put(c);
            } else {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text), title));
            }
        } catch (RuntimeException | IOException e) {
            Toast.makeText(this, "It couldn't be sent.", Toast.LENGTH_SHORT).show();
        }
    }

    private void save(Deal d) {
        d.lastAt = System.currentTimeMillis();
        try {
            store.put(d);
        } catch (IOException e) {
            Toast.makeText(this, "The deal couldn't be saved.", Toast.LENGTH_SHORT).show();
        }
        draw();
    }

    private void view(String url) {
        if (url == null || url.isEmpty()) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "The listing couldn't be opened.", Toast.LENGTH_SHORT).show();
        }
    }

    private Customer customer(Deal d) {
        return d.customerId.isEmpty() ? null : CustomerStore.of(this).get(d.customerId);
    }

    /** The owner's business name, signed under the offer ("" when none is set up). */
    private String business() {
        try {
            List<ai.ibiko.social.campaign.Brand> bs = ai.ibiko.social.campaign.CampaignRunner.brands(this).all();
            return bs.isEmpty() ? "" : bs.get(0).name;
        } catch (RuntimeException e) {
            return "";
        }
    }

    private View pad(View v) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        int s = Ui.dp(this, 20);
        p.setPadding(s, Ui.dp(this, 8), s, 0);
        p.addView(v);
        return p;
    }

    static String first(String name) {
        String n = name == null ? "" : name.trim();
        return n.isEmpty() ? "them" : n.split("\\s+")[0];
    }

    static String trim(double d) {
        return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    /** When the marketplaces were last checked for this deal, in plain words. */
    static String watchLine(Deal d, long now) {
        String when;
        if (d.watched <= 0) {
            when = "Not checked yet.";
        } else {
            long min = Math.max(0, (now - d.watched) / 60_000);
            when = "Last checked " + (min < 1 ? "just now." : min < 60 ? min + " min ago." : (min / 60) + " h ago.");
        }
        return "Ibiko checks Jiji, Jumia and Konga for this every 6 hours and adds the cheapest matches. " + when;
    }
}
