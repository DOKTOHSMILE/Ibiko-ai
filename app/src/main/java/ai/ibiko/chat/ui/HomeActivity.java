package ai.ibiko.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.ReplyDraft;
import ai.ibiko.social.campaign.Sales;
import ai.ibiko.social.campaign.SalesBot;
import ai.ibiko.social.campaign.TodayPlan;
import ai.ibiko.social.campaign.TodaySummary;

/**
 * The marketing Home: three lines (the goal and sales so far, what needs a tap, what goes out today), then the week's
 * actions: plan a week, tap Sold, draft a WhatsApp reply, and stop everything at once.
 */
public class HomeActivity extends TabsActivity {
    @Override
    protected String startTab() {
        return TabBar.HOME;
    }

    static final String PREFS = Page.PREFS, STOPPED = Page.STOPPED;
    public static final String FIRST = Page.FIRST;

    public static boolean opensFirst(android.content.Context c) {
        return Page.opensFirst(c);
    }

    static double goalDone(Campaign goal, List<Sales.Sale> sales, long now) {
        return Page.goalDone(goal, sales, now);
    }

    /** The page itself: the screen's own code, shown in the tab screen's pager. */
    static final class Page extends TabPage {
        Page(TabsActivity host) {
            super(host, TabBar.HOME);
        }

        /** The campaigns the emergency stop paused, so Resume starts exactly those again. */
        static final String PREFS = "ibiko_home", STOPPED = "stopped";
        /** In the "ibiko" settings: whether Ibiko opens on Home once a business is set up. */
        public static final String FIRST = "home_first";

        /** Whether Ibiko opens on Home: a business or campaign is set up, and the person hasn't turned it off. */
        public static boolean opensFirst(android.content.Context c) {
            if (!c.getSharedPreferences("ibiko", MODE_PRIVATE).getBoolean(FIRST, true)) {
                return false;
            }
            try {
                return !ai.ibiko.social.campaign.CampaignRunner.brands(c).all().isEmpty()
                        || !ai.ibiko.social.campaign.CampaignRunner.store(c).all().isEmpty();
            } catch (RuntimeException e) {
                return false; // never keeps the app from opening
            }
        }

