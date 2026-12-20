package ai.ibiko.chat.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignBoard;
import ai.ibiko.social.campaign.CampaignMedia;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Library;
import ai.ibiko.social.campaign.Results;
import java.io.File;
import java.util.List;

/**
 * The Activity tab, what the business has going on. It opens on the overview, a grid of what to keep an eye on (posts,
 * customers, new comments, performance, notifications, followers, campaigns, sales, media, accounts), each with its
 * number and opening where it is shown in full; then three lists from all campaigns: the campaigns (running first,
 * then coming up, each one tap from its page), the results (every post that went out, best first, with its numbers and
 * a link to it) and the media library (every picture and video by the day it was made, each opening with its details
 * and Share, Use again, Edit and Delete).
 */
public class LibraryActivity extends TabsActivity {
    @Override
    protected String startTab() {
        return TabBar.RESULTS;
    }

    public static final String EXTRA_TAB = Page.EXTRA_TAB;
    public static final String MEDIA = Page.MEDIA, RESULTS = Page.RESULTS, CAMPAIGNS = Page.CAMPAIGNS, OVERVIEW = Page.OVERVIEW;

    public static Intent intent(android.content.Context c, String tab) {
        return Page.intent(c, tab);
    }

    /** The page itself: the screen's own code, shown in the tab screen's pager. */
    static final class Page extends TabPage {
        Page(TabsActivity host) {
            super(host, TabBar.RESULTS);
        }

        public static final String EXTRA_TAB = "tab";
        public static final String MEDIA = "media", RESULTS = "results", CAMPAIGNS = "campaigns", OVERVIEW = "overview";

        private LinearLayout body;
        private String tab = MEDIA;
        private TextView overviewTab, campaignsTab, mediaTab, resultsTab;
        private TopBar bar;

        public static Intent intent(android.content.Context c, String tab) {
            return new Intent(c, LibraryActivity.class).putExtra(EXTRA_TAB, tab);
        }

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            Ui.init(this);
            String asked = getIntent().getStringExtra(EXTRA_TAB);
            // a tab of the app opens on the overview
            tab = MEDIA.equals(asked) || RESULTS.equals(asked) || CAMPAIGNS.equals(asked) ? asked : OVERVIEW;
            // the frame (top bar, Campaigns / Results / Media, scroll, body) is res/layout/page_results.xml
            LinearLayout root = (LinearLayout) inflate(ai.ibiko.R.layout.page_results);
            root.setBackgroundColor(Ui.BG);
            // the top bar (business, model, chat, menu) is the same on every tab: res/layout/top_bar.xml
            bar = TopBar.bind(this, root, MEDIA.equals(asked) && host.closable(this) ? "Library" : "Activity", () -> show(tab));
            overviewTab = pill(root.findViewById(ai.ibiko.R.id.results_overview));
            overviewTab.setOnClickListener(v -> show(OVERVIEW));
            campaignsTab = pill(root.findViewById(ai.ibiko.R.id.results_campaigns));
            campaignsTab.setOnClickListener(v -> show(CAMPAIGNS));
            mediaTab = pill(root.findViewById(ai.ibiko.R.id.results_media));
            resultsTab = pill(root.findViewById(ai.ibiko.R.id.results_posts));
            mediaTab.setOnClickListener(v -> show(MEDIA));
            resultsTab.setOnClickListener(v -> show(RESULTS));
            body = root.findViewById(ai.ibiko.R.id.page_body);
            setContentView(root);
        }

        @Override
        protected void onResume() {
            super.onResume();
            bar.showBusiness(); // switched on another tab, it shows here too
            show(tab);
        }

        /** One of the four switches: smaller words and padding, so four share a phone's width on one line each. */
        private TextView pill(TextView b) {
            Ui.buttonLook(b, false);
            b.setTextSize(13);
            b.setPadding(Ui.dp(this, 2), b.getPaddingTop(), Ui.dp(this, 2), b.getPaddingBottom());
            b.setMaxLines(1);
            return b;
        }

        private void show(String which) {
            tab = which;
            overviewTab.setAlpha(OVERVIEW.equals(tab) ? 1f : 0.55f);
            campaignsTab.setAlpha(CAMPAIGNS.equals(tab) ? 1f : 0.55f);
            mediaTab.setAlpha(MEDIA.equals(tab) ? 1f : 0.55f);
            resultsTab.setAlpha(RESULTS.equals(tab) ? 1f : 0.55f);
            body.removeAllViews();
            List<Campaign> all = CampaignRunner.store(this).all();
            if (OVERVIEW.equals(tab)) {
                overview(all);
            } else if (CAMPAIGNS.equals(tab)) {
                campaigns(all);
            } else if (MEDIA.equals(tab)) {
                media(all);
            } else {
                results(all);
            }
        }

        // ------------------------------------------------------------ overview

        /** A followers reading is under way (it reads each account's profile page). */
        private volatile boolean readingFollowers;

