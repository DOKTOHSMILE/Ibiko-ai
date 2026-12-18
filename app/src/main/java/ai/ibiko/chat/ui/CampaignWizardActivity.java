package ai.ibiko.chat.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignCommand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.CampaignMedia;
import ai.ibiko.social.campaign.CampaignPlanner;
import ai.ibiko.social.campaign.CampaignWizard;
import ai.ibiko.social.campaign.Product;

/**
 * A new campaign, filled in step by step: the business, the offer, only the facts it may state, then where and when
 * it posts. Planning starts from that brief. The owner can still hand the same job to the chat instead.
 */
public class CampaignWizardActivity extends TabsActivity {
    @Override
    protected String startTab() {
        return TabBar.CREATE;
    }

    /** The page itself: the screen's own code, shown in the tab screen's pager. */
    /** A product to promote: Create opens with it chosen and its words filled in. */
    public static final String EXTRA_PRODUCT = "ibiko.wizard.product";

    /** Create, with this product already chosen. */
    public static Intent forProduct(android.content.Context c, String productId) {
        return TabBar.intent(c, TabBar.CREATE).putExtra(EXTRA_PRODUCT, productId);
    }

    static final class Page extends TabPage {
        Page(TabsActivity host) {
            super(host, TabBar.CREATE);
        }

        private final CampaignWizard.Draft draft = new CampaignWizard.Draft();
        private final List<CampaignWizard.Seat> seats = new ArrayList<CampaignWizard.Seat>();
        private List<Brand> brands = new ArrayList<Brand>();
        private List<Product> products = new ArrayList<Product>();
        private int step;
        private LinearLayout body;
        private TextView stepLabel;
        private TextView error;
        private TextView next;
        /** Pictures the owner picked. Copied onto the campaign when planning starts, before any drawn picture. */
        private final List<Uri> photos = new ArrayList<Uri>();
        private static final int PICK_PHOTOS = 4402;
        private static final int MOST_PHOTOS = 12;

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            Ui.init(this);
            if (savedInstanceState != null) {
                step = savedInstanceState.getInt("step", 0);
                restore(savedInstanceState);
            }
            load();
            if (savedInstanceState == null) {
                useSavedBusiness(); // a saved business is already known: don't ask for it, then turn the page into the offer
            }
            // the frame (title, step line, scroll, message line, Back / Next) is res/layout/page_create.xml
            LinearLayout root = (LinearLayout) inflate(ai.ibiko.R.layout.page_create);
            root.setBackgroundColor(Ui.BG);
            LinearLayout head = root.findViewById(ai.ibiko.R.id.page_head);
            TextView title = Ui.look(root.findViewById(ai.ibiko.R.id.page_title), 19, Ui.TEXT, true);
            if (host.closable(this)) {
                title.setText("New campaign");
                head.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
                head.addView(Ui.back(this, v -> finish()), 0);
            }
            stepLabel = Ui.look(root.findViewById(ai.ibiko.R.id.create_step), 13, Ui.SUB, true);
            body = root.findViewById(ai.ibiko.R.id.page_body);
            error = Ui.look(root.findViewById(ai.ibiko.R.id.create_error), 13, Ui.AMBER, false);
            TextView back = Ui.oneLine(Ui.buttonLook(root.findViewById(ai.ibiko.R.id.create_back), false));
            back.setOnClickListener(v -> back());
            next = Ui.oneLine(Ui.buttonLook(root.findViewById(ai.ibiko.R.id.create_next), true));
            next.setOnClickListener(v -> forward());
            setContentView(root);
            if (!takeProduct()) {
                show();
            }
        }

        @Override
        protected void onResume() {
            super.onResume();
            if (body != null && takeProduct()) {
                return;
            }
            List<Product> fresh = CampaignRunner.catalog(this).all();
            boolean changed = fresh.size() != products.size();
            if (!changed) {
                for (int i = 0; i < fresh.size(); i++) {
                    changed = !fresh.get(i).id.equals(products.get(i).id);
                }
            }
            if (changed && body != null) {
                gather();
                products = fresh;
                show();
            }
        }

