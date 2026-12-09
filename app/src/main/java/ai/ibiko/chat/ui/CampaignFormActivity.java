package ai.ibiko.chat.ui;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignDraft;
import ai.ibiko.social.campaign.CampaignPlanner;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.LeadSender;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.WhatsApp;

/**
 * A new campaign's brief, on a screen of its own: each part named above its box (the name stays when the box is
 * filled), roomy boxes that grow for long answers, the accounts to post from, how long and how often, and "Plan it"
 * always in reach at the bottom. What was typed survives turning the phone. RESULT_OK means the brief was handed to
 * the brain ({@link CampaignDraft#offer}).
 */
public final class CampaignFormActivity extends AppCompatActivity {
    private static final int ID_BASE = 0x7f0c1000; // fixed ids: Android keeps each box's words across a rotation

    private final List<SocialAccounts.Account> usable = new ArrayList<SocialAccounts.Account>();
    private final List<CheckBox> picks = new ArrayList<CheckBox>();
    private EditText facts, avoid, competitors;
    private CheckBox remember;
    /** The saved businesses, picked from at the top ("New business" first); the one picked fills the form. */
    private final List<ai.ibiko.social.campaign.Brand> brands = new ArrayList<ai.ibiko.social.campaign.Brand>();
    private android.widget.Spinner brandPick;
    private int brandShown;
    private EditText business, offer, audience, goal, tone, link, whatsapp, days, perDay, goalTarget;
    private android.widget.Spinner goalKind, replyMode;
    static final String[] REPLY_MODES = {"simple", "ask", "all"};
    static final String[] BOT_MODES = {"simple", "ask", "off"};
    private android.widget.Spinner botMode;
    private CheckBox engage, prospect, autoPitch, whatsappShare, instagram, linkedin, optimize;
    private LinearLayout productsBox;
    /** The products ticked (by id): kept while the list is drawn again after a visit to Products. */
    private final java.util.Set<String> chosen = new java.util.LinkedHashSet<String>();
    private boolean drawn;
    private int nextId = ID_BASE;
    /** When the campaign starts (its first day, and no post before this time). */
    private long start;
    private TextView startDay, startTime;

    private void showStart() {
        java.util.Date d = new java.util.Date(start);
        startDay.setText(java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(d));
        startTime.setText(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(d));
        startDay.setContentDescription("Starts on " + startDay.getText() + ". Tap to change the day.");
        startTime.setContentDescription("Starts at " + startTime.getText() + ". Tap to change the time.");
    }