        /**
         * The overview: two columns of tiles, each a thing to keep an eye on with its number (a red "+n" for what is new),
         * opening where it is shown in full; under them, the followers of each connected account.
         */
        private void overview(List<Campaign> all) {
            long now = System.currentTimeMillis();
            ai.ibiko.social.campaign.Results results = CampaignRunner.results(this);
            ai.ibiko.social.campaign.ActivitySummary s = ai.ibiko.social.campaign.ActivitySummary.of(all, results::of,
                    CampaignRunner.sales(this).all(), ai.ibiko.social.campaign.ActivitySummary.monthStart(now, java.util.TimeZone.getDefault()));
            java.util.Set<String> planning = new java.util.HashSet<String>();
            for (Campaign c : all) {
                if (ai.ibiko.social.campaign.CampaignDraft.planning(c.id) != null) {
                    planning.add(c.id);
                }
            }
            int running = CampaignBoard.of(all, CampaignBoard.Bucket.RUNNING, planning, now).size();
            int customers = ai.ibiko.marketing.CustomerStore.of(this).all().size();
            final android.content.SharedPreferences seen = getSharedPreferences("ibiko_activity", MODE_PRIVATE);
            final int talk = s.talk;
            int newTalk = ai.ibiko.social.campaign.ActivitySummary.unseen(talk, seen.getInt("talk_seen", 0));
            int unread = ai.ibiko.main.Notices.unread(this);
            List<ai.ibiko.social.intel.Followers.Reading> followers = ai.ibiko.social.intel.Followers.all(this);
            long[] totals = ai.ibiko.social.intel.Followers.totals(followers);
            long followed = totals[0], gained = totals[1];
            int connected = 0;
            for (ai.ibiko.social.SocialAccounts.Account a : ai.ibiko.social.SocialWeb.accounts(this).all()) {
                if (a.signedIn) {
                    connected++;
                }
            }
            int files = mediaFiles(all).size();

            LinearLayout left = column(), right = column();
            left.addView(group(
                    tile("overview_posts", ai.ibiko.R.drawable.ic_file, "Posts", String.valueOf(s.posts), 0, v -> show(RESULTS)),
                    tile("overview_customers", ai.ibiko.R.drawable.ic_people, "Customers", String.valueOf(customers), 0,
                            v -> startActivity(new Intent(this, InboxActivity.class))),
                    tile("overview_feedback", ai.ibiko.R.drawable.ic_tab_inbox, "Feedback", null, newTalk, v -> {
                        seen.edit().putInt("talk_seen", talk).apply();
                        show(RESULTS);
                    }),
                    tile("overview_performance", ai.ibiko.R.drawable.ic_usage, "Performance",
                            s.views > 0 ? ai.ibiko.social.intel.Followers.shown(s.views) + " views" : null, 0, v -> show(RESULTS))));
            left.addView(group(
                    tile("overview_notifications", ai.ibiko.R.drawable.ic_notifications, "Notifications", null, unread,
                            v -> startActivity(new Intent(this, NotificationsActivity.class))),
                    tile("overview_followers", ai.ibiko.R.drawable.ic_follow_up, "Followers",
                            followers.isEmpty() ? null : ai.ibiko.social.intel.Followers.shown(followed), (int) Math.max(0, Math.min(gained, 9_999)),
                            v -> readFollowers())), gap());
            right.addView(group(
                    tile("overview_campaigns", ai.ibiko.R.drawable.ic_calendar, "Campaigns", running + " running", 0, v -> show(CAMPAIGNS)),
                    tile("overview_sales", ai.ibiko.R.drawable.ic_payments, "Sales",
                            s.sales == 0 ? "none this month" : ai.ibiko.social.campaign.Sales.naira(s.salesTotal), 0,
                            v -> startActivity(TabBar.intent(this, TabBar.HOME))),
                    tile("overview_media", ai.ibiko.R.drawable.ic_image, "Media", String.valueOf(files), 0, v -> show(MEDIA))));
            right.addView(group(
                    tile("overview_accounts", ai.ibiko.R.drawable.ic_set_social, "Accounts", String.valueOf(connected), 0,
                            v -> startActivity(new Intent(this, SocialActivity.class))),
                    tile("overview_experiments", ai.ibiko.R.drawable.ic_branch, "Experiments", null, 0,
                            v -> startActivity(new Intent(this, ExperimentsActivity.class))),
                    tile("overview_advertise", ai.ibiko.R.drawable.ic_speed, "Advertise", null, 0,
                            v -> startActivity(new Intent(this, AdvertiseActivity.class)))), gap());
            LinearLayout grid = new LinearLayout(this);
            grid.setTag("activity_overview");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            grid.addView(left, lp);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -2, 1f);
            rp.leftMargin = Ui.dp(this, 8);
            grid.addView(right, rp);
            body.addView(grid, Ui.wide(this, 4));
            if (connected > 0 && !readingFollowers && ai.ibiko.social.intel.Followers.due(this, now)) {
                startReading(); // once a day, when the overview is opened
            }
            followersCard(followers, connected);
        }

        private LinearLayout column() {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            return c;
        }

        private LinearLayout.LayoutParams gap() {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = Ui.dp(this, 8);
            return p;
        }

        /** Tiles in one rounded card, a thin line between them. */
        private LinearLayout group(android.view.View... tiles) {
            LinearLayout g = column();
            g.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 16));
            for (int i = 0; i < tiles.length; i++) {
                if (i > 0) {
                    android.view.View line = new android.view.View(this);
                    line.setBackgroundColor(Ui.LINE);
                    g.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(this, 1))));
                }
                g.addView(tiles[i], new LinearLayout.LayoutParams(-1, -2));
            }
            return g;
        }

        /** One tile: its icon (with a red "+n" when something is new), its name and, after a dot, its number. */
        private LinearLayout tile(String tag, int icon, String name, String count, int fresh, android.view.View.OnClickListener tap) {
            LinearLayout row = new LinearLayout(this);
            row.setTag(tag);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(this, 56));
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
            int box = Ui.dp(this, 34);
            android.widget.FrameLayout.LayoutParams ip = new android.widget.FrameLayout.LayoutParams(Ui.dp(this, ai.ibiko.IconSize.STANDARD), Ui.dp(this, ai.ibiko.IconSize.STANDARD));
            ip.gravity = Gravity.CENTER;
            holder.addView(Ui.icon(this, icon, Ui.TEXT, ai.ibiko.IconSize.STANDARD), ip);
            if (fresh > 0) {
                TextView badge = Ui.text(this, "+" + fresh, 10, 0xFFFFFFFF, true);
                badge.setTag(tag + "_new");
                badge.setGravity(Gravity.CENTER);
                badge.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
                badge.setBackground(Ui.round(this, 0xFFE53935, 0, 8));
                android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(-2, Ui.dp(this, 16));
                bp.gravity = Gravity.TOP | Gravity.END;
                holder.addView(badge, bp);
            }
            row.addView(holder, new LinearLayout.LayoutParams(box, box));
            android.text.SpannableStringBuilder words = new android.text.SpannableStringBuilder(name);
            if (count != null) {
                int at = words.length();
                words.append(" \u2022 ").append(count);
                words.setSpan(new android.text.style.ForegroundColorSpan(Ui.SUB), at, words.length(), 0);
            }
            TextView t = Ui.text(this, "", 15, Ui.TEXT, false);
            t.setText(words);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
            tl.leftMargin = Ui.dp(this, 10);
            row.addView(t, tl);
            row.setContentDescription(name + (count == null ? "" : ", " + count) + (fresh > 0 ? ", " + fresh + " new" : ""));
            row.setOnClickListener(tap);
            Ui.press(row);
            return row;
        }

        /** Each connected account's followers: the number its profile page showed, and the change since the reading before. */
        private void followersCard(List<ai.ibiko.social.intel.Followers.Reading> followers, int connected) {
            body.addView(Cards.label(this, "Followers"), Ui.wide(this, 16));
            LinearLayout card = Cards.box(this);
            card.setTag("overview_followers_card");
            if (connected == 0) {
                card.addView(Ui.text(this, "Connect an account to see its followers here.", 14, Ui.SUB, false));
                card.setOnClickListener(v -> startActivity(new Intent(this, SocialActivity.class)));
            } else {
                if (followers.isEmpty()) {
                    card.addView(Ui.text(this, readingFollowers ? "Reading your profile pages\u2026"
                            : "No follower number found on your profile pages yet. Tap Followers to read them again.", 14, Ui.SUB, false));
                } else {
                    long now = System.currentTimeMillis();
                    for (ai.ibiko.social.intel.Followers.Reading r : followers) {
                        long ch = r.change();
                        String change = r.before < 0 ? "first reading" : ch == 0 ? "no change" : (ch > 0 ? "+" : "\u2212")
                                + ai.ibiko.social.intel.Followers.shown(Math.abs(ch)) + " since the last reading";
                        String name = CampaignRunner.shown(r.network.name().toLowerCase(java.util.Locale.ROOT));
                        if (!r.label.isEmpty()) {
                            name = name + " \u00B7 " + r.label;
                        }
                        TextView line = Ui.text(this, name + ": " + ai.ibiko.social.intel.Followers.shown(r.now) + " (" + change
                                + ", read " + ai.ibiko.social.campaign.Library.dayLabel(r.at, now).toLowerCase(java.util.Locale.ROOT) + ")",
                                14, Ui.TEXT, false);
                        line.setTag("followers_" + (r.account.isEmpty() ? r.network.name().toLowerCase(java.util.Locale.ROOT) : r.account));
                        card.addView(line);
                    }
                    if (readingFollowers) {
                        card.addView(Ui.text(this, "Reading again\u2026", 12, Ui.SUB, false));
                    }
                }
                java.util.HashSet<String> have = new java.util.HashSet<String>();
                for (ai.ibiko.social.intel.Followers.Reading r : followers) {
                    have.add(r.account);
                }
                for (ai.ibiko.social.SocialAccounts.Account a : ai.ibiko.social.SocialWeb.accounts(this).all()) {
                    if (!a.signedIn || a.platform == ai.ibiko.social.Platform.TELEGRAM || have.contains(a.id)) {
                        continue;
                    }
                    boolean named = ai.ibiko.social.intel.Followers.page(a.platform, a.label) != null;
                    if (named && readingFollowers) {
                        continue; // its page is being read now
                    }
                    String why = named ? "no follower number on its profile yet"
                            : "name it by its @username to count its followers";
                    TextView line = Ui.text(this, a.platform.shown + " \u00B7 " + a.label + ": " + why, 14, Ui.SUB, false);
                    line.setTag("followers_need_" + a.id);
                    card.addView(line);
                }
            }
            body.addView(card, Ui.wide(this, 4));
        }

        /** Reads the followers again in the background, then redraws the overview if it is still showing. */
        private void readFollowers() {
            if (!readingFollowers) {
                startReading();
                show(OVERVIEW);
            }
        }

        private void startReading() {
            readingFollowers = true;
            final android.content.Context app = getApplicationContext();
            new Thread(() -> {
                try {
                    ai.ibiko.social.intel.Followers.read(app);
                } catch (RuntimeException e) {
                    // a page that couldn't be read leaves the last reading as it was
                } finally {
                    readingFollowers = false;
                    runOnUiThread(() -> {
                        if (!isFinishing() && OVERVIEW.equals(tab)) {
                            show(OVERVIEW);
                        }
                    });
                }
            }, "followers").start();
        }

        // ------------------------------------------------------------ campaigns

        /** Two columns of the business, the same shape as a profile: a card of rows, an icon and a label, a line between. */
        private void hub(List<Campaign> all) {
            int failed = 0;
            for (Campaign c : all) {
                failed += CampaignBoard.failed(c);
            }
            int clients = 0;
            try {
                clients = ai.ibiko.marketing.CustomerStore.of(this).all().size();
            } catch (RuntimeException ignored) {
                // the hub still opens
            }
            int notices = 0;
            try {
                notices = ai.ibiko.main.Notices.unread(this);
            } catch (RuntimeException ignored) {
                // the same
            }
            LinearLayout columns = new LinearLayout(this);
            columns.setOrientation(LinearLayout.HORIZONTAL);
            columns.setTag("activity_hub");
            LinearLayout left = stack();
            LinearLayout right = stack();
            hubRow(left, ai.ibiko.R.drawable.ic_tab_results, "Campaigns · " + all.size(), 0, "activity_hub_campaigns",
                    () -> startActivity(new Intent(this, CampaignsActivity.class)));
            hubRow(left, ai.ibiko.R.drawable.ic_people, "Clients · " + clients, 0, "activity_hub_clients",
                    () -> startActivity(new Intent(this, ClientsActivity.class)));
            hubRow(left, ai.ibiko.R.drawable.ic_tab_inbox, "Inbox", 0, "activity_hub_inbox",
                    () -> startActivity(TabBar.intent(this, TabBar.INBOX)));
            hubRow(left, ai.ibiko.R.drawable.ic_speed, "Results", failed, "activity_hub_results", () -> show(RESULTS));
            hubRow(left, ai.ibiko.R.drawable.ic_notifications, "Notifications", notices, "activity_hub_notices",
                    () -> startActivity(new Intent(this, NotificationsActivity.class)));
            hubRow(right, ai.ibiko.R.drawable.ic_plus, "Create", 0, "activity_hub_create",
                    () -> startActivity(new Intent(this, CampaignWizardActivity.class)));
            hubRow(right, ai.ibiko.R.drawable.ic_cube, "Products", 0, "activity_hub_products",
                    () -> startActivity(new Intent(this, CatalogActivity.class)));
            hubRow(right, ai.ibiko.R.drawable.ic_media, "Media", 0, "activity_hub_media", () -> show(MEDIA));
            hubRow(right, ai.ibiko.R.drawable.ic_set_social, "Accounts", 0, "activity_hub_accounts",
                    () -> startActivity(new Intent(this, SocialActivity.class)));
            hubRow(right, ai.ibiko.R.drawable.ic_payments, "Deals", 0, "activity_hub_deals",
                    () -> startActivity(DealsActivity.intent(this)));
            hubRow(right, ai.ibiko.R.drawable.ic_settings, "Settings", 0, "activity_hub_settings",
                    () -> startActivity(new Intent(this, SettingsActivity.class)));
            columns.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            gap.leftMargin = Ui.dp(this, 10);
            columns.addView(right, gap);
            body.addView(columns, Ui.wide(this, 8));
        }

        private LinearLayout stack() {
            LinearLayout g = new LinearLayout(this);
            g.setOrientation(LinearLayout.VERTICAL);
            g.setBackground(Ui.round(this, Ui.CARD, 0, 18));
            g.setClipToOutline(true);
            return g;
        }

        private void hubRow(LinearLayout group, int icon, String label, int badge, String tag, Runnable tap) {
            if (group.getChildCount() > 0) {
                android.view.View line = new android.view.View(this);
                line.setBackgroundColor(Ui.LINE);
                group.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1))));
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(this, 52));
            row.setTag(tag);
            android.widget.FrameLayout mark = new android.widget.FrameLayout(this);
            ImageView i = new ImageView(this);
            i.setImageResource(icon);
            i.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT));
            int s = Ui.dp(this, 22);
            mark.addView(i, new android.widget.FrameLayout.LayoutParams(s, s, Gravity.CENTER));
            if (badge > 0) {
                TextView b = new TextView(this);
                b.setText(badge > 99 ? "99+" : "+" + badge);
                b.setTextColor(0xFFFFFFFF);
                b.setTextSize(9);
                b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                b.setGravity(Gravity.CENTER);
                int h = Ui.dp(this, 16);
                b.setMinWidth(h);
                b.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
                b.setBackground(Ui.round(this, 0xFFE5484D, 0, 8));
                mark.addView(b, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, h,
                        Gravity.TOP | Gravity.END));
            }
            row.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));
            TextView t = Ui.text(this, label, 15, Ui.TEXT, false);
            t.setMaxLines(1);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tl.leftMargin = Ui.dp(this, 12);
            row.addView(t, tl);
            row.setOnClickListener(v -> tap.run());
            Ui.press(row);
            int pad = Ui.dp(this, 14);
            row.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 12));
            group.addView(row);
        }

        /** The campaigns: running first, then coming up, then the latest finished; each opens its own page. */
        private void campaigns(List<Campaign> all) {
            long now = System.currentTimeMillis();
            java.util.Set<String> planning = new java.util.HashSet<String>();
            for (Campaign c : all) {
                if (ai.ibiko.social.campaign.CampaignDraft.planning(c.id) != null) {
                    planning.add(c.id);
                }
            }
            List<Campaign> running = CampaignBoard.of(all, CampaignBoard.Bucket.RUNNING, planning, now);
            List<Campaign> upcoming = CampaignBoard.of(all, CampaignBoard.Bucket.UPCOMING, planning, now);
            List<Campaign> past = CampaignBoard.of(all, CampaignBoard.Bucket.PAST, planning, now);
            if (all.isEmpty()) {
                hub(all);
                body.addView(Ui.text(this, "No campaigns yet. Tap + below to plan your first one; it shows here while it runs.",
                        13, Ui.SUB, false), Ui.wide(this, 12));
                return;
            }
            hub(all);
            accounts();
            section("Running now", running, planning, now, "Nothing is running right now.");
            section("Coming up", upcoming, planning, now, null);
            section("Finished", past.subList(0, Math.min(3, past.size())), planning, now, null);
            TextView every = Ui.button(this, "All campaigns", false);
            every.setTag("activity_all_campaigns");
            every.setOnClickListener(v -> startActivity(new Intent(this, CampaignsActivity.class)));
            body.addView(every, Ui.wide(this, 16));
        }

        /** The accounts Ibiko posts with: a badge for each signed-in network, tapping opens the accounts. */
        private void accounts() {
            java.util.List<String> on = new java.util.ArrayList<String>();
            for (ai.ibiko.social.SocialAccounts.Account a : ai.ibiko.social.SocialWeb.accounts(this).all()) {
                String n = a.platform.name().toLowerCase(java.util.Locale.ROOT);
                if (a.signedIn && !on.contains(n)) {
                    on.add(n);
                }
            }
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            row.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 16));
            row.setTag("activity_accounts");
            StringBuilder names = new StringBuilder();
            for (String n : on) {
                names.append(names.length() == 0 ? "" : " \u00B7 ").append(CampaignRunner.shown(n));
            }
            if (on.isEmpty()) {
                row.addView(Ui.text(this, "No accounts connected. Tap to connect Facebook or X.", 13, Ui.SUB, false),
                        new LinearLayout.LayoutParams(0, -2, 1f));
            } else {
                row.addView(NetBadges.stack(this, on, 28, Ui.CARD));
                TextView t = Ui.text(this, "Posting to " + names, 13, Ui.TEXT, false);
                t.setMaxLines(2);
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
                tl.leftMargin = Ui.dp(this, 10);
                row.addView(t, tl);
            }
            row.setMinimumHeight(Ui.dp(this, 48));
            row.setOnClickListener(v -> startActivity(new Intent(this, SocialActivity.class)));
            Ui.press(row);
            body.addView(row, Ui.wide(this, 4));
        }

        private void section(String title, List<Campaign> list, java.util.Set<String> planning, long now, String none) {
            if (list.isEmpty() && none == null) {
                return;
            }
            body.addView(Ui.text(this, title, 15, Ui.TEXT, true), Ui.wide(this, body.getChildCount() == 0 ? 4 : 18));
            if (list.isEmpty()) {
                body.addView(Ui.text(this, none, 13, Ui.SUB, false), Ui.wide(this, 4));
                return;
            }
            for (Campaign c : list) {
                body.addView(campaignCard(c, planning.contains(c.id), now), Ui.wide(this, 8));
            }
        }

        /** One campaign: its name and state, how many posts went out, and when the next one goes. */
        private android.view.View campaignCard(final Campaign c, boolean planning, long now) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            card.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 16));
            Ui.press(card);
            card.setTag("activity_campaign_" + c.id);
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            String name = c.name == null || c.name.trim().isEmpty() ? "Campaign" : c.name.trim();
            TextView n = Ui.text(this, name, 15, Ui.TEXT, true);
            n.setMaxLines(1);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            top.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            java.util.List<String> nets = NetBadges.networks(c);
            if (!nets.isEmpty()) {
                LinearLayout stack = NetBadges.stack(this, nets, 22, Ui.CARD);
                stack.setTag("campaign_networks_" + c.id);
                LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
                sl.leftMargin = Ui.dp(this, 8);
                sl.rightMargin = Ui.dp(this, 8);
                top.addView(stack, sl);
            }
            String state = CampaignBoard.state(c, planning, now);
            top.addView(Ui.text(this, state, 12, "Running".equals(state) ? Ui.GREEN : Ui.SUB, true));
            card.addView(top);
            int posted = CampaignBoard.posted(c);
            StringBuilder line = new StringBuilder(posted + " of " + c.items.size() + (c.items.size() == 1 ? " post" : " posts")
                    + " out");
            Campaign.Item next = CampaignBoard.next(c);
            if (next != null) {
                line.append(" \u00B7 next ").append(android.text.format.DateUtils.getRelativeTimeSpanString(next.at, now,
                        android.text.format.DateUtils.MINUTE_IN_MILLIS)).append(" on ").append(CampaignRunner.shown(next.network));
            }
            card.addView(Ui.text(this, line.toString(), 13, Ui.SUB, false), Ui.wide(this, 4));
            card.setContentDescription(name + ", " + state + ". " + line + ". Open the campaign");
            card.setOnClickListener(v -> startActivity(new Intent(this, CampaignActivity.class)
                    .putExtra(CampaignActivity.EXTRA_ID, c.id)));
            return card;
        }

        // ------------------------------------------------------------ media

        /** Marking several files to delete them together. */
        private final Select select = new Select();

        /**
         * Every picture and video, grouped by the day it was made (Today, Yesterday, then by date), newest first, as
         * a phone's gallery shows them. Videos show their first frame, a play button and their length; every tile its
         * size. A tap opens it with its details and Share, Use again, Edit and Delete; Select marks several to delete.
         */
        /** Every picture and video of the campaigns still on the phone, the made videos included (as the Media list shows). */
        private List<Library.Media> mediaFiles(List<Campaign> all) {
            return Library.media(all, p -> new File(p).isFile(), (c, it) -> {
                if (!CampaignRunner.isVideo(c, it)) {
                    return null;
                }
                File v = CampaignRunner.madeVideo(host, c, it);
                return v == null ? null : v.getPath();
            });
        }

        private void media(List<Campaign> all) {
            final List<Library.Media> files = mediaFiles(all);
            long bytes = 0;
            int videos = 0;
            for (Library.Media m : files) {
                bytes += new File(m.path).length();
                videos += CampaignMedia.moving(m.path) ? 1 : 0;
            }
            int pictures = files.size() - videos;
            body.addView(Ui.text(this, files.isEmpty() ? "No pictures or videos yet. Add photos to a campaign, or let"
                    + " Ibiko draw its posts; they all gather here."
                    : pictures + (pictures == 1 ? " picture" : " pictures") + " and " + videos + (videos == 1 ? " video" : " videos")
                    + " \u00B7 " + Library.size(bytes) + " on this phone. Tap one to open it.", 13, Ui.SUB, false), Ui.wide(this, 4));
            body.addView(select.bar(host, Select.ids(files, x -> x.path), "file", "files",
                    "They are removed from this phone. Posts still to go out that use them get a new picture from Ibiko;"
                            + " posts already out stay on the networks. This can't be undone.",
                    () -> show(tab), paths -> MediaViewActivity.gone(host, new java.util.ArrayList<String>(paths))),
                    Ui.wide(this, 4));
            int side = Ui.dp(this, 104);
            java.util.Map<String, List<Library.Media>> days = Library.byDay(files, p -> new File(p).lastModified(),
                    System.currentTimeMillis());
            for (java.util.Map.Entry<String, List<Library.Media>> day : days.entrySet()) {
                List<Library.Media> those = day.getValue();
                TextView head = Ui.text(this, day.getKey(), 16, Ui.TEXT, true);
                head.setTag("media_day");
                LinearLayout headRow = new LinearLayout(this);
                headRow.setGravity(Gravity.CENTER_VERTICAL);
                headRow.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
                headRow.addView(Ui.text(this, those.size() + (those.size() == 1 ? " item" : " items"), 12, Ui.SUB, false));
                body.addView(headRow, Ui.wide(this, 18));
                LinearLayout row = null;
                for (int i = 0; i < those.size(); i++) {
                    if (i % 3 == 0) {
                        row = new LinearLayout(this);
                        body.addView(row, Ui.wide(this, 8));
                    }
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                    lp.setMarginStart(i % 3 == 0 ? 0 : Ui.dp(this, 6));
                    row.addView(select.item(host, those.get(i).path, cell(those.get(i), side), () -> show(tab)), lp);
                }
                for (int k = those.size() % 3; k != 0 && k < 3; k++) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                    lp.setMarginStart(Ui.dp(this, 6));
                    row.addView(new android.view.View(this), lp); // empty cells keep the last row's sizes
                }
            }
        }

        /** One tile: the picture (or the video's first frame, play button and length) and its size under it. */
        private LinearLayout cell(final Library.Media m, int side) {
            boolean moving = CampaignMedia.moving(m.path);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setTag("media_cell");
            ImageView pic = new ImageView(this);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setBackground(Ui.round(this, Ui.CARD, 0, 12));
            pic.setClipToOutline(true);
            TextView instead = Ui.text(this, moving ? "Video" : "Picture", 12, Ui.SUB, false);
            instead.setGravity(Gravity.CENTER);
            android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
            frame.addView(instead, new android.widget.FrameLayout.LayoutParams(-1, -1));
            frame.addView(pic, new android.widget.FrameLayout.LayoutParams(-1, -1));
            if (moving) {
                VideoTile.dress(host, frame, pic, instead, new File(m.path), false, 0); // first frame, play button, length
            } else {
                PostGrid.thumb(host, pic, instead, m.path, side);
            }
            cell.addView(frame, new LinearLayout.LayoutParams(-1, side));
            TextView size = Ui.text(this, Library.size(new File(m.path).length()), 11, Ui.SUB, false);
            size.setTag("media_size");
            cell.addView(size, Ui.wide(this, 2));
            cell.setOnClickListener(v -> startActivity(MediaViewActivity.intent(this, m)));
            cell.setOnLongClickListener(v -> {
                select.on = true; // press and hold starts marking, as in a phone's gallery
                select.chosen.add(m.path);
                show(tab);
                return true;
            });
            cell.setContentDescription((moving ? "Video" : "Picture") + " from "
                    + (m.usedBy.isEmpty() ? "a campaign" : m.usedBy.get(0)) + ", " + Library.size(new File(m.path).length())
                    + ". Tap to open, press and hold to select");
            return cell;
        }

        // ------------------------------------------------------------ results

        /** The Results period in days: 7, 30 or 90. */
        private int days = 30;

        /** 7, 30 or 90 days: the posting numbers, the posts and the best times all follow it. */
        private LinearLayout periods() {
            LinearLayout row = new LinearLayout(this);
            row.setTag("results_periods");
            for (final int d : new int[]{7, 30, 90}) {
                boolean on = d == days;
                TextView chip = Ui.text(this, d + " days", 14, on ? Ui.TEXT : Ui.SUB, on);
                chip.setTag("period_" + d);
                chip.setGravity(android.view.Gravity.CENTER);
                chip.setMinHeight(Ui.dp(this, 48));
                chip.setBackground(Ui.round(this, on ? Ui.CARD_ON : Ui.CARD, Ui.BORDER, 22));
                chip.setContentDescription("Last " + d + " days" + (on ? ", selected" : ""));
                chip.setOnClickListener(v -> {
                    days = d;
                    show(tab);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.leftMargin = d == 7 ? 0 : Ui.dp(this, 8);
                row.addView(chip, lp);
            }
            return row;
        }

        private void results(List<Campaign> all) {
            body.addView(periods(), Ui.wide(this, 8));
            List<ai.ibiko.marketing.Customer> customers = ai.ibiko.marketing.CustomerStore.of(this).all();
            if (!customers.isEmpty()) {
                LinearLayout funnel = Cards.actionCard(this, "Customer funnel", ai.ibiko.marketing.Prospector.funnel(customers),
                        "Open the Inbox", v -> startActivity(new Intent(this, InboxActivity.class)));
                funnel.setTag("results_funnel");
                body.addView(funnel, Ui.wide(this, 8));
            }
            // how dependably posts go out, counted on the phone (never uploaded): the last 30 days
            long now = System.currentTimeMillis();
            // deals brokered: delivered and their profit in the period, what's open, customers' money held
            List<ai.ibiko.marketing.Deal> deals = ai.ibiko.marketing.DealStore.of(this).all();
            if (!deals.isEmpty()) {
                ai.ibiko.marketing.Deal.Summary ds = ai.ibiko.marketing.Deal.summary(deals, now - days * 86_400_000L);
                body.addView(Cards.label(this, "Deals, last " + days + " days"), Ui.wide(this, 4));
                LinearLayout tiles = Cards.row(this,
                        Cards.statTile(this, "Delivered", String.valueOf(ds.delivered), ds.delivered == 1 ? "deal" : "deals"),
                        Cards.statTile(this, "Profit", ai.ibiko.marketing.Deal.naira(ds.profit), "made"),
                        Cards.statTile(this, "Open", String.valueOf(ds.open),
                                ds.held > 0 ? ai.ibiko.marketing.Deal.naira(ds.held) + " held" : "in progress"));
                tiles.setTag("results_deals");
                tiles.setOnClickListener(v -> startActivity(DealsActivity.intent(this)));
                body.addView(tiles, Ui.wide(this, 8));
            }
            ai.ibiko.social.campaign.OnTime ot = ai.ibiko.social.campaign.OnTime.of(all, now - days * 86_400_000L, now);
            if (ot.due > 0) {
                body.addView(Cards.label(this, "Posting, last " + days + " days"), Ui.wide(this, 4));
                LinearLayout tiles = Cards.row(this,
                        Cards.statTile(this, "Planned", String.valueOf(ot.due), "came due"),
                        Cards.statTile(this, "Published", String.valueOf(ot.posted), ot.percent() + "%"),
                        Cards.statTile(this, "Typical delay", ot.medianLate < 0 ? "–" : ot.medianLate + " min",
                                ot.worstLate < 0 ? "" : "worst " + ot.worstLate + " min"));
                tiles.setTag("results_ontime");
                body.addView(tiles, Ui.wide(this, 8));
                if (!ot.reasons.isEmpty()) {
                    TextView why = Ui.text(this, "Why posts failed: " + ot.failures(), 14, Ui.SUB, false);
                    why.setTag("results_failures");
                    body.addView(why, Ui.wide(this, 8));
                }
            }
            TextView tests = Ui.button(this, "Experiments: which version sells", false);
            tests.setTag("results_experiments");
            tests.setOnClickListener(v -> startActivity(new Intent(this, ExperimentsActivity.class)));
            body.addView(tests, Ui.wide(this, 8));
            TextView ads = Ui.button(this, "Advertise with a budget", false);
            ads.setTag("results_ads");
            ads.setOnClickListener(v -> startActivity(new Intent(this, AdvertiseActivity.class)));
            body.addView(ads, Ui.wide(this, 8));
            TextView local = Ui.button(this, "Google: listing, posts and reviews", false);
            local.setTag("results_local");
            local.setOnClickListener(v -> startActivity(new Intent(this, LocalSearchActivity.class)));
            body.addView(local, Ui.wide(this, 8));
            Results res = CampaignRunner.results(this);
            List<Library.Row> rows = new java.util.ArrayList<Library.Row>();
            for (Library.Row r : Library.results(all, res)) {
                long at = r.item.postedAt > 0 ? r.item.postedAt : r.item.at;
                if (at >= now - days * 86_400_000L) {
                    rows.add(r); // only the period's posts, best first as before
                }
            }
            int reactions = 0, talk = 0, views = 0;
            for (Library.Row r : rows) {
                reactions += r.count.reactions;
                talk += r.count.talk;
                views += r.count.views;
            }
            body.addView(Ui.text(this, rows.isEmpty() ? "No post went out in the last " + days + " days. Results gather here as posts go out."
                    : rows.size() + (rows.size() == 1 ? " post" : " posts") + " out · " + reactions + " reactions · "
                    + talk + " comments or shares" + (views > 0 ? " · " + String.format(java.util.Locale.US, "%,d", views) + " views" : "")
                    + ". Best first.", 13, Ui.SUB, false), Ui.wide(this, 4));
            if (!rows.isEmpty()) {
                bestTimes(rows);
            }
            java.text.DateFormat when = new java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.getDefault());
            for (int i = 0; i < rows.size() && i < 200; i++) {
                final Library.Row r = rows.get(i);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                int p = Ui.dp(this, 14);
                card.setPadding(p, p, p, p);
                card.setBackground(Ui.round(this, Ui.CARD, 0, 16));
                card.addView(Ui.text(this, (i + 1) + ". " + r.item.code() + " · " + CampaignRunner.shown(r.item.network) + " · "
                        + when.format(new java.util.Date(r.item.at)) + " · " + r.campaign.name, 12, Ui.SUB, false));
                String words = r.item.text.replaceAll("\\s+", " ").trim();
                card.addView(Ui.text(this, words.length() > 160 ? words.substring(0, 160) + "…" : words, 14, Ui.TEXT, false),
                        Ui.wide(this, 4));
                card.addView(Ui.text(this, r.count.reactions + " reactions · " + r.count.talk + " comments or shares"
                        + (r.count.views > 0 ? " · " + String.format(java.util.Locale.US, "%,d", r.count.views) + " views" : ""),
                        13, Ui.ACCENT, true), Ui.wide(this, 6));
                LinearLayout acts = new LinearLayout(this);
                if (!r.item.url.isEmpty()) {
                    TextView go = Ui.button(this, "View the post", false);
                    go.setOnClickListener(v -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.item.url)));
                        } catch (RuntimeException ignored) {
                            // no browser
                        }
                    });
                    acts.addView(go, new LinearLayout.LayoutParams(0, -2, 1f));
                }
                TextView more = Ui.button(this, "Post it again…", false);
                more.setOnClickListener(v -> PostActions.menu(host, r.campaign, r.item, () -> show(tab)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMarginStart(acts.getChildCount() > 0 ? Ui.dp(this, 8) : 0);
                acts.addView(more, lp);
                card.addView(acts, Ui.wide(this, 10));
                body.addView(card, Ui.wide(this, 10));
            }
        }
    
        /** The best times heatmap: day of the week by part of the day, darker where posts did better. */
        private void bestTimes(List<Library.Row> rows) {
            ai.ibiko.social.campaign.BestTimes.Map m = ai.ibiko.social.campaign.BestTimes.of(rows,
                    CampaignRunner.sales(this).all(), java.util.TimeZone.getDefault());
            body.addView(Cards.label(this, "Best times"), Ui.wide(this, 8));
            LinearLayout map = new LinearLayout(this);
            map.setOrientation(LinearLayout.VERTICAL);
            map.setTag("results_best_times");
            LinearLayout head = new LinearLayout(this);
            head.addView(new android.view.View(this), new LinearLayout.LayoutParams(Ui.dp(this, 40), 1));
            for (String part : ai.ibiko.social.campaign.BestTimes.PARTS) {
                TextView t = Ui.text(this, part, 11, Ui.SUB, false);
                t.setGravity(android.view.Gravity.CENTER);
                head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            map.addView(head);
            int most = Math.max(1, m.most());
            for (int d = 0; d < 7; d++) {
                LinearLayout row = new LinearLayout(this);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.addView(Ui.text(this, ai.ibiko.social.campaign.BestTimes.DAYS[d], 12, Ui.SUB, false),
                        new LinearLayout.LayoutParams(Ui.dp(this, 40), -2));
                for (int p = 0; p < 4; p++) {
                    android.view.View cell = new android.view.View(this);
                    int alpha = m.posts[d][p] == 0 ? 0 : 40 + 215 * m.score[d][p] / most;
                    int fill = m.posts[d][p] == 0 ? Ui.CARD : (alpha << 24) | (Ui.ACCENT & 0x00FFFFFF);
                    boolean best = m.enough() && d == m.bestDay && p == m.bestPart;
                    cell.setBackground(Ui.round(this, fill, best ? Ui.TEXT : 0, 6));
                    cell.setContentDescription(ai.ibiko.social.campaign.BestTimes.DAY_NAMES[d] + " "
                            + ai.ibiko.social.campaign.BestTimes.PARTS[p].toLowerCase(java.util.Locale.ROOT) + ": "
                            + m.posts[d][p] + (m.posts[d][p] == 1 ? " post" : " posts") + (best ? ", the best so far" : ""));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 24), 1f);
                    lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
                    row.addView(cell, lp);
                }
                map.addView(row);
            }
            body.addView(map, Ui.wide(this, 4));
            TextView line = Ui.text(this, m.line(), 13, Ui.SUB, false);
            line.setTag("results_best_line");
            body.addView(line, Ui.wide(this, 4));
        }
    }
}