        private LinearLayout body;
        private TextView business;
        private final TimeZone zone = TimeZone.getDefault();

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            Ui.init(this);
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(Ui.BG);
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
            head.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4)); // Home has no close: it's the first screen
            head.addView(Ui.text(this, "Home", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
            business = Ui.text(this, "", 13, Ui.TEXT, true);
            business.setTag("home_business");
            business.setGravity(Gravity.CENTER_VERTICAL);
            business.setSingleLine(true);
            business.setEllipsize(android.text.TextUtils.TruncateAt.END);
            business.setMaxWidth(Ui.dp(this, 136)); // a long name ends in …
            business.setMinWidth(Ui.dp(this, 48));
            business.setMinHeight(Ui.dp(this, 48)); // the tap target stays 48dp
            business.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 10), 0);
            business.setBackground(new android.graphics.drawable.InsetDrawable(Ui.round(this, Ui.SURFACE, Ui.LINE, 20), 0,
                    Ui.dp(this, 4), 0, Ui.dp(this, 4))); // a 40dp pill inside the 48dp tap target
            android.graphics.drawable.Drawable chevron = getDrawable(ai.ibiko.R.drawable.ic_chevron_down).mutate();
            chevron.setTint(Ui.SUB);
            chevron.setBounds(0, 0, Ui.dp(this, 16), Ui.dp(this, 16));
            business.setCompoundDrawablesRelative(null, null, chevron, null);
            business.setCompoundDrawablePadding(Ui.dp(this, 4));
            Ui.press(business);
            business.setOnClickListener(v -> switchBusiness());
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
            bl.rightMargin = Ui.dp(this, 6);
            head.addView(business, bl);
            // the AI model that plans the marketing: one tap to change it
            head.addView(ModelPicker.pill(this, host));
            TextView more = Ui.text(this, "\u22EE", 22, Ui.TEXT, true);
            more.setTag("home_menu");
            more.setGravity(Gravity.CENTER);
            more.setMinWidth(Ui.dp(this, 48));
            more.setMinHeight(Ui.dp(this, 48));
            more.setContentDescription("Menu");
            more.setOnClickListener(this::menu);
            // Ibiko's chat, one tap from Home's top bar
            android.widget.ImageView chat = Ui.icon(this, ai.ibiko.R.drawable.ic_ibiko_chat, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
            chat.setTag("home_chat");
            chat.setContentDescription("Chat with Ibiko");
            chat.setOnClickListener(v -> open("Chat with Ibiko"));
            head.addView(chat);
            head.addView(more);
            root.addView(head);
            body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            int pad = Ui.dp(this, 16);
            body.setPadding(pad, 0, pad, Ui.dp(this, 24));
            ScrollView scroll = new ScrollView(this);
            scroll.addView(body);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
            setContentView(root);
        }

        @Override
        protected void onResume() {
            super.onResume();
            showBusiness();
            draw();
        }

        /** The business being worked on, in the top bar; tapping it switches to another or adds one. */
        void showBusiness() {
            Brand b = CampaignRunner.brands(this).current();
            business.setVisibility(b == null ? android.view.View.GONE : android.view.View.VISIBLE);
            if (b != null) {
                String name = b.name.trim().isEmpty() ? "My business" : b.name.trim();
                business.setText(name);
                business.setContentDescription("Business: " + name + ". Switch business");
            }
        }

        void switchBusiness() {
            final List<Brand> all = CampaignRunner.brands(this).all();
            Brand now = CampaignRunner.brands(this).current();
            String[] names = new String[all.size() + 1];
            int current = -1;
            for (int i = 0; i < all.size(); i++) {
                names[i] = all.get(i).name.trim().isEmpty() ? "My business" : all.get(i).name.trim();
                if (now != null && now.id.equals(all.get(i).id)) {
                    current = i;
                }
            }
            names[all.size()] = "+ Add a business";
            final int on = current;
            // the business in use has a check icon before it
            android.widget.ArrayAdapter<String> rows = new android.widget.ArrayAdapter<String>(this,
                    android.R.layout.simple_list_item_1, names) {
                @Override
                public android.view.View getView(int i, android.view.View old, android.view.ViewGroup parent) {
                    TextView t = (TextView) super.getView(i, old, parent);
                    return Ui.mark(t, i == on ? Boolean.TRUE : null);
                }
            };
            new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Which business?").setAdapter(rows, (d, w) -> {
                if (w == all.size()) {
                    startActivity(new Intent(this, BusinessSetupActivity.class).putExtra(BusinessSetupActivity.EXTRA_NEW, true));
                    return;
                }
                try {
                    CampaignRunner.brands(this).use(all.get(w).id);
                } catch (java.io.IOException e) {
                    android.widget.Toast.makeText(this, "Couldn't switch.", android.widget.Toast.LENGTH_SHORT).show();
                }
                showBusiness();
                draw();
            }).setNegativeButton("Cancel", null).show();
        }

        /** The main menu: everything that isn't one of the five tabs, so no screen is out of reach from Home. */
        // kept short: Ibiko's chat is the bar at the top of Home, the tabs below hold posts, campaigns and results,
        // and Settings holds accounts, autopilot, payments and notifications
        static final String[] MENU = {"Deals", "Clients and reports", "Catalog", "Your business", "Settings"};

        void menu(android.view.View anchor) {
            android.widget.PopupMenu m = new android.widget.PopupMenu(this, anchor);
            for (int i = 0; i < MENU.length; i++) {
                m.getMenu().add(0, i, i, MENU[i]);
            }
            m.setOnMenuItemClickListener(item -> {
                open(MENU[item.getItemId()]);
                return true;
            });
            m.show();
        }

        /** Opens one of the menu's items by its name. */
        void open(String item) {
            Class<?> to;
            switch (item) {
                case "Chat with Ibiko":
                    startActivity(new Intent(this, ai.ibiko.MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                    return;
                case "Library":
                    startActivity(LibraryActivity.intent(this, LibraryActivity.MEDIA));
                    return;
                case "Today's posts": to = TodayActivity.class; break;
                case "Campaigns": to = CampaignsActivity.class; break;
                case "Catalog": to = CatalogActivity.class; break;
                case "Deals": to = DealsActivity.class; break;
                case "Clients and reports": to = ClientsActivity.class; break;
                case "Notifications": to = NotificationsActivity.class; break;
                case "Your business": to = BusinessSetupActivity.class; break;
                case "Social accounts": to = SettingsSocialActivity.class; break;
                case "Autopilot and limits": to = SettingsAutonomyActivity.class; break;
                case "Payments": to = PaymentsActivity.class; break;
                default: to = SettingsActivity.class; break;
            }
            startActivity(new Intent(this, to));
        }

        /** The Autopilot card: progress against the month's goal and what to change, each approved by the owner. */
        private void autopilot(List<Campaign> all) {
            String said = getSharedPreferences(BusinessSetupActivity.PREFS, MODE_PRIVATE).getString(BusinessSetupActivity.GOAL, "");
            final ai.ibiko.marketing.Autopilot.Review r = ai.ibiko.marketing.Autopilot.review(
                    ai.ibiko.marketing.StrategyPlanner.goal(said), all, CampaignRunner.sales(this).all(),
                    ai.ibiko.marketing.CustomerStore.of(this).all(),
                    ai.ibiko.marketing.Experiment.load(ai.ibiko.marketing.Experiment.file(this)),
                    ai.ibiko.marketing.PaidCampaign.load(ai.ibiko.marketing.PaidCampaign.file(this)), System.currentTimeMillis());
            LinearLayout card = Cards.actionCard(this, "Autopilot", r.progress, null, null);
            card.setTag("autopilot");
            for (int i = 0; i < r.proposals.size() && i < 4; i++) {
                final ai.ibiko.marketing.Autopilot.Proposal p = r.proposals.get(i);
                card.addView(Ui.text(this, p.what, 15, Ui.TEXT, true), Ui.wide(this, 10));
                card.addView(Ui.text(this, p.why, 13, Ui.SUB, false), Ui.wide(this, 2));
                if (!p.action.isEmpty()) {
                    TextView yes = Ui.button(this, p.action.startsWith("pause:") || p.action.startsWith("shift:") ? "Approve" : "Open", true);
                    yes.setTag("autopilot_yes_" + i);
                    yes.setOnClickListener(v -> act(p));
                    card.addView(yes, Ui.wide(this, 6));
                }
            }
            if (r.proposals.isEmpty() && r.target > 0) {
                card.addView(Ui.text(this, "Nothing to change: keep going.", 13, Ui.SUB, false), Ui.wide(this, 6));
            }
            body.addView(card, Ui.wide(this, 12));
        }

        private void act(ai.ibiko.marketing.Autopilot.Proposal p) {
            if (p.action.startsWith("pause:")) {
                CampaignRunner.setRunning(this, p.action.substring(6), false); // reversible: Resume on the campaign
                android.widget.Toast.makeText(this, "Paused. You can resume it from the campaign.", android.widget.Toast.LENGTH_SHORT).show();
                draw();
            } else if (p.action.startsWith("shift:")) {
                shift(p.action.substring(6));
            } else if ("inbox".equals(p.action)) {
                startActivity(new Intent(this, InboxActivity.class));
            } else if ("experiments".equals(p.action)) {
                startActivity(new Intent(this, ExperimentsActivity.class));
            }
        }

        /** Saves the new ad split and shows what to change in Ads Manager; Ibiko never changes the ads or spends itself. */
        private void shift(String id) {
            java.io.File f = ai.ibiko.marketing.PaidCampaign.file(this);
            List<ai.ibiko.marketing.PaidCampaign> paid = ai.ibiko.marketing.PaidCampaign.load(f);
            for (ai.ibiko.marketing.PaidCampaign pc : paid) {
                if (!pc.id.equals(id)) {
                    continue;
                }
                pc.count(ai.ibiko.marketing.CustomerStore.of(this).all());
                ai.ibiko.marketing.PaidCampaign.Ad[] two = pc.shiftable();
                if (two == null) {
                    break;
                }
                ai.ibiko.marketing.PaidCampaign.shift(two[0], two[1]);
                StringBuilder how = new StringBuilder("In Ads Manager, set each ad's budget like this:");
                for (ai.ibiko.marketing.PaidCampaign.Ad ad : pc.ads) {
                    how.append("\n").append(ad.angle).append(" ad (ref ").append(ad.code).append("): ")
                            .append(ad.share).append("%, ").append(ai.ibiko.marketing.PaidCampaign.naira(pc.budget * ad.share / 100));
                }
                how.append("\n\nThe total stays ").append(ai.ibiko.marketing.PaidCampaign.naira(pc.budget)).append(".");
                try {
                    ai.ibiko.marketing.PaidCampaign.save(f, paid);
                } catch (java.io.IOException e) {
                    android.widget.Toast.makeText(this, "Couldn't save the new split.", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                new android.app.AlertDialog.Builder(this).setTitle("New split for the " + pc.product + " ads")
                        .setMessage(how.toString()).setPositiveButton("Done", null).show();
                draw();
                return;
            }
            android.widget.Toast.makeText(this, "Nothing to move now.", android.widget.Toast.LENGTH_SHORT).show();
            draw();
        }

        void draw() {
            body.removeAllViews();
            long now = System.currentTimeMillis();
            List<Campaign> all = CampaignRunner.store(this).all();
            List<Sales.Sale> sales = CampaignRunner.sales(this).all();
            long week = now - 7L * 24 * 3600_000L;

            // 1. the goal, and sales so far
            Campaign goal = null;
            for (Campaign c : all) {
                if (c.status == Campaign.Status.ACTIVE && c.goalTarget > 0) {
                    goal = c;
                    break;
                }
            }
            String sold = "Sold this week: " + Sales.count(sales, week) + " (" + Sales.naira(Sales.total(sales, week)) + ")";
            if (all.isEmpty()) {
                body.addView(Cards.emptyState(this, "Your marketing starts here", "Tell Ibiko what you sell and what you want"
                        + " (e.g. \u201cget 30 customers this month\u201d). It plans a week of posts for you to approve.",
                        "Plan my first week", v -> startActivity(new Intent(this, CampaignRunner.brands(this).all().isEmpty()
                                ? BusinessSetupActivity.class : CampaignWizardActivity.class))), Ui.wide(this, 12));
            } else if (goal == null) {
                body.addView(Cards.goalBar(this, "No goal set yet. Plan a week and say what you want, e.g. \u201cget 30 customers this month\u201d.",
                        0, 0, "", sold), Ui.wide(this, 12));
            } else {
                body.addView(Cards.goalBar(this, goal.name, goalDone(goal, sales, now), goal.goalTarget, goal.goalKind, sold),
                        Ui.wide(this, 12));
            }

            // what changed in this release, until it is closed
            if (Advanced.whatsNew(this)) {
                LinearLayout news = Cards.actionCard(this, "What's new", Advanced.WHATS_NEW, "Got it", null);
                TextView ok = Ui.button(this, "Got it", false);
                ok.setTag("whats_new_ok");
                ok.setOnClickListener(v -> {
                    Advanced.closeWhatsNew(this);
                    ((android.view.ViewGroup) news.getParent()).removeView(news);
                });
                news.addView(ok, Ui.wide(this, 10));
                body.addView(news, Ui.wide(this, 12));
            }

            // what is left to set up, until it is all done
            java.util.List<ai.ibiko.marketing.SetupChecklist.Item> setup = checklist(all);
            ai.ibiko.marketing.SetupChecklist.Item nextStep = ai.ibiko.marketing.SetupChecklist.next(setup);
            if (nextStep != null) {
                LinearLayout card = Cards.actionCard(this, "Set up (" + ai.ibiko.marketing.SetupChecklist.done(setup) + " of " + setup.size() + ")",
                        "", nextStep.label, v -> openStep(nextStep.key));
                card.removeViewAt(1); // the empty body: each step is a line with a check icon or an empty ring
                int at = 1;
                for (ai.ibiko.marketing.SetupChecklist.Item i : setup) {
                    TextView line = Ui.checkLine(this, i.label, i.done, 15);
                    line.setTag("setup_" + i.key);
                    card.addView(line, at++, Ui.wide(this, 4));
                }
                body.addView(card, Ui.wide(this, 12));
            }

            // deals that have gone quiet: a customer waiting on an offer, a payment, or delivery
            List<ai.ibiko.marketing.Deal> quiet = ai.ibiko.marketing.Deal.quiet(ai.ibiko.marketing.DealStore.of(this).all(),
                    System.currentTimeMillis());
            if (!quiet.isEmpty()) {
                LinearLayout deals = Cards.actionCard(this, "Deals to follow up (" + quiet.size() + ")", "",
                        "Open deals", v -> startActivity(DealsActivity.intent(this)));
                deals.removeViewAt(1);
                deals.setTag("home_deals");
                for (int k = 0; k < Math.min(3, quiet.size()); k++) {
                    final ai.ibiko.marketing.Deal d = quiet.get(k);
                    TextView line = Ui.text(this, d.product + ": " + d.nudge(), 15, Ui.TEXT, false);
                    line.setTag("home_deal_" + d.id);
                    line.setMinHeight(Ui.dp(this, 48));
                    line.setGravity(Gravity.CENTER_VERTICAL);
                    line.setOnClickListener(v -> startActivity(DealsActivity.open(this, d.id)));
                    Ui.press(line);
                    deals.addView(line, 1 + k, Ui.wide(this, 2));
                }
                body.addView(deals, Ui.wide(this, 12));
            }

            // the strategy for the goal, to approve or change
            final ai.ibiko.marketing.StrategyPlanner.Strategy strategy = PlanCard.strategy(this);
            if (PlanCard.waiting(this, strategy)) {
                LinearLayout card = Cards.actionCard(this, "Your plan", strategy.card(), null, null);
                LinearLayout buttons = new LinearLayout(this);
                TextView yes = Ui.button(this, "Approve", true);
                yes.setTag("plan_approve");
                yes.setOnClickListener(v -> {
                    PlanCard.approve(this, strategy);
                    startActivity(new Intent(this, CampaignWizardActivity.class));
                });
                TextView change = Ui.button(this, "Change", false);
                change.setTag("plan_change");
                change.setOnClickListener(v -> startActivity(new Intent(this, BusinessSetupActivity.class)));
                buttons.addView(yes, new LinearLayout.LayoutParams(0, -2, 1f));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
                cl.leftMargin = Ui.dp(this, 8);
                buttons.addView(change, cl);
                card.addView(buttons, Ui.wide(this, 10));
                body.addView(card, Ui.wide(this, 12));
            }

            // Autopilot: the goal's pace and the changes it proposes, each for the owner's yes
            if (strategy != null && !PlanCard.waiting(this, strategy)) {
                autopilot(all);
            }

            // ask Ibiko anything about the business
            LinearLayout ask = new LinearLayout(this);
            ask.setGravity(Gravity.CENTER_VERTICAL);
            final android.widget.EditText q = Ui.field(this, "Ask Ibiko, e.g. \u201cwhat should I post today?\u201d", "", false, false);
            q.setTag("home_ask");
            ask.addView(q, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView go = Ui.button(this, "Ask", true);
            go.setMinWidth(Ui.dp(this, 64));
            go.setOnClickListener(v -> askIbiko(q.getText().toString()));
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
            gl.leftMargin = Ui.dp(this, 8);
            ask.addView(go, gl);
            body.addView(ask, Ui.wide(this, 12));

            // this week at a glance
            int posted = 0, failed = 0;
            for (Campaign c : all) {
                for (Campaign.Item it : c.items) {
                    if (it.state == Campaign.State.POSTED && it.postedAt >= week) {
                        posted++;
                    } else if (it.state == Campaign.State.FAILED && it.at >= week) {
                        failed++;
                    }
                }
            }
            body.addView(Cards.row(this, Cards.statTile(this, "Posted", String.valueOf(posted), "this week"),
                    Cards.statTile(this, "Sold", Sales.naira(Sales.total(sales, week)), Sales.count(sales, week) + " sales"),
                    Cards.statTile(this, "Failed", String.valueOf(failed), failed == 0 ? "all good" : "see Today")), Ui.wide(this, 12));

            // 2. what needs a tap
            TodayPlan plan = TodayPlan.of(all, now, zone);
            StringBuilder need = new StringBuilder();
            for (int i = 0; i < plan.needs.size() && i < 3; i++) {
                need.append(i == 0 ? "" : "\n").append("\u2022 ").append(TodayPlan.why(plan.needs.get(i)));
            }
            if (plan.needs.size() > 3) {
                need.append("\n\u2026 and ").append(plan.needs.size() - 3).append(" more");
            }
            body.addView(Cards.actionCard(this, "Needs you", plan.needs.isEmpty() ? "Nothing right now." : need.toString(),
                    plan.needs.isEmpty() ? null : "Review and approve",
                    v -> startActivity(new Intent(this, TodayActivity.class))), Ui.wide(this, 12));

            // 3. today
            TodaySummary t = TodaySummary.of(all, now, zone);
            String next = t.next > 0 ? "Next: " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date(t.next))
                    + (t.nextNetwork.isEmpty() ? "" : " on " + CampaignRunner.shown(t.nextNetwork)) : "";
            android.widget.LinearLayout today = Cards.actionCard(this, "Today", t.posted + " posted, " + t.toGo + " to go"
                    + (t.failed > 0 ? ", " + t.failed + " failed" : "") + (t.late > 0 ? ", " + t.late + " late" : "")
                    + (next.isEmpty() ? "" : "\n" + next), null, null);
            today.setOnClickListener(v -> startActivity(new Intent(this, TodayActivity.class)));
            body.addView(today, Ui.wide(this, 12));

            // actions (Ibiko's chat is the icon in the top bar)
            TextView plan7 = Ui.button(this, "Plan a week of posts", true);
            plan7.setTag("home_plan");
            plan7.setOnClickListener(v -> startActivity(new Intent(this, CampaignWizardActivity.class)));
            body.addView(plan7, Ui.wide(this, 10));
            TextView campaigns = Ui.button(this, "Your campaigns", false);
            campaigns.setTag("home_campaigns");
            campaigns.setOnClickListener(v -> startActivity(new Intent(this, CampaignsActivity.class)));
            body.addView(campaigns, Ui.wide(this, 10));
            TextView soldBtn = Ui.button(this, "Sold! Record a sale", true);
            soldBtn.setOnClickListener(v -> sold(all));
            body.addView(soldBtn, Ui.wide(this, 10));
            TextView reply = Ui.button(this, "Draft a WhatsApp reply", false);
            reply.setOnClickListener(v -> reply());
            body.addView(reply, Ui.wide(this, 10));
            boolean stopped = getSharedPreferences(PREFS, MODE_PRIVATE).contains(STOPPED); // also stops the agent, even with no campaign running
            TextView stop = Ui.button(this, stopped ? "Resume the stopped campaigns" : "Stop everything", false);
            stop.setOnClickListener(v -> stop(all, stopped));
            body.addView(stop, Ui.wide(this, 10));
            LinearLayout more = new LinearLayout(this);
            more.addView(link("Products", new Intent(this, CatalogActivity.class)), new LinearLayout.LayoutParams(0, -2, 1f));
            more.addView(link("Results", LibraryActivity.intent(this, LibraryActivity.RESULTS)), new LinearLayout.LayoutParams(0, -2, 1f));
            more.addView(link("Accounts", new Intent(this, SettingsSocialActivity.class)), new LinearLayout.LayoutParams(0, -2, 1f));
            body.addView(more, Ui.wide(this, 14));
        }

        /** A quiet link under the actions, opening the screen that does that job. */
        private TextView link(String label, Intent to) {
            TextView t = Ui.text(this, label, 14, Ui.ACCENT, true);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Ui.dp(this, 48));
            t.setTag("home_" + label.toLowerCase(java.util.Locale.ROOT));
            t.setOnClickListener(v -> startActivity(to));
            return t;
        }

        /** The setup checklist from what is saved on the phone. */
        private java.util.List<ai.ibiko.marketing.SetupChecklist.Item> checklist(List<Campaign> all) {
            boolean photo = false;
            List<Product> products = CampaignRunner.catalog(this).all();
            for (Product p : products) {
                photo |= !p.photo.isEmpty() && !p.price.trim().isEmpty();
            }
            String goalSet = getSharedPreferences(BusinessSetupActivity.PREFS, MODE_PRIVATE).getString(BusinessSetupActivity.GOAL, "");
            boolean goal = !goalSet.trim().isEmpty();
            for (Campaign c : all) {
                goal |= c.goalTarget > 0;
            }
            boolean tested = !getSharedPreferences(ai.ibiko.social.campaign.TestPost.PREFS, MODE_PRIVATE)
                    .getString(ai.ibiko.social.campaign.TestPost.URL, "").isEmpty();
            return ai.ibiko.marketing.SetupChecklist.of(!CampaignRunner.brands(this).all().isEmpty(), photo, goal,
                    ai.ibiko.social.ApiPoster.ready(this, ai.ibiko.social.Platform.FACEBOOK), tested);
        }

        private void openStep(String key) {
            Class<?> to = "product".equals(key) ? CatalogActivity.class
                    : "network".equals(key) || "test".equals(key) ? SettingsSocialActivity.class : BusinessSetupActivity.class;
            startActivity(new Intent(this, to));
        }

        /** Sends the question to the chat underneath, which answers it as if typed there. */
        private void askIbiko(String words) {
            if (words.trim().isEmpty()) {
                return;
            }
            startActivity(new Intent(this, ai.ibiko.MainActivity.class).putExtra(ai.ibiko.MainActivity.ASK, words.trim())
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        }

        /** How far the goal is: its sales (in naira for a money goal), else every sale this month. */
        static double goalDone(Campaign goal, List<Sales.Sale> sales, long now) {
            boolean money = goal.goalKind.contains("\u20a6") || goal.goalKind.toLowerCase(java.util.Locale.ROOT).contains("naira");
            double tagged = 0, month = 0;
            for (Sales.Sale s : sales) {
                double v = money ? s.amount : 1;
                if (goal.id.equals(s.campaign)) {
                    tagged += v;
                }
                if (s.at >= now - 30L * 24 * 3600_000L) {
                    month += v;
                }
            }
            return tagged > 0 ? tagged : month;
        }

        /** Emergency stop: pauses every running campaign at once; Resume starts the same ones again. */
        private void stop(List<Campaign> all, boolean stopped) {
            android.content.SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            if (stopped) {
                for (String id : p.getStringSet(STOPPED, new java.util.HashSet<String>())) {
                    CampaignRunner.setRunning(this, id, true);
                }
                p.edit().remove(STOPPED).apply();
                draw();
                return;
            }
            new AlertDialog.Builder(this).setTitle("Stop everything?")
                    .setMessage("Every running campaign pauses now: no posts go out until you tap Resume.")
                    .setPositiveButton("Stop", (d, w) -> {
                        java.util.Set<String> ids = new java.util.HashSet<String>();
                        for (Campaign c : all) {
                            if (c.status == Campaign.Status.ACTIVE) {
                                ids.add(c.id);
                                CampaignRunner.setRunning(this, c.id, false);
                            }
                        }
                        p.edit().putStringSet(STOPPED, ids).apply();
                        android.widget.Toast.makeText(this, ids.size() + " campaigns paused.", android.widget.Toast.LENGTH_SHORT).show();
                        draw();
                    }).setNegativeButton("Cancel", null).show();
        }

        /** Sold: the amount, the product, and the post that brought it (if they know). */
        private void sold(List<Campaign> all) {
            final List<Product> products = CampaignRunner.catalog(this).all();
            final List<String[]> posts = new ArrayList<String[]>(); // {campaign id, item id, label}
            long since = System.currentTimeMillis() - 14L * 24 * 3600_000L;
            for (Campaign c : all) {
                for (Campaign.Item it : c.items) {
                    if (it.state == Campaign.State.POSTED && it.postedAt >= since) {
                        String w = it.text.replaceAll("\\s+", " ").trim();
                        posts.add(new String[]{c.id, it.id, it.code() + " · " + CampaignRunner.shown(it.network) + " · "
                                + (w.length() > 40 ? w.substring(0, 40) + "…" : w)});
                    }
                }
            }
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(this, 20);
            box.setPadding(p, Ui.dp(this, 8), p, 0);
            final android.widget.EditText amount = Ui.field(this, "Amount in naira, e.g. 18000", "", false, false);
            amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            box.addView(amount);
            final android.widget.Spinner product = spinner(names(products, "Which product? (not sure)"));
            box.addView(product, Ui.wide(this, 8));
            List<String> postNames = new ArrayList<String>();
            postNames.add("Which post brought it? (not sure)");
            for (String[] x : posts) {
                postNames.add(x[2]);
            }
            final android.widget.Spinner post = spinner(postNames);
            box.addView(post, Ui.wide(this, 8));
            product.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(android.widget.AdapterView<?> a, android.view.View v, int i, long id) {
                    if (i > 0 && amount.getText().toString().trim().isEmpty()) {
                        String digits = products.get(i - 1).price.replaceAll("[^0-9]", "");
                        if (digits.length() > 0 && digits.length() <= 12) {
                            amount.setText(digits); // the catalog's price, to change if it sold for less
                        }
                    }
                }

                @Override
                public void onNothingSelected(android.widget.AdapterView<?> a) {
                }
            });
            new AlertDialog.Builder(this).setTitle("Record a sale").setView(box)
                    .setPositiveButton("Save", (d, w) -> {
                        Sales.Sale s = new Sales.Sale();
                        s.at = System.currentTimeMillis();
                        try {
                            s.amount = Long.parseLong(amount.getText().toString().replaceAll("[^0-9]", ""));
                        } catch (NumberFormatException e) {
                            s.amount = 0;
                        }
                        int pi = product.getSelectedItemPosition();
                        s.product = pi > 0 ? products.get(pi - 1).id : "";
                        int qi = post.getSelectedItemPosition();
                        if (qi > 0) {
                            s.campaign = posts.get(qi - 1)[0];
                            s.item = posts.get(qi - 1)[1];
                        }
                        try {
                            CampaignRunner.sales(this).add(s);
                            android.widget.Toast.makeText(this, "Sale saved. Next week's plan learns from it.", android.widget.Toast.LENGTH_SHORT).show();
                        } catch (java.io.IOException e) {
                            android.widget.Toast.makeText(this, "The sale couldn't be saved.", android.widget.Toast.LENGTH_SHORT).show();
                        }
                        draw();
                    }).setNegativeButton("Cancel", null).show();
        }

        /** A reply drafted from the business's facts and products; the owner sends it from their own WhatsApp. */
        private void reply() {
            final List<Product> products = CampaignRunner.catalog(this).all();
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(this, 20);
            box.setPadding(p, Ui.dp(this, 8), p, 0);
            final android.widget.EditText message = Ui.field(this, "Paste the customer's message", "", false, true);
            box.addView(message);
            final android.widget.Spinner product = spinner(names(products, "About which product? (any)"));
            box.addView(product, Ui.wide(this, 8));
            new AlertDialog.Builder(this).setTitle("Draft a WhatsApp reply").setView(box)
                    .setPositiveButton("Draft", (d, w) -> {
                        final String said = message.getText().toString();
                        final int pi = product.getSelectedItemPosition();
                        final android.content.Context app = getApplicationContext();
                        android.widget.Toast.makeText(this, "Drafting…", android.widget.Toast.LENGTH_SHORT).show();
                        ai.ibiko.Background.run("ibiko-reply-draft", () -> {
                            Brand b = CampaignRunner.brands(app).current();
                            SalesBot.Draft dr = null;
                            try {
                                dr = ReplyDraft.draft(ai.ibiko.social.campaign.CampaignStudio.brain(app), b, products,
                                        pi > 0 ? products.get(pi - 1).id : "", said);
                            } catch (RuntimeException ignored) {
                                // shown as not drafted
                            }
                            final SalesBot.Draft got = dr;
                            runOnUiThread(() -> showDraft(got));
                        });
                    }).setNegativeButton("Cancel", null).show();
        }

        private void showDraft(SalesBot.Draft d) {
            if (d == null) {
                new AlertDialog.Builder(this).setTitle("No draft").setMessage("Ibiko couldn't draft a reply. Check that an AI model is set"
                        + " up in Settings, and that the message isn't empty.").setPositiveButton("OK", null).show();
                return;
            }
            final String text = d.reply;
            new AlertDialog.Builder(this).setTitle(d.handover ? "Draft (this one needs you: check it)" : "Draft reply").setMessage(text)
                    .setPositiveButton("Send in WhatsApp", (x, w) -> {
                        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                        for (String pkg : ai.ibiko.social.campaign.WhatsApp.APPS) {
                            try {
                                startActivity(new Intent(send).setPackage(pkg));
                                return;
                            } catch (RuntimeException ignored) {
                                // not installed: the next
                            }
                        }
                        startActivity(Intent.createChooser(send, "Send with"));
                    })
                    .setNeutralButton("Copy", (x, w) -> {
                        android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                        if (cm != null) {
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("reply", text));
                        }
                        android.widget.Toast.makeText(this, "Copied.", android.widget.Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Close", null).show();
        }

        private android.widget.Spinner spinner(List<String> items) {
            android.widget.Spinner s = new android.widget.Spinner(this);
            android.widget.ArrayAdapter<String> a = new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items);
            a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            s.setAdapter(a);
            return s;
        }

        private static List<String> names(List<Product> products, String first) {
            List<String> out = new ArrayList<String>();
            out.add(first);
            for (Product p : products) {
                out.add(p.line().length() > 50 ? p.line().substring(0, 50) + "…" : p.line());
            }
            return out;
        }
    }
}
