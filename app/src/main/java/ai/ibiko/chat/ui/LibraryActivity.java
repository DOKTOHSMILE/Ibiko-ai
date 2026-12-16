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
 * The Activity tab, what the business has going on, in three lists from all campaigns: the campaigns (running first,
 * then coming up, each one tap from its page), the results (every post that went out, best first, with its numbers and
 * a link to it) and the media library (every picture and video, to view full size, reuse on another campaign or share).
 */
public class LibraryActivity extends TabsActivity {
    @Override
    protected String startTab() {
        return TabBar.RESULTS;
    }

    public static final String EXTRA_TAB = Page.EXTRA_TAB;
    public static final String MEDIA = Page.MEDIA, RESULTS = Page.RESULTS, CAMPAIGNS = Page.CAMPAIGNS;

    public static Intent intent(android.content.Context c, String tab) {
        return Page.intent(c, tab);
    }

    /** The page itself: the screen's own code, shown in the tab screen's pager. */
    static final class Page extends TabPage {
        Page(TabsActivity host) {
            super(host, TabBar.RESULTS);
        }

        public static final String EXTRA_TAB = "tab";
        public static final String MEDIA = "media", RESULTS = "results", CAMPAIGNS = "campaigns";

        private LinearLayout body;
        private String tab = MEDIA;
        private TextView campaignsTab, mediaTab, resultsTab;
        private TopBar bar;

        public static Intent intent(android.content.Context c, String tab) {
            return new Intent(c, LibraryActivity.class).putExtra(EXTRA_TAB, tab);
        }

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            Ui.init(this);
            String asked = getIntent().getStringExtra(EXTRA_TAB);
            tab = MEDIA.equals(asked) || RESULTS.equals(asked) ? asked : CAMPAIGNS; // a tab of the app opens on the campaigns
            // the frame (top bar, Campaigns / Results / Media, scroll, body) is res/layout/page_results.xml
            LinearLayout root = (LinearLayout) inflate(ai.ibiko.R.layout.page_results);
            root.setBackgroundColor(Ui.BG);
            // the top bar (business, model, chat, menu) is the same on every tab: res/layout/top_bar.xml
            bar = TopBar.bind(this, root, MEDIA.equals(asked) && host.closable(this) ? "Library" : "Activity", () -> show(tab));
            campaignsTab = Ui.buttonLook(root.findViewById(ai.ibiko.R.id.results_campaigns), false);
            campaignsTab.setOnClickListener(v -> show(CAMPAIGNS));
            mediaTab = Ui.buttonLook(root.findViewById(ai.ibiko.R.id.results_media), false);
            resultsTab = Ui.buttonLook(root.findViewById(ai.ibiko.R.id.results_posts), false);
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

        private void show(String which) {
            tab = which;
            campaignsTab.setAlpha(CAMPAIGNS.equals(tab) ? 1f : 0.55f);
            mediaTab.setAlpha(MEDIA.equals(tab) ? 1f : 0.55f);
            resultsTab.setAlpha(RESULTS.equals(tab) ? 1f : 0.55f);
            body.removeAllViews();
            List<Campaign> all = CampaignRunner.store(this).all();
            if (CAMPAIGNS.equals(tab)) {
                campaigns(all);
            } else if (MEDIA.equals(tab)) {
                media(all);
            } else {
                results(all);
            }
        }

        // ------------------------------------------------------------ campaigns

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
                body.addView(Ui.text(this, "No campaigns yet. Tap + below to plan your first one; it shows here while it runs.",
                        13, Ui.SUB, false), Ui.wide(this, 4));
                return;
            }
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

