package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignDraft;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * A campaign being planned, as a reply in the chat: what Ibiko is doing now, and the posts' pictures as tiles that
 * shimmer until each picture is made, then show it. The chat stays free to use meanwhile: the planning runs on its own
 * and this card follows it, then says the plan is ready. A tap opens the campaign.
 */
public final class PlanningCard {
    /** Pictures shown on the card; the rest are counted. */
    static final int TILES = 6;
    /** How often the card looks again while the plan is being made. */
    static final long TICK_MS = 1000; // the clock counts every second

    private PlanningCard() {
    }

    /** The card for campaign {@code id}. */
    public static View make(final Context c, final String id) {
        Ui.init(c);
        final LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(c, 14);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(Ui.round(c, Ui.SURFACE, Ui.BORDER, 16));
        card.setTag("planning_card");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(c, 6);
        card.setLayoutParams(lp);
        final TextView title = Ui.text(c, "", 15, Ui.TEXT, true);
        title.setTag("planning_title");
        card.addView(title);
        final TextView line = Ui.text(c, "", 13, Ui.SUB, false);
        line.setTag("planning_line");
        line.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(line, Ui.wide(c, 4));
        final LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        card.addView(grid, Ui.wide(c, 10));
        final TextView more = Ui.text(c, "", 13, Ui.ACCENT, true);
        card.addView(more, Ui.wide(c, 8));
        final List<String> shown = new ArrayList<String>(); // the pictures already on a tile, by path
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            boolean going = fill(c, id, title, line, grid, more, shown);
            if (going && card.isAttachedToWindow()) {
                card.postDelayed(tick[0], TICK_MS);
            }
        };
        card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                card.removeCallbacks(tick[0]);
                tick[0].run();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                card.removeCallbacks(tick[0]);
            }
        });
        fill(c, id, title, line, grid, more, shown);
        card.setOnClickListener(v -> c.startActivity(new Intent(c, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, id)));
        Ui.press(card);
        return card;
    }

    /** Brings the card up to date; true while there is more to come (planning, or pictures still being made). */
    static boolean fill(Context c, String id, TextView title, TextView line, LinearLayout grid, TextView more, List<String> shown) {
        Campaign camp = CampaignRunner.store(c).get(id);
        String now = CampaignDraft.planning(id);
        if (camp == null) {
            title.setText("Campaign");
            line.setText("This campaign was deleted.");
            grid.removeAllViews();
            more.setText("");
            return false;
        }
        String name = camp.name == null || camp.name.trim().isEmpty() ? "your campaign" : "“" + camp.name.trim() + "”";
        List<Campaign.Item> pictured = new ArrayList<Campaign.Item>();
        for (Campaign.Item it : camp.items) {
            if (CampaignRunner.showsPicture(camp, it)) {
                pictured.add(it);
            }
        }
        int made = 0;
        for (Campaign.Item it : pictured) {
            made += picture(c, camp, it) != null ? 1 : 0;
        }
        boolean planning = now != null;
        if (!planning && made == pictured.size() && !camp.aiVideo) {
            // the plan's pictures are drawn: its videos are made now too, ready to play when it is reviewed (paid AI
            // video clips wait for approval)
            CampaignRunner.videosAhead(c, camp);
        }
        long took = CampaignDraft.took(id, System.currentTimeMillis());
        String clock = took < 0 ? "" : ai.ibiko.social.campaign.LiveMaking.elapsed(took);
        if (!planning && camp.items.isEmpty()) {
            // no plan and none being made: it stopped (the app was closed mid-plan, or it failed); said, not left blank
            title.setText("Planning " + name + " didn't finish");
            line.setText("Nothing was posted. Say \u201cplan it\u201d here to start it again.");
            grid.removeAllViews();
            more.setVisibility(View.GONE);
            return false;
        }
        title.setText((planning ? "Planning " + name : "The plan for " + name + " is ready")
                + (clock.isEmpty() ? "" : planning ? " \u00B7 " + clock : " \u00B7 took " + clock));
        line.setText(planning ? now : camp.items.size() + (camp.items.size() == 1 ? " post" : " posts")
                + (pictured.isEmpty() ? "" : ", " + made + " of " + pictured.size() + " pictures made") + ". Tap to review.");
        tiles(c, camp, pictured, grid, shown, planning);
        int rest = pictured.size() - Math.min(TILES, pictured.size());
        more.setText(rest > 0 ? "+" + rest + " more posts" : "");
        more.setVisibility(rest > 0 ? View.VISIBLE : View.GONE);
        boolean pending = false;
        for (int i = 0; i < Math.min(TILES, pictured.size()); i++) {
            pending |= picture(c, camp, pictured.get(i)) == null;
        }
        return planning || pending;
    }

    /** The post's picture file once it's made, else null: its kept path, or where a drawn picture is saved. */
    static File picture(Context c, Campaign camp, Campaign.Item it) {
        if (it.imagePath != null && !it.imagePath.isEmpty() && new File(it.imagePath).isFile()) {
            return new File(it.imagePath);
        }
        File drawn = CampaignRunner.drawnFile(c, camp, it);
        return drawn.isFile() ? drawn : null;
    }

    /** Up to six tiles, three to a row: a picture once it's made, a shimmer until then. */
    private static void tiles(Context c, Campaign camp, List<Campaign.Item> pictured, LinearLayout grid, List<String> shown,
                              boolean planning) {
        int n = Math.min(TILES, pictured.size());
        if (n == 0 && planning) {
            n = 3; // nothing written yet: three shimmering tiles say pictures are on the way
        }
        // rebuild only when what a tile shows changed
        List<String> want = new ArrayList<String>();
        for (int i = 0; i < n; i++) {
            Campaign.Item it = i < pictured.size() ? pictured.get(i) : null;
            File f = it == null ? null : picture(c, camp, it);
            File v = it == null || !CampaignRunner.isVideo(camp, it) ? null : CampaignRunner.madeVideo(c, camp, it);
            want.add((f != null ? f.getPath() : "") + (v != null ? "|" + v.getPath() : "")); // a video made: the tile shows it
        }
        if (want.equals(shown) && grid.getChildCount() > 0) {
            return;
        }
        shown.clear();
        shown.addAll(want);
        grid.removeAllViews();
        int side = Ui.dp(c, 96);
        LinearLayout row = null;
        for (int i = 0; i < n; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(c);
                grid.addView(row, Ui.wide(c, i == 0 ? 0 : 6));
            }
            FrameLayout tile = new FrameLayout(c);
            tile.setBackground(Ui.round(c, Ui.CARD, 0, 12));
            tile.setClipToOutline(true);
            final Campaign.Item it = i < pictured.size() ? pictured.get(i) : null;
            final File f = it == null ? null : picture(c, camp, it);
            if (f != null) {
                ImageView pic = new ImageView(c);
                pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
                pic.setContentDescription("Post " + (i + 1) + " picture");
                tile.addView(pic, new FrameLayout.LayoutParams(-1, -1));
                tile.setTag("planning_picture");
                if (c instanceof Activity) {
                    PostGrid.thumb((Activity) c, pic, null, f.getPath(), side);
                    if (CampaignRunner.isVideo(camp, it)) {
                        VideoTile.dress((Activity) c, tile, pic, null, CampaignRunner.madeVideo(c, camp, it), false, 0, it.id);
                    }
                }
            } else {
                tile.addView(new Shimmer(c), new FrameLayout.LayoutParams(-1, -1));
                tile.setTag("planning_shimmer");
                tile.setContentDescription("Picture being made");
                if (it != null && !planning && it.imageHtml != null && !it.imageHtml.isEmpty()) {
                    draw(c, camp, it); // the plan is written: its first pictures are drawn now, the card shows each
                }
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, side, 1f);
            if (i % 3 > 0) {
                lp.leftMargin = Ui.dp(c, 6);
            }
            row.addView(tile, lp);
        }
        if (row != null) {
            for (int k = n % 3; k != 0 && k < 3; k++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, side, 1f);
                lp.leftMargin = Ui.dp(c, 6);
                row.addView(new View(c), lp); // empty cells keep the tiles square
            }
        }
    }

    /** Draws one post's picture in the background, once (the card picks it up on its next look). */
    private static final java.util.Set<String> DRAWING = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void draw(Context c, final Campaign camp, final Campaign.Item it) {
        final String key = camp.id + "/" + it.id;
        if (!DRAWING.add(key)) {
            return;
        }
        final Context app = c.getApplicationContext();
        ai.ibiko.Background.job(() -> {
            try {
                CampaignRunner.pictureOf(app, camp, it);
            } finally {
                DRAWING.remove(key);
            }
        }, "ibiko-plan-picture").start();
    }
}