        @Override
        protected void onSaveInstanceState(Bundle out) {
            gather();
            super.onSaveInstanceState(out);
            out.putInt("step", step);
            out.putString("brand", draft.brandId);
            out.putString("name", draft.name);
            out.putString("business", draft.business);
            out.putString("offer", draft.offer);
            out.putString("audience", draft.audience);
            out.putString("goal", draft.goal);
            out.putString("tone", draft.tone);
            out.putString("facts", draft.facts);
            out.putString("avoid", draft.avoid);
            out.putString("competitors", draft.competitors);
            out.putString("colours", draft.colours);
            out.putString("ground", draft.ground);
            out.putString("link", draft.link);
            out.putString("whatsapp", draft.whatsapp);
            out.putString("hashtags", draft.hashtags);
            out.putInt("days", draft.days);
            out.putInt("perDay", draft.perDay);
            out.putInt("goalTarget", draft.goalTarget);
            out.putString("goalKind", draft.goalKind);
            out.putString("format", draft.format);
            out.putBoolean("explainer", draft.explainer);
            out.putBoolean("aiVideo", draft.aiVideo);
            out.putBoolean("aiScenes", draft.aiScenes);
            out.putString("music", draft.music);
            out.putBoolean("engage", draft.engage);
            out.putBoolean("prospect", draft.prospect);
            out.putBoolean("optimize", draft.optimize);
            out.putBoolean("aiLabel", draft.aiLabel);
            out.putBoolean("whatsappShare", draft.whatsappShare);
            out.putBoolean("remember", draft.remember);
            out.putString("replyMode", draft.replyMode);
            out.putString("botMode", draft.botMode);
            out.putLong("startAt", draft.startAt);
            out.putInt("postFrom", draft.postFrom);
            out.putInt("postTo", draft.postTo);
            out.putStringArrayList("networks", new ArrayList<String>(draft.networks));
            out.putStringArrayList("accounts", new ArrayList<String>(draft.accounts));
            out.putStringArrayList("products", new ArrayList<String>(draft.productIds));
            ArrayList<String> picked = new ArrayList<String>();
            for (Uri u : photos) {
                if (u != null) {
                    picked.add(u.toString());
                }
            }
            out.putStringArrayList("photos", picked);
        }

        private void restore(Bundle in) {
            draft.brandId = in.getString("brand", "");
            draft.name = in.getString("name", "");
            draft.business = in.getString("business", "");
            draft.offer = in.getString("offer", "");
            draft.audience = in.getString("audience", "");
            draft.goal = in.getString("goal", "");
            draft.tone = in.getString("tone", "");
            draft.facts = in.getString("facts", "");
            draft.avoid = in.getString("avoid", "");
            draft.competitors = in.getString("competitors", "");
            draft.colours = in.getString("colours", "");
            draft.ground = in.getString("ground", "Brand colour");
            draft.link = in.getString("link", "");
            draft.whatsapp = in.getString("whatsapp", "");
            draft.hashtags = in.getString("hashtags", "");
            draft.days = in.getInt("days", 7);
            draft.perDay = in.getInt("perDay", 1);
            draft.goalTarget = in.getInt("goalTarget", 0);
            draft.goalKind = in.getString("goalKind", "chats");
            draft.format = in.getString("format", Campaign.FORMAT_PICTURE);
            draft.explainer = in.getBoolean("explainer", false);
            draft.aiVideo = in.getBoolean("aiVideo", false);
            draft.aiScenes = in.getBoolean("aiScenes", false);
            draft.music = in.getString("music", "upbeat");
            draft.engage = in.getBoolean("engage", true);
            draft.prospect = in.getBoolean("prospect", true);
            draft.optimize = in.getBoolean("optimize", true);
            draft.aiLabel = in.getBoolean("aiLabel", false);
            draft.whatsappShare = in.getBoolean("whatsappShare", false);
            draft.remember = in.getBoolean("remember", true);
            draft.replyMode = in.getString("replyMode", "simple");
            draft.botMode = in.getString("botMode", "simple");
            draft.startAt = in.getLong("startAt", 0);
            draft.postFrom = in.getInt("postFrom", -1);
            draft.postTo = in.getInt("postTo", -1);
            draft.networks.clear();
            draft.networks.addAll(list(in, "networks"));
            draft.accounts.clear();
            draft.accounts.addAll(list(in, "accounts"));
            draft.productIds.clear();
            draft.productIds.addAll(list(in, "products"));
            photos.clear();
            for (String u : list(in, "photos")) {
                if (u != null && !u.isEmpty()) {
                    photos.add(Uri.parse(u));
                }
            }
        }

        private static List<String> list(Bundle in, String key) {
            ArrayList<String> v = in.getStringArrayList(key);
            return v == null ? new ArrayList<String>() : v;
        }

        /** The business saved on this phone fills the brief. When it has a name, Create opens on the offer. */
        private void useSavedBusiness() {
            Brand current = CampaignRunner.brands(this).current();
            if (current == null) {
                return;
            }
            CampaignWizard.applyBrand(draft, current);
            if (draft.goal.trim().isEmpty()) {
                String goal = getSharedPreferences(BusinessSetupActivity.PREFS, MODE_PRIVATE)
                        .getString(BusinessSetupActivity.GOAL, "");
                draft.goal = goal == null ? "" : goal.trim();
            }
            if (!draft.business.trim().isEmpty()) {
                step = CampaignWizard.Step.OFFER.ordinal();
            }
        }