        private void media(List<Campaign> all) {
            List<Library.Media> files = Library.media(all, p -> new File(p).isFile(), (c, it) -> {
                if (!CampaignRunner.isVideo(c, it)) {
                    return null;
                }
                File v = CampaignRunner.madeVideo(host, c, it);
                return v == null ? null : v.getPath();
            });
            body.addView(Ui.text(this, files.isEmpty() ? "No pictures or videos yet. Add photos to a campaign, or let"
                    + " Ibiko draw its posts; they all gather here." : files.size() + (files.size() == 1 ? " file" : " files")
                    + " across your campaigns. Tap one to see it full size (pinch to zoom); press and hold it to use it"
                    + " again or share it.", 13, Ui.SUB, false), Ui.wide(this, 4));
            int side = Ui.dp(this, 104);
            LinearLayout row = null;
            for (int i = 0; i < files.size(); i++) {
                if (i % 3 == 0) {
                    row = new LinearLayout(this);
                    body.addView(row, Ui.wide(this, 8));
                }
                final Library.Media m = files.get(i);
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                ImageView pic = new ImageView(this);
                pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
                pic.setBackground(Ui.round(this, Ui.CARD, 0, 12));
                pic.setClipToOutline(true);
                TextView instead = Ui.text(this, CampaignMedia.moving(m.path) ? "Video" : "Picture", 12, Ui.SUB, false);
                instead.setGravity(Gravity.CENTER);
                android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
                frame.addView(instead, new android.widget.FrameLayout.LayoutParams(-1, -1));
                frame.addView(pic, new android.widget.FrameLayout.LayoutParams(-1, -1));
                if (CampaignMedia.moving(m.path)) {
                    VideoTile.dress(host, frame, pic, instead, new File(m.path), false, 0); // first frame, play button, length
                } else {
                    PostGrid.thumb(host, pic, instead, m.path, side);
                }
                cell.addView(frame, new LinearLayout.LayoutParams(-1, side));
                TextView used = Ui.text(this, m.usedBy.size() == 1 ? m.usedBy.get(0) : m.usedBy.size() + " uses", 11, Ui.SUB, false);
                used.setMaxLines(2);
                cell.addView(used, Ui.wide(this, 2));
                cell.setOnClickListener(v -> view(m)); // full size: pictures zoom, videos play
                cell.setOnLongClickListener(v -> {
                    mediaMenu(m);
                    return true;
                });
                cell.setContentDescription((CampaignMedia.moving(m.path) ? "Video" : "Picture") + " from "
                        + (m.usedBy.isEmpty() ? "a campaign" : m.usedBy.get(0)) + ". Tap to view, press and hold for more");
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMarginStart(i % 3 == 0 ? 0 : Ui.dp(this, 8));
                row.addView(cell, lp);
            }
            if (row != null) {
                for (int k = files.size() % 3; k != 0 && k < 3; k++) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                    lp.setMarginStart(Ui.dp(this, 8));
                    row.addView(new android.view.View(this), lp); // empty cells keep the last row's sizes
                }
            }
        }

        /** Shows a picture full screen to pinch and zoom, or plays a video. */
        private void view(Library.Media m) {
            if (CampaignMedia.moving(m.path)) {
                startActivity(new Intent(this, MediaPlayActivity.class).putExtra(MediaPlayActivity.EXTRA_PATH, m.path)
                        .putExtra(MediaPlayActivity.EXTRA_VIDEO, true));
            } else {
                startActivity(new Intent(this, ImageViewActivity.class).putExtra(ImageViewActivity.EXTRA_PATH, m.path));
            }
        }

        private void mediaMenu(final Library.Media m) {
            String[] labels = {"View full size", "Use on a campaign's next posts", "Share", "Where it's used"};
            new androidx.appcompat.app.AlertDialog.Builder(this).setItems(labels, (d, which) -> {
                if (which == 0) {
                    view(m);
                    return;
                }
                which--;
                if (which == 0) {
                    pickCampaign(m);
                } else if (which == 1) {
                    try {
                        Uri u = ai.ibiko.main.Shareable.uri(this, new File(m.path));
                        Intent send = new Intent(Intent.ACTION_SEND).setType(CampaignMedia.moving(m.path) ? "video/*" : "image/*")
                                .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(send, "Share"));
                    } catch (RuntimeException e) {
                        Toast.makeText(this, "It couldn't be shared.", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    new androidx.appcompat.app.AlertDialog.Builder(this).setMessage(String.join("\n", m.usedBy))
                            .setPositiveButton("OK", null).show();
                }
            }).show();
        }

        /** Puts the file on the next posts of a running or draft campaign (or its pool, for posts still to be written). */
        private void pickCampaign(final Library.Media m) {
            final List<Campaign> open = new java.util.ArrayList<Campaign>();
            for (Campaign c : CampaignRunner.store(this).all()) {
                if (c.status != Campaign.Status.DONE && c.deletedAt == 0) {
                    open.add(c);
                }
            }
            if (open.isEmpty()) {
                Toast.makeText(this, "No running or draft campaign to put it on.", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] names = new String[open.size()];
            for (int i = 0; i < names.length; i++) {
                names[i] = open.get(i).name;
            }
            new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Use it on").setItems(names, (d, which) -> {
                Campaign c = open.get(which);
                String said = CampaignMedia.place(c, java.util.Collections.singletonList(m.path));
                try {
                    CampaignRunner.store(this).put(c);
                    Toast.makeText(this, c.name + ": " + said, Toast.LENGTH_LONG).show();
                } catch (java.io.IOException e) {
                    Toast.makeText(this, "It couldn't be saved. Try again.", Toast.LENGTH_SHORT).show();
                }
                show(tab);
            }).show();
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