    private void pickDay() {
        final java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(start);
        android.app.DatePickerDialog d = new android.app.DatePickerDialog(this, (v, y, m, day) -> {
            cal.set(y, m, day);
            start = cal.getTimeInMillis();
            showStart();
        }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH));
        d.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
        d.show();
    }

    private void pickTime() {
        final java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(start);
        new android.app.TimePickerDialog(this, (v, h, m) -> {
            cal.set(java.util.Calendar.HOUR_OF_DAY, h);
            cal.set(java.util.Calendar.MINUTE, m);
            start = cal.getTimeInMillis();
            showStart();
        }, cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE),
                android.text.format.DateFormat.is24HourFormat(this)).show();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        for (SocialAccounts.Account a : SocialWeb.accounts(this).all()) {
            if (a.signedIn && (a.platform == Platform.X || a.platform == Platform.FACEBOOK)) {
                usable.add(a);
            }
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        android.widget.ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_close, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Cancel");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        TextView title = Ui.text(this, "New campaign", 19, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(new android.view.View(this), new LinearLayout.LayoutParams(Ui.dp(this, 48), 1));
        root.addView(head);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 24));
        box.addView(Ui.text(this, "Tell Ibiko about the business and what you want. The more you say, the better the posts."
                + " Nothing is posted until you approve the plan.", 14, Ui.SUB, false));

        brands.addAll(CampaignRunner.brands(this).all());
        brandShown = savedInstanceState == null ? 0 : savedInstanceState.getInt("brand", 0);
        if (!brands.isEmpty()) {
            List<String> names = new ArrayList<String>();
            names.add("New business");
            for (ai.ibiko.social.campaign.Brand b : brands) {
                names.add(b.name.isEmpty() ? b.business() : b.name);
            }
            brandPick = new android.widget.Spinner(this);
            brandPick.setContentDescription("Which business");
            brandPick.setAdapter(new android.widget.ArrayAdapter<String>(this,
                    android.R.layout.simple_spinner_dropdown_item, names));
            box.addView(Ui.text(this, "Business", 13, Ui.SUB, true), Ui.wide(this, 16));
            box.addView(brandPick, Ui.wide(this, 6));
        }
        business = big(box, "Your business", "Name, what you do, where you are. E.g. Ada's Bakery, custom cakes in Lekki, Lagos", 3);
        offer = big(box, "What this campaign promotes", "Products, prices, a sale, what makes it worth buying", 4);
        audience = big(box, "Who it's for", "E.g. young professionals in Lagos who shop online", 2);
        goal = big(box, "The goal", "Orders, enquiries, sign-ups, visits…", 2);
        // the goal as a number, so the campaign's screen shows how far it has got
        LinearLayout target = new LinearLayout(this);
        target.setGravity(android.view.Gravity.CENTER_VERTICAL);
        goalTarget = number("");
        goalTarget.setHint("e.g. 30");
        target.addView(goalTarget, new LinearLayout.LayoutParams(Ui.dp(this, 110), -2));
        goalKind = new android.widget.Spinner(this);
        goalKind.setAdapter(new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"WhatsApp chats", "leads found", "customers"}));
        LinearLayout.LayoutParams gk = new LinearLayout.LayoutParams(0, -2, 1f);
        gk.setMarginStart(Ui.dp(this, 10));
        target.addView(goalKind, gk);
        box.addView(Ui.text(this, "Goal as a number (optional)", 13, Ui.SUB, false), Ui.wide(this, 12));
        box.addView(target, Ui.wide(this, 6));
        tone = big(box, "Tone", "Friendly, expert, playful…", 1);
        facts = big(box, "Prices, offers and facts (Ibiko states only these)",
                "E.g. Birthday cakes from ₦25,000. Free delivery in Lekki. Open Mon–Sat 9am–7pm", 3);
        avoid = big(box, "Never say (optional)", "Claims, words or promises to stay away from", 1);
        competitors = big(box, "Competitors (optional)", "Who else sells this near you: posts stand apart, never name them", 1);
        remember = check(box, "Remember this business for my next campaigns", true);
        if (brandPick != null) {
            brandPick.setSelection(brandShown);
            brandPick.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View v, int pos, long id) {
                    if (pos != brandShown) {
                        brandShown = pos;
                        fill(pos == 0 ? null : brands.get(pos - 1));
                    }
                }

                @Override
                public void onNothingSelected(android.widget.AdapterView<?> parent) {
                }
            });
        }
        link = label(box, "Website or other link (optional)", Ui.field(this, "https://…", "", false, false));
        whatsapp = label(box, "WhatsApp (optional)", Ui.field(this, "+234 803 123 4567 or a wa.me link", "", false, false));
        whatsapp.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(Ui.text(this, "Posts and replies get a link that opens a WhatsApp chat with you in one tap. Free: no"
                + " WhatsApp Business account needed.", 12, Ui.SUB, false), Ui.wide(this, 4));
        box.addView(Ui.text(this, "WhatsApp sales assistant, in chats from your posts", 13, Ui.SUB, false), Ui.wide(this, 10));
        botMode = new android.widget.Spinner(this);
        botMode.setAdapter(new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Answers greetings, prices, availability and orders alone; asks me for the rest",
                    "Drafts every reply for me to send", "Off"}));
        box.addView(botMode, Ui.wide(this, 4));

        box.addView(Ui.text(this, "Post from", 15, Ui.TEXT, true), Ui.wide(this, 20));
        if (usable.isEmpty()) {
            box.addView(Ui.text(this, "Ibiko posts by itself from Facebook and X accounts signed in on Social accounts. None is"
                    + " yet; you can still plan posts for Instagram or LinkedIn below.", 14, Ui.SUB, false), Ui.wide(this, 4));
        }
        for (SocialAccounts.Account a : usable) {
            picks.add(check(box, a.label + " (" + a.platform.shown + ")", a.inUse));
        }
        box.addView(Ui.text(this, "Also plan posts for these, which you share from their app when each is due (Ibiko"
                + " notifies you, opens the app with the picture and copies the words):", 13, Ui.SUB, false), Ui.wide(this, 8));
        instagram = check(box, "Instagram", false);
        linkedin = check(box, "LinkedIn", false);

        box.addView(Ui.text(this, "Products to feature", 15, Ui.TEXT, true), Ui.wide(this, 20));
        productsBox = new LinearLayout(this);
        productsBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(productsBox);
        TextView manage = Ui.text(this, "Add or change products", 14, Ui.ACCENT, false);
        manage.setMinHeight(Ui.dp(this, 48));
        manage.setGravity(Gravity.CENTER_VERTICAL);
        Ui.press(manage);
        manage.setOnClickListener(v -> startActivity(new android.content.Intent(this, CatalogActivity.class)));
        box.addView(manage);
        if (savedInstanceState != null && savedInstanceState.getStringArrayList("chosen") != null) {
            chosen.addAll(savedInstanceState.getStringArrayList("chosen"));
        }

        box.addView(Ui.text(this, "How long and how often", 15, Ui.TEXT, true), Ui.wide(this, 20));
        LinearLayout pair = new LinearLayout(this);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        days = number("7");
        perDay = number("1");
        pair.addView(labelled("Days (1–" + CampaignPlanner.MOST_DAYS + ")", days), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -2, 1f);
        right.leftMargin = Ui.dp(this, 12);
        pair.addView(labelled("Posts a day per account (1–" + CampaignPlanner.MOST_PER_DAY + ")", perDay), right);
        box.addView(pair, Ui.wide(this, 4));

        // when the first post may go out: today at the next hour unless chosen
        if (savedInstanceState != null && savedInstanceState.getLong("start", 0) > 0) {
            start = savedInstanceState.getLong("start");
        } else {
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.add(java.util.Calendar.HOUR_OF_DAY, 1);
            cal.set(java.util.Calendar.MINUTE, 0);
            cal.set(java.util.Calendar.SECOND, 0);
            cal.set(java.util.Calendar.MILLISECOND, 0);
            start = cal.getTimeInMillis();
        }
        TextView startsLabel = Ui.text(this, "Starts", 13, Ui.SUB, true);
        box.addView(startsLabel, Ui.wide(this, 16));
        LinearLayout when = new LinearLayout(this);
        startDay = Ui.button(this, "", false);
        startTime = Ui.button(this, "", false);
        startDay.setOnClickListener(v -> pickDay());
        startTime.setOnClickListener(v -> pickTime());
        when.addView(startDay, new LinearLayout.LayoutParams(0, -2, 3f));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 2f);
        tl.leftMargin = Ui.dp(this, 12);
        when.addView(startTime, tl);
        box.addView(when, Ui.wide(this, 6));
        showStart();

        box.addView(Ui.text(this, "Beyond posting", 15, Ui.TEXT, true), Ui.wide(this, 20));
        engage = check(box, "Answer comments on its posts", true);
        replyMode = new android.widget.Spinner(this);
        replyMode.setAdapter(new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Simple ones alone (thanks, price, availability, how to order); I approve the rest",
                    "Ask me before every reply", "Send every reply without asking"}));
        LinearLayout.LayoutParams rm = new LinearLayout.LayoutParams(-1, -2);
        rm.setMarginStart(Ui.dp(this, 32));
        box.addView(replyMode, rm);
        engage.setOnCheckedChangeListener((b, on) -> replyMode.setEnabled(on));
        prospect = check(box, "Find people who need this, and draft a reply for each", true);
        autoPitch = check(box, "Send those replies without asking (up to " + LeadSender.MOST_AUTO_PITCHES + " a day)", false);
        prospect.setOnCheckedChangeListener((b, on) -> autoPitch.setEnabled(on));
        optimize = check(box, "Improve it while it runs: test two writing styles, then move posts to the best times and write"
                + " the rest in the style and theme people answer most", true);
        whatsappShare = check(box, "When a post goes out, offer it to share to my WhatsApp Status or groups", false);
        drawn = true;
        products();

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(box);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // the actions stay at the bottom, above the keyboard, however long the brief
        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 12));
        foot.setBackgroundColor(Ui.BG);
        TextView cancel = Ui.button(this, "Cancel", false);
        cancel.setOnClickListener(v -> finish());
        TextView plan = Ui.button(this, "Plan it", true);
        plan.setOnClickListener(v -> plan());
        foot.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -2, 2f);
        pl.leftMargin = Ui.dp(this, 12);
        foot.addView(plan, pl);
        root.addView(foot);

        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (drawn) {
            products(); // back from Products: new ones show, ticks stay
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("start", start);
        out.putInt("brand", brandShown);
        out.putStringArrayList("chosen", new java.util.ArrayList<String>(chosen));
    }

    /** The picked business fills the form (null, "New business", empties its parts). */
    void fill(ai.ibiko.social.campaign.Brand b) {
        business.setText(b == null ? "" : b.business());
        audience.setText(b == null ? "" : b.audience);
        tone.setText(b == null ? "" : b.voice);
        link.setText(b == null ? "" : b.link);
        whatsapp.setText(b == null ? "" : b.whatsapp);
        facts.setText(b == null ? "" : b.facts);
        avoid.setText(b == null ? "" : b.avoid);
        competitors.setText(b == null ? "" : b.competitors);
    }

    /** The business as typed, saved (the picked one updated, or a new one), so the next campaign starts from it. */
    private String keep(Campaign c) {
        ai.ibiko.social.campaign.Brand b = brandShown > 0 && brandShown <= brands.size()
                ? brands.get(brandShown - 1) : new ai.ibiko.social.campaign.Brand();
        b.about = c.brief.business;
        b.name = nameOf(c.brief.business);
        b.audience = c.brief.audience;
        b.voice = c.brief.tone;
        b.link = c.brief.link;
        b.whatsapp = c.brief.whatsapp;
        b.facts = c.brief.facts;
        b.avoid = c.brief.avoid;
        b.competitors = c.brief.competitors;
        try {
            CampaignRunner.brands(this).put(b);
            return b.id;
        } catch (java.io.IOException e) {
            return "";
        }
    }

    /** The business's name: its words before the first comma or dash ("Ada's Bakery, cakes in Lekki" gives "Ada's Bakery"). */
    static String nameOf(String business) {
        String n = business.split("[,\n]| [-–—] ", 2)[0].trim();
        return n.length() > 40 ? n.substring(0, 40).trim() : n;
    }

    /** The catalog's products, each to tick; a line to add some when there are none. */
    private void products() {
        productsBox.removeAllViews();
        java.util.List<Product> all = CampaignRunner.catalog(this).all();
        if (all.isEmpty()) {
            productsBox.addView(Ui.text(this, "No products yet. Add them with their photos and prices, and the posts show the"
                    + " real thing at the real price.", 13, Ui.SUB, false), Ui.wide(this, 4));
            return;
        }
        for (final Product p : all) {
            CheckBox cb = new CheckBox(this);
            cb.setSaveEnabled(false); // drawn again on return: the ticks live in "chosen"
            cb.setText(p.name + (p.price.isEmpty() ? "" : " · " + p.price));
            cb.setTextColor(Ui.TEXT);
            cb.setMinHeight(Ui.dp(this, 48));
            cb.setChecked(chosen.contains(p.id));
            cb.setOnCheckedChangeListener((b, on) -> {
                if (on) {
                    chosen.add(p.id);
                } else {
                    chosen.remove(p.id);
                }
            });
            productsBox.addView(cb);
        }
    }

    /** A named box for long answers: starts {@code lines} tall and grows as the words do. */
    private EditText big(LinearLayout box, String name, String example, int lines) {
        EditText e = Ui.field(this, example, "", false, true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        e.setMinLines(Math.max(1, lines));
        e.setMaxLines(12);
        e.setHorizontallyScrolling(false);
        return label(box, name, e);
    }

    private EditText label(LinearLayout box, String name, EditText e) {
        box.addView(labelled(name, e), Ui.wide(this, 16));
        return e;
    }

    /** The part's name above its box; the name also tells TalkBack what the box is for. */
    private LinearLayout labelled(String name, EditText e) {
        e.setId(nextId++);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView l = Ui.text(this, name, 13, Ui.SUB, true);
        l.setLabelFor(e.getId());
        col.addView(l);
        col.addView(e, Ui.wide(this, 6));
        return col;
    }

    private EditText number(String value) {
        EditText e = Ui.field(this, "", value, false, false);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    private CheckBox check(LinearLayout box, String text, boolean on) {
        CheckBox cb = new CheckBox(this);
        cb.setId(nextId++);
        cb.setText(text);
        cb.setTextColor(Ui.TEXT);
        cb.setChecked(on);
        cb.setMinHeight(Ui.dp(this, 48));
        box.addView(cb);
        return cb;
    }

    private void plan() {
        Campaign c = new Campaign();
        long now = System.currentTimeMillis();
        c.id = "c" + now;
        c.createdAt = now;
        c.startAt = Math.max(start, now); // a start already past begins now
        c.brief.business = words(business);
        c.brief.offer = words(offer);
        c.brief.audience = words(audience);
        c.brief.goal = words(goal);
        c.brief.tone = words(tone);
        c.brief.link = words(link);
        c.brief.whatsapp = words(whatsapp);
        c.brief.facts = words(facts);
        c.brief.avoid = words(avoid);
        c.brief.competitors = words(competitors);
        for (int i = 0; i < picks.size(); i++) {
            if (picks.get(i).isChecked()) {
                c.accounts.add(usable.get(i).id);
            }
        }
        c.goalTarget = number(goalTarget, 0, 0, 100_000);
        c.goalKind = ai.ibiko.social.campaign.Funnel.GOALS[Math.max(0, goalKind.getSelectedItemPosition())];
        c.days = number(days, 7, 1, CampaignPlanner.MOST_DAYS);
        c.perDay = number(perDay, 1, 1, CampaignPlanner.MOST_PER_DAY);
        c.engage = engage.isChecked();
        c.replyMode = REPLY_MODES[Math.max(0, replyMode.getSelectedItemPosition())];
        c.botMode = BOT_MODES[Math.max(0, botMode.getSelectedItemPosition())];
        c.prospect = prospect.isChecked();
        c.autoPitch = prospect.isChecked() && autoPitch.isChecked();
        c.optimize = optimize.isChecked();
        c.whatsappShare = whatsappShare.isChecked();
        if (instagram.isChecked()) {
            c.handoff.add("instagram");
        }
        if (linkedin.isChecked()) {
            c.handoff.add("linkedin");
        }
        ai.ibiko.social.campaign.Catalog catalog = CampaignRunner.catalog(this);
        for (String id : chosen) {
            Product p = catalog.get(id);
            if (p != null) {
                c.brief.products.add(p);
            }
        }
        if (!c.brief.whatsapp.isEmpty() && WhatsApp.link(c.brief.whatsapp, null) == null) {
            whatsapp.setError("Write the number with its country code, e.g. +234 803 123 4567, or paste a wa.me link");
            whatsapp.requestFocus();
            return;
        }
        if (c.brief.business.isEmpty() && c.brief.offer.isEmpty()) {
            business.setError("Say what the business is, or what the campaign promotes");
            business.requestFocus();
            return; // what was typed stays
        }
        if (c.accounts.isEmpty() && c.handoff.isEmpty()) {
            Toast.makeText(this, "Choose at least one account to post from, or Instagram or LinkedIn.", Toast.LENGTH_LONG).show();
            return;
        }
        if (remember.isChecked() && !c.brief.business.isEmpty()) {
            c.brief.brandId = keep(c);
        } else if (brandShown > 0 && brandShown <= brands.size()) {
            c.brief.brandId = brands.get(brandShown - 1).id;
        }
        hand(c);
    }

    private void hand(Campaign c) {
        CampaignDraft.offer(c);
        setResult(RESULT_OK);
        finish();
    }

    private static String words(EditText e) {
        return e.getText().toString().trim();
    }

    static int number(EditText f, int fallback, int least, int most) {
        try {
            String t = f.getText().toString().trim();
            int n = t.isEmpty() ? fallback : Integer.parseInt(t);
            return Math.max(least, Math.min(most, n));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