        private void load() {
            brands = CampaignRunner.brands(this).all();
            products = CampaignRunner.catalog(this).all();
            seats.clear();
            for (SocialAccounts.Account a : CampaignCommand.usable(this)) {
                String net = a.platform == Platform.X ? "x" : "facebook";
                String label = a.label == null || a.label.trim().isEmpty() ? "Account" : a.label.trim();
                seats.add(new CampaignWizard.Seat(net, a.id, true, label));
            }
            for (String n : CampaignCommand.shareable(this, "instagram reddit linkedin telegram whatsapp")) {
                boolean have = false;
                for (CampaignWizard.Seat s : seats) {
                    have = have || (!s.direct && s.network.equals(n));
                }
                if (!have) {
                    seats.add(new CampaignWizard.Seat(n, "", false, CampaignRunner.shown(n)));
                }
            }
            if (draft.accounts.isEmpty() && draft.networks.isEmpty()) {
                for (CampaignWizard.Seat s : seats) {
                    if (s.direct) {
                        draft.accounts.add(s.accountId);
                    }
                }
            }
        }

        /** A product sent from its screen: chosen, its words in the offer, the wizard at what to promote. */
        boolean takeProduct() {
            Intent in = getIntent();
            String id = in == null ? null : in.getStringExtra(EXTRA_PRODUCT);
            if (id == null || id.isEmpty()) {
                return false;
            }
            in.removeExtra(EXTRA_PRODUCT); // taken once
            products = CampaignRunner.catalog(this).all();
            Product p = CampaignRunner.catalog(this).get(id);
            if (p == null) {
                return false;
            }
            if (body.getChildCount() > 0) {
                gather(); // what was typed on the step showing stays
            }
            draft.productIds.clear();
            draft.productIds.add(p.id);
            if (draft.offer.trim().isEmpty()) {
                draft.offer = p.name.trim() + (p.about.trim().isEmpty() ? "" : ": " + p.about.trim().replaceAll("\\s+", " "));
            }
            if (draft.name.trim().isEmpty()) {
                draft.name = p.name.trim();
            }
            step = CampaignWizard.Step.OFFER.ordinal();
            show();
            return true;
        }

        private void show() {
            body.removeAllViews();
            CampaignWizard.Step which = CampaignWizard.STEPS[Math.max(0, Math.min(step, CampaignWizard.STEPS.length - 1))];
            step = which.ordinal();
            stepLabel.setText((step + 1) + " of " + CampaignWizard.STEPS.length + "  ·  " + CampaignWizard.title(which));
            error.setText("");
            next.setText(step == CampaignWizard.STEPS.length - 1 ? "Plan campaign" : "Next");
            switch (which) {
                case BUSINESS:
                    showBusiness();
                    break;
                case OFFER:
                    showOffer();
                    break;
                case FACTS:
                    showFacts();
                    break;
                case PLAN:
                    showPlan();
                    break;
                default:
                    showReview();
            }
        }

        private void showBusiness() {
            body.addView(note("Who is this for? A saved business fills the blanks. What you type is what the posts may say."));
            if (!brands.isEmpty()) {
                body.addView(label("Saved business"));
                body.addView(brandRow());
            }
            body.addView(label("Campaign name (optional)"));
            body.addView(line("name", "Birthday cakes, December", draft.name));
            body.addView(label("Business"));
            body.addView(area("business", "Ada's Bakery, custom cakes in Lekki", draft.business));
            if (draft.brandId.isEmpty()) {
                body.addView(toggleChip("Remember this business for the next campaign", draft.remember, on -> draft.remember = on));
            }
            TextView chat = Ui.text(this, "Or describe it in the chat instead", 14, Ui.ACCENT, false);
            chat.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 8));
            chat.setOnClickListener(v -> {
                startActivity(ai.ibiko.CampaignRoom.create(this));
                finish();
            });
            body.addView(chat);
        }

        private void showOffer() {
            body.addView(note("What should the posts promote, and who are they for? Leave a price out unless it is a real one you add on the next step or on a product."));
            String who = draft.business.trim().replaceAll("\\s+", " ");
            if (!who.isEmpty()) {
                body.addView(note("For " + who + ". Back changes the business."));
            }
            body.addView(label("Offer"));
            body.addView(area("offer", "Birthday cakes, from the menu you already saved", draft.offer));
            body.addView(label("Audience"));
            body.addView(line("audience", "People in Lagos planning a party", draft.audience));
            body.addView(label("Goal, in words"));
            body.addView(line("goal", "More WhatsApp orders", draft.goal));
            body.addView(label("Target number (optional)"));
            body.addView(number("goalTarget", "0", draft.goalTarget == 0 ? "" : String.valueOf(draft.goalTarget)));
            body.addView(choiceRow(CampaignWizard.GOAL_KINDS, draft.goalKind, k -> draft.goalKind = k));
            if (!products.isEmpty()) {
                body.addView(label("Products to feature"));
                body.addView(note("Only these names and prices may be stated."));
                LinearLayout wrap = new LinearLayout(this);
                wrap.setOrientation(LinearLayout.VERTICAL);
                for (Product p : products) {
                    wrap.addView(toggleChip(p.name + (p.price.isEmpty() ? "" : " · " + p.price), draft.productIds.contains(p.id), on -> {
                        if (on && !draft.productIds.contains(p.id)) {
                            draft.productIds.add(p.id);
                        } else if (!on) {
                            draft.productIds.remove(p.id);
                        }
                    }));
                }
                body.addView(wrap);
            }
            TextView productsLink = Ui.text(this, products.isEmpty() ? "Add a product" : "Edit products", 14, Ui.ACCENT, true);
            productsLink.setTag("wizard_products");
            productsLink.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            productsLink.setOnClickListener(v -> {
                gather();
                startActivity(new Intent(this, CatalogActivity.class));
            });
            body.addView(productsLink);
        }

        private void showFacts() {
            body.addView(note("The posts may state only what you write here. A price, discount, stock level or promise you leave out is not invented."));
            body.addView(label("Tone"));
            body.addView(line("tone", "Warm, short, never pushy", draft.tone));
            body.addView(label("Facts it may state"));
            body.addView(area("facts", "Cakes from ₦25,000. Delivery in Lekki, ₦2,000.", draft.facts));
            body.addView(label("Never say"));
            body.addView(area("avoid", "No discounts. Don't name other bakeries.", draft.avoid));
            body.addView(label("Competitors (never named in posts)"));
            body.addView(line("competitors", "", draft.competitors));
            body.addView(label("Brand colours"));
            body.addView(line("colours", "", draft.colours));
            body.addView(label("Link"));
            body.addView(line("link", "https://", draft.link));
            body.addView(label("WhatsApp"));
            body.addView(line("whatsapp", "+234… or a wa.me link", draft.whatsapp));
            body.addView(label("Hashtags to use (optional)"));
            body.addView(line("hashtags", "LagosCakes, LekkiBakery", draft.hashtags));
            body.addView(note("These are kept. Ibiko also looks up tags people use now, and does not invent trending ones."));
            body.addView(label("Your pictures (optional)"));
            body.addView(note(photos.isEmpty()
                    ? "Photos of the product or the place are used on the posts before any picture Ibiko draws."
                    : photos.size() + (photos.size() == 1 ? " picture" : " pictures")
                    + " will be used on the posts, before any picture Ibiko draws."));
            TextView add = Ui.button(this, photos.isEmpty() ? "Add pictures" : "Change pictures", false);
            add.setOnClickListener(v -> pickPictures());
            body.addView(add, Ui.wide(this, 8));
            if (!photos.isEmpty()) {
                TextView clear = Ui.text(this, "Remove pictures", 14, Ui.AMBER, false);
                clear.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
                clear.setOnClickListener(v -> {
                    for (Uri u : photos) {
                        release(u);
                    }
                    photos.clear();
                    show();
                });
                body.addView(clear);
            }
        }

        private void showPlan() {
            body.addView(note(seats.isEmpty()
                    ? "Sign in to Facebook or X under Social accounts, or install WhatsApp or Telegram, then come back."
                    : "Signed-in accounts post by themselves after you approve. The others are handed to you to share."));
            if (!seats.isEmpty()) {
                body.addView(label("Networks"));
                LinearLayout nets = new LinearLayout(this);
                nets.setOrientation(LinearLayout.VERTICAL);
                for (CampaignWizard.Seat s : seats) {
                    boolean on = s.direct ? draft.accounts.contains(s.accountId) : draft.networks.contains(s.network);
                    nets.addView(toggleChip(seatName(s), on, chosen -> {
                        if (s.direct) {
                            if (chosen && !draft.accounts.contains(s.accountId)) {
                                draft.accounts.add(s.accountId);
                            } else if (!chosen) {
                                draft.accounts.remove(s.accountId);
                            }
                        } else if (chosen && !draft.networks.contains(s.network)) {
                            draft.networks.add(s.network);
                        } else if (!chosen) {
                            draft.networks.remove(s.network);
                        }
                    }));
                }
                body.addView(nets);
            }
            body.addView(label("Days"));
            body.addView(number("days", "7", String.valueOf(draft.days)));
            body.addView(label("Posts a day, on each network"));
            body.addView(number("perDay", "1", String.valueOf(draft.perDay)));
            body.addView(label("First post"));
            LinearLayout when = new LinearLayout(this);
            when.setOrientation(LinearLayout.HORIZONTAL);
            when.addView(pick("Next hour", draft.startAt == 0, () -> {
                gather();
                draft.startAt = 0;
                show();
            }));
            when.addView(pick("Tomorrow 9:00", draft.startAt != 0 && !evening(draft.startAt) && !monday(draft.startAt), () -> {
                gather();
                draft.startAt = CampaignWizard.tomorrowMorning(System.currentTimeMillis(), TimeZone.getDefault());
                show();
            }));
            when.addView(pick("This evening", evening(draft.startAt), () -> {
                gather();
                draft.startAt = CampaignWizard.sameDayAt(System.currentTimeMillis(), TimeZone.getDefault(), 18);
                show();
            }));
            when.addView(pick("Next Monday", monday(draft.startAt), () -> {
                gather();
                draft.startAt = CampaignWizard.nextWeekday(System.currentTimeMillis(), TimeZone.getDefault(),
                        java.util.Calendar.MONDAY, 9);
                show();
            }));
            android.widget.HorizontalScrollView whenScroll = new android.widget.HorizontalScrollView(this);
            whenScroll.setHorizontalScrollBarEnabled(false);
            whenScroll.addView(when);
            body.addView(whenScroll);
            body.addView(label("Posts go out between"));
            body.addView(choiceRow(new String[]{"Anytime", "Morning", "Afternoon", "Evening", "Daytime"}, windowName(), w -> {
                int[] span = window(w);
                draft.postFrom = span[0];
                draft.postTo = span[1];
            }));
            body.addView(note(windowNote()));
            body.addView(note(estimateNote()));
            body.addView(label("Format"));
            body.addView(choiceRow(new String[]{Campaign.FORMAT_PICTURE, Campaign.FORMAT_VIDEO, Campaign.FORMAT_MIX, Campaign.FORMAT_TEXT}, draft.format, f -> {
                draft.format = f;
                if (Campaign.FORMAT_TEXT.equals(f)) {
                    draft.explainer = false;
                }
            }));
            if (!Campaign.FORMAT_TEXT.equals(draft.format)) {
                body.addView(label("Background colour"));
                body.addView(groundRow());
                body.addView(note("One plain colour behind the words on every picture. Brand colour uses your brand's own."));
                body.addView(toggleChip("Explainer video (slides, captions, a voice)", draft.explainer, on -> draft.explainer = on));
            }
            if (Campaign.FORMAT_VIDEO.equals(draft.format) || Campaign.FORMAT_MIX.equals(draft.format) || draft.explainer) {
                body.addView(label("Music under the videos"));
                body.addView(choiceRow(CampaignWizard.MUSIC, draft.music, m -> draft.music = m));
                body.addView(note("Videos are made free on your phone: your photos and product cut-outs, Ibiko's moving"
                        + " designs, your words, music and the end card with your phone number. The two extras below are paid."));
                body.addView(toggleChip("AI pictures for the scenes (your picture provider charges per picture)", draft.aiScenes,
                        on -> draft.aiScenes = on));
                body.addView(toggleChip("Animate scenes with AI video (OpenAI Sora or Google Veo; they charge per clip)", draft.aiVideo,
                        on -> draft.aiVideo = on));
            }
            body.addView(label("While it runs"));
            body.addView(toggleChip("Answer comments", draft.engage, on -> draft.engage = on));
            if (draft.engage) {
                body.addView(choiceRow(new String[]{"ask", "simple", "all"}, draft.replyMode, m -> draft.replyMode = m));
                body.addView(note("ask: every reply waits. simple: thanks, price and how to order go out alone. all: every reply goes out."));
            }
            body.addView(toggleChip("Find people who may need it (pitches wait for you)", draft.prospect, on -> draft.prospect = on));
            body.addView(toggleChip("Tune the plan to what people answer", draft.optimize, on -> draft.optimize = on));
            body.addView(toggleChip("Say each post was made with AI", draft.aiLabel, on -> draft.aiLabel = on));
            body.addView(toggleChip("Offer each post to share on WhatsApp", draft.whatsappShare, on -> draft.whatsappShare = on));
            body.addView(label("WhatsApp sales replies"));
            body.addView(choiceRow(CampaignWizard.BOT_MODES, draft.botMode, m -> draft.botMode = m));
        }

        private void showReview() {
            gather();
            CampaignWizard.Problem block = firstProblem(CampaignWizard.STEPS.length);
            if (block != null) {
                error.setText(block.message);
                TextView fix = Ui.button(this, "Fix " + CampaignWizard.title(block.step), false);
                fix.setOnClickListener(v -> {
                    step = block.step.ordinal();
                    show();
                });
                body.addView(fix, Ui.wide(this, 8));
            }
            Campaign preview = CampaignWizard.build(draft, brands, products, seats, System.currentTimeMillis());
            TextView words = Ui.text(this, preview == null ? "Fill in the missing parts, then the plan can be written."
                    : CampaignWizard.review(preview, TimeZone.getDefault()), 15, Ui.TEXT, false);
            words.setTextIsSelectable(true);
            body.addView(words);
            if (!photos.isEmpty()) {
                body.addView(note(photos.size() + (photos.size() == 1 ? " picture you added" : " pictures you added")
                        + " will be used before any drawn one."));
            }
        }

        private void forward() {
            if (planning) {
                return;
            }
            gather();
            CampaignWizard.Problem block = firstProblem(step + 1);
            if (block != null && step < CampaignWizard.STEPS.length - 1) {
                error.setText(block.message);
                if (block.step.ordinal() < step) {
                    step = block.step.ordinal();
                    show();
                    error.setText(block.message);
                }
                return;
            }
            if (step < CampaignWizard.STEPS.length - 1) {
                step++;
                show();
                return;
            }
            if (block != null) {
                error.setText(block.message);
                return;
            }
            Campaign c = CampaignWizard.build(draft, brands, products, seats, System.currentTimeMillis());
            if (c == null) {
                error.setText("That campaign couldn't be started. Try again.");
                return;
            }
            next.setEnabled(false);
            next.setText("Planning…");
            planning = true;
            showWorking();
            final List<Uri> picked = new ArrayList<Uri>(photos);
            final android.content.Context app = getApplicationContext();
            ai.ibiko.Background.job(() -> {
                if (!picked.isEmpty()) {
                    try {
                        c.media.addAll(CampaignMedia.bring(app, c.id, picked));
                    } catch (RuntimeException e) {
                        // planned all the same, with drawn pictures, and the owner is told
                        photoNote = " Your photos couldn't be copied, so its pictures are drawn instead; add them to its posts later.";
                    }
                    for (Uri u : picked) {
                        try {
                            app.getContentResolver().releasePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (SecurityException ignored) {
                            // already released, or it was only a temporary grant
                        }
                    }
                }
                CampaignWizard.keepBusiness(app, draft, c);
                CampaignWizard.Started started = CampaignWizard.start(app, c);
                runOnUiThread(() -> planned(started));
            }, "ibiko-wizard").start();
        }

        private boolean planning;
        /** Said with the result when the owner's photos couldn't be brought in. */
        private volatile String photoNote = "";

        /** The steps shown in turn while the campaign is planned (the planner works on its own thread). */
        static final String[] WORKING = {"Planning your campaign…", "Writing your posts…", "Designing your pictures…",
                "Choosing the best times…", "Almost ready…"};
        private LinearLayout working;
        private final android.os.Handler ticks = new android.os.Handler(android.os.Looper.getMainLooper());

        /** The "working on it" card at the top of the form, its line moving through {@link #WORKING} every few seconds. */
        private void showWorking() {
            working = Shimmer.working(this, WORKING[0]);
            // the screen stays on while it works, so the phone doesn't sleep and pause the job
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            body.addView(working, 0, Ui.wide(this, 12));
            ((android.view.View) body.getParent()).scrollTo(0, 0);
            final int[] i = {0};
            ticks.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (working == null || i[0] >= WORKING.length - 1) {
                        return;
                    }
                    Shimmer.step(working, WORKING[++i[0]]);
                    ticks.postDelayed(this, 4000);
                }
            }, 4000);
        }

        private void hideWorking() {
            ticks.removeCallbacksAndMessages(null);
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (working != null) {
                body.removeView(working);
                working = null;
            }
        }

        private void planned(CampaignWizard.Started started) {
            planning = false;
            hideWorking();
            if (host.isDestroyed()) {
                if (started != null && started.id != null) {
                    android.content.Context app = getApplicationContext();
                    app.startActivity(ai.ibiko.CampaignRoom.intent(app, started.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                return;
            }
            String said = started == null ? "That campaign couldn't be started. Try again." : started.said + photoNote;
            android.widget.Toast.makeText(this, said, android.widget.Toast.LENGTH_LONG).show();
            if (started == null || started.id == null) {
                next.setEnabled(true);
                next.setText("Plan campaign");
                error.setText(said);
                return;
            }
            startActivity(ai.ibiko.CampaignRoom.intent(this, started.id));
            finish();
        }

        private void pickPictures() {
            try {
                startActivityForResult(Gallery.photos(MOST_PHOTOS), PICK_PHOTOS); // the gallery, several at once
            } catch (RuntimeException noPicker) {
                try {
                    startActivityForResult(Gallery.files(MOST_PHOTOS), PICK_PHOTOS);
                    return;
                } catch (RuntimeException e) {
                    // none below
                }
                android.widget.Toast.makeText(this, "No gallery to pick photos from.", android.widget.Toast.LENGTH_SHORT).show();
            }
        }

        @Override
        protected void onActivityResult(int request, int result, Intent data) {
            super.onActivityResult(request, result, data);
            if (request != PICK_PHOTOS || result != RESULT_OK || data == null) {
                return;
            }
            for (Uri old : new ArrayList<Uri>(photos)) {
                release(old);
            }
            photos.clear();
            if (data.getClipData() != null) {
                int n = Math.min(MOST_PHOTOS, data.getClipData().getItemCount());
                for (int i = 0; i < n; i++) {
                    Uri u = data.getClipData().getItemAt(i).getUri();
                    if (u != null) {
                        hold(u, data.getFlags());
                        photos.add(u);
                    }
                }
                if (data.getClipData().getItemCount() > MOST_PHOTOS) {
                    android.widget.Toast.makeText(this, "The first " + MOST_PHOTOS + " pictures were kept.",
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            } else if (data.getData() != null) {
                hold(data.getData(), data.getFlags());
                photos.add(data.getData());
            }
            show();
        }

        /** Keeps read access until the pictures are copied, including across a rotation. */
        private void hold(Uri u, int flags) {
            int mode = flags & Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if (mode == 0) {
                mode = Intent.FLAG_GRANT_READ_URI_PERMISSION;
            }
            try {
                getContentResolver().takePersistableUriPermission(u, mode);
            } catch (SecurityException ignored) {
                // the temporary grant from the picker still covers the copy
            }
        }

        private void release(Uri u) {
            try {
                getContentResolver().releasePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // already released, or it was only a temporary grant
            }
        }

        private void back() {
            if (planning) {
                return;
            }
            gather();
            if (step == 0) {
                finish();
                return;
            }
            step--;
            show();
        }

        /** The first problem on this step or an earlier one. {@code through} is exclusive, in step indexes. */
        private CampaignWizard.Problem firstProblem(int through) {
            for (CampaignWizard.Problem p : CampaignWizard.problems(draft, seats)) {
                if (p.step.ordinal() < through) {
                    return p;
                }
            }
            return null;
        }

        private void gather() {
            CampaignWizard.Step which = CampaignWizard.STEPS[step];
            if (which == CampaignWizard.Step.BUSINESS) {
                draft.name = text("name");
                draft.business = text("business");
            } else if (which == CampaignWizard.Step.OFFER) {
                draft.offer = text("offer");
                draft.audience = text("audience");
                draft.goal = text("goal");
                draft.goalTarget = number("goalTarget", 0);
            } else if (which == CampaignWizard.Step.FACTS) {
                draft.tone = text("tone");
                draft.facts = text("facts");
                draft.avoid = text("avoid");
                draft.competitors = text("competitors");
                draft.colours = text("colours");
                draft.link = text("link");
                draft.whatsapp = text("whatsapp");
                draft.hashtags = text("hashtags");
            } else if (which == CampaignWizard.Step.PLAN) {
                draft.days = number("days", draft.days);
                draft.perDay = number("perDay", draft.perDay);
            }
        }

        private String text(String tag) {
            EditText e = body.findViewWithTag(tag);
            return e == null ? "" : e.getText().toString().trim();
        }

        private int number(String tag, int empty) {
            EditText e = body.findViewWithTag(tag);
            if (e == null) {
                return empty;
            }
            String t = e.getText().toString().trim();
            if (t.isEmpty()) {
                return tag.equals("goalTarget") ? 0 : empty;
            }
            try {
                return Integer.parseInt(t);
            } catch (NumberFormatException ex) {
                return -1;
            }
        }

        private TextView note(String s) {
            TextView t = Ui.text(this, s, 13, Ui.SUB, false);
            t.setPadding(0, 0, 0, Ui.dp(this, 8));
            return t;
        }

        private TextView label(String s) {
            TextView t = Ui.text(this, s, 13, Ui.TEXT, true);
            t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
            return t;
        }

        private EditText line(String tag, String hint, String value) {
            EditText e = Ui.field(this, hint, value == null ? "" : value, false, false);
            e.setTag(tag);
            return e;
        }

        private EditText area(String tag, String hint, String value) {
            EditText e = Ui.field(this, hint, value == null ? "" : value, false, true);
            e.setTag(tag);
            return e;
        }

        private EditText number(String tag, String hint, String value) {
            EditText e = Ui.field(this, hint, value == null ? "" : value, false, false);
            e.setTag(tag);
            e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            return e;
        }

        private View brandRow() {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(pick("This campaign only", draft.brandId.isEmpty(), () -> {
                gather();
                CampaignWizard.clearBrand(draft);
                show();
            }));
            for (Brand b : brands) {
                String name = b.name == null || b.name.isEmpty() ? b.business() : b.name;
                row.addView(pick(name, b.id.equals(draft.brandId), () -> {
                    gather();
                    CampaignWizard.useBrand(draft, b);
                    show();
                }));
            }
            android.widget.HorizontalScrollView sc = new android.widget.HorizontalScrollView(this);
            sc.setHorizontalScrollBarEnabled(false);
            sc.addView(row);
            return sc;
        }

        private String seatName(CampaignWizard.Seat s) {
            if (!s.direct) {
                return CampaignRunner.shown(s.network) + " · you share";
            }
            int same = 0;
            for (CampaignWizard.Seat o : seats) {
                if (o.direct && o.network.equals(s.network) && o.label.equals(s.label)) {
                    same++;
                }
            }
            String name = CampaignRunner.shown(s.network) + " · " + s.label;
            if (same > 1 && s.accountId.length() > 4) {
                name += " (" + s.accountId.substring(s.accountId.length() - 4) + ")";
            }
            return name;
        }

        private String windowName() {
            if (draft.postFrom == 8 * 60 && draft.postTo == 12 * 60) {
                return "Morning";
            }
            if (draft.postFrom == 12 * 60 && draft.postTo == 17 * 60) {
                return "Afternoon";
            }
            if (draft.postFrom == 17 * 60 && draft.postTo == 21 * 60) {
                return "Evening";
            }
            if (draft.postFrom == 8 * 60 && draft.postTo == 21 * 60) {
                return "Daytime";
            }
            return "Anytime";
        }

        private static int[] window(String name) {
            if ("Morning".equals(name)) {
                return new int[]{8 * 60, 12 * 60};
            }
            if ("Afternoon".equals(name)) {
                return new int[]{12 * 60, 17 * 60};
            }
            if ("Evening".equals(name)) {
                return new int[]{17 * 60, 21 * 60};
            }
            if ("Daytime".equals(name)) {
                return new int[]{8 * 60, 21 * 60};
            }
            return new int[]{-1, -1};
        }

        private String windowNote() {
            if (!CampaignPlanner.openWindow(draft.postFrom, draft.postTo)) {
                return "Anytime uses the hours each network is usually active.";
            }
            return "Every post is placed inside these hours, not in the middle of the night.";
        }

        private String estimateNote() {
            Campaign preview = CampaignWizard.build(draft, brands, products, seats, System.currentTimeMillis());
            if (preview == null) {
                return "The review step shows how many posts this will be, once the missing parts are filled in.";
            }
            int posts = CampaignWizard.estimate(preview);
            String cap = posts == ai.ibiko.social.campaign.CampaignPlanner.MOST_POSTS ? " That's the most one plan writes." : "";
            return "About " + posts + (posts == 1 ? " post" : " posts") + " across " + preview.days
                    + (preview.days == 1 ? " day." : " days.") + cap + " Nothing is posted until you approve the plan.";
        }

        private boolean evening(long at) {
            return at > 0 && at == CampaignWizard.sameDayAt(System.currentTimeMillis(), TimeZone.getDefault(), 18);
        }

        private boolean monday(long at) {
            return at > 0 && at == CampaignWizard.nextWeekday(System.currentTimeMillis(), TimeZone.getDefault(),
                    java.util.Calendar.MONDAY, 9);
        }

        private TextView pick(String label, boolean on, Runnable tap) {
            TextView t = Ui.text(this, label, 14, on ? Ui.PILL_TEXT : Ui.TEXT, on);
            t.setBackground(Ui.round(this, on ? Ui.PILL : Ui.FIELD, 0, 16));
            t.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            t.setMinHeight(Ui.dp(this, 48));
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> tap.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            lp.bottomMargin = Ui.dp(this, 8);
            t.setLayoutParams(lp);
            return t;
        }

        /** The plain dark colours to lay the pictures on, each chip with a dot of its colour. */
        private View groundRow() {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (String[] g : ai.ibiko.social.campaign.AdPoster.GROUNDS) {
                TextView t = pick(g[0], g[0].equalsIgnoreCase(draft.ground), () -> {
                    gather();
                    draft.ground = g[0];
                    show();
                });
                if (!g[1].isEmpty()) {
                    android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
                    dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    dot.setColor(android.graphics.Color.parseColor(g[1]));
                    dot.setStroke(Ui.dp(this, 1), 0x66FFFFFF);
                    int d = Ui.dp(this, 16);
                    dot.setSize(d, d);
                    t.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
                    t.setCompoundDrawablePadding(Ui.dp(this, 6));
                }
                row.addView(t);
            }
            android.widget.HorizontalScrollView sc = new android.widget.HorizontalScrollView(this);
            sc.setHorizontalScrollBarEnabled(false);
            sc.addView(row);
            return sc;
        }

        private View choiceRow(String[] values, String current, java.util.function.Consumer<String> tap) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (String v : values) {
                row.addView(pick(v, v.equalsIgnoreCase(current), () -> {
                    gather();
                    tap.accept(v);
                    show();
                }));
            }
            android.widget.HorizontalScrollView sc = new android.widget.HorizontalScrollView(this);
            sc.setHorizontalScrollBarEnabled(false);
            sc.addView(row);
            return sc;
        }

        private TextView toggleChip(String label, boolean on, java.util.function.Consumer<Boolean> tap) {
            TextView t = pick(label, on, () -> {
                gather();
                tap.accept(!on);
                show();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(this, 8);
            t.setLayoutParams(lp);
            return t;
        }

    }
}
