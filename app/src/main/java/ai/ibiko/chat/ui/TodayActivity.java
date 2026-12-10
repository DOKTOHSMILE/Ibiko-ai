package ai.ibiko.chat.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.util.List;
import java.util.TimeZone;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.ContentCalendar;
import ai.ibiko.social.campaign.TodayPlan;

/**
 * Today and tomorrow across every campaign on one page: what needs the person first (share, try again, approve), then
 * each day's posts in time order with their pictures, each with its own buttons to move, skip, let go or try again.
 * Tapping a post opens all its actions (edit, new picture, share …).
 */
public final class TodayActivity extends AppCompatActivity {
    private LinearLayout body;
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
        ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_close, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Close");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        head.addView(Ui.text(this, "Today", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView calendar = Ui.text(this, "Calendar", 14, Ui.ACCENT, true);
        calendar.setPadding(cp, cp, cp, cp);
        calendar.setOnClickListener(v -> startActivity(new Intent(this, CalendarActivity.class)));
        head.addView(calendar);
        root.addView(head);

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw(); // back from a share, a campaign or an edit
    }

    void draw() {
        body.removeAllViews();
        long now = System.currentTimeMillis();
        TodayPlan p = TodayPlan.of(CampaignRunner.store(this).all(), now, zone);
        body.addView(Ui.text(this, java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(new java.util.Date(now)),
                14, Ui.SUB, false));

        LinearLayout tiles = new LinearLayout(this);
        tiles.addView(tile(String.valueOf(p.out), "out today"), new LinearLayout.LayoutParams(0, -2, 1f));
        tiles.addView(tile(String.valueOf(p.toCome), "to come"), gapped());
        tiles.addView(tile(String.valueOf(p.needs.size()), "need you"), gapped());
        tiles.addView(tile(String.valueOf(p.tomorrow.size()), "tomorrow"), gapped());
        body.addView(tiles, Ui.wide(this, 10));

        if (!p.needs.isEmpty()) {
            body.addView(Ui.text(this, "Needs you", 16, Ui.TEXT, true), Ui.wide(this, 18));
            for (TodayPlan.Needed n : p.needs) {
                body.addView(needCard(n), Ui.wide(this, 8));
            }
        }
        day("Today", p.today, "Nothing planned for the rest of today.");
        day("Tomorrow", p.tomorrow, "Nothing planned for tomorrow.");
        if (p.today.isEmpty() && p.tomorrow.isEmpty()) {
            TextView start = Ui.button(this, "See your campaigns", true);
            start.setOnClickListener(v -> startActivity(new Intent(this, CampaignsActivity.class)));
            body.addView(start, Ui.wide(this, 16));
        }
    }

    private LinearLayout.LayoutParams gapped() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginStart(Ui.dp(this, 8));
        return lp;
    }

    private View tile(String n, String label) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        int p = Ui.dp(this, 10);
        t.setPadding(p, p, p, p);
        t.setBackground(Ui.round(this, Ui.CARD, Ui.BORDER, 14));
        TextView big = Ui.text(this, n, 20, Ui.TEXT, true);
        big.setGravity(Gravity.CENTER);
        TextView small = Ui.text(this, label, 12, Ui.SUB, false);
        small.setGravity(Gravity.CENTER);
        t.addView(big);
        t.addView(small);
        return t;
    }

    private void day(String name, List<ContentCalendar.Entry> es, String none) {
        body.addView(Ui.text(this, name + (es.isEmpty() ? "" : "  ·  " + es.size() + " post" + (es.size() == 1 ? "" : "s")),
                16, Ui.TEXT, true), Ui.wide(this, 18));
        if (es.isEmpty()) {
            body.addView(Ui.text(this, none, 14, Ui.SUB, false), Ui.wide(this, 6));
            return;
        }
        for (ContentCalendar.Entry e : es) {
            body.addView(postCard(e.campaign, e.item, e.kind), Ui.wide(this, 8));
        }
    }

    private View needCard(final TodayPlan.Needed n) {
        LinearLayout card = card(n.campaign, n.item, TodayPlan.why(n), Ui.AMBER);
        TextView act = Ui.button(this, TodayPlan.act(n.need), true);
        act.setOnClickListener(v -> {
            Campaign c = CampaignRunner.store(this).get(n.campaign.id);
            Campaign.Item it = c == null ? null : find(c, n.item.id);
            if (it == null) {
                draw();
            } else if (n.need == TodayPlan.Need.SHARE) {
                startActivity(PostShareActivity.intent(this, c.id, it.id, it.network));
            } else if (n.need == TodayPlan.Need.RETRY) {
                PostActions.again(this, c, it, this::draw);
            } else {
                openCampaign(c);
            }
        });
        card.addView(act, Ui.wide(this, 10));
        return card;
    }

    private View postCard(final Campaign camp, final Campaign.Item item, final ContentCalendar.Kind kind) {
        java.text.DateFormat tf = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT);
        String top = tf.format(new java.util.Date(item.at)) + "  ·  " + CampaignRunner.shown(item.network) + "  ·  "
                + (kind == ContentCalendar.Kind.DRAFT ? "To approve" : kind.shown);
        LinearLayout card = card(camp, item, top, CalendarActivity.colour(kind));
        LinearLayout buttons = new LinearLayout(this);
        if (kind == ContentCalendar.Kind.PLANNED) {
            buttons.addView(small("Move", v -> withItem(camp, item, (c, it) -> PostActions.when(this, c, it, this::draw))), weight(false));
            buttons.addView(small("Edit", v -> withItem(camp, item, (c, it) -> PostActions.edit(this, c, it, this::draw))), weight(true));
            buttons.addView(small("Skip", v -> withItem(camp, item, (c, it) -> {
                ContentCalendar.hold(it); // kept, not deleted: "Let it go out" puts it back
                PostActions.save(this, c, this::draw);
                CampaignRunner.arm(this, 0);
            })), weight(true));
        } else if (kind == ContentCalendar.Kind.HELD && ContentCalendar.held(item)) {
            buttons.addView(small("Let it go out", v -> withItem(camp, item, (c, it) -> {
                ContentCalendar.letGo(c, it, System.currentTimeMillis());
                PostActions.save(this, c, this::draw);
                CampaignRunner.arm(this, 0);
            })), weight(false));
        } else if (kind == ContentCalendar.Kind.FAILED) {
            buttons.addView(small("Try again", v -> withItem(camp, item, (c, it) -> PostActions.again(this, c, it, this::draw))), weight(false));
            // the network's own app with the words and picture ready: the person posts it, Ibiko marks it shared
            buttons.addView(small("Post it myself", v -> startActivity(PostShareActivity.intent(this, camp.id, item.id,
                    item.network))), weight(true));
        } else if (kind == ContentCalendar.Kind.DRAFT) {
            buttons.addView(small("Review plan", v -> openCampaign(camp)), weight(false));
        } else if (kind == ContentCalendar.Kind.POSTED && item.handoff && !item.shared) {
            buttons.addView(small("Share now", v -> startActivity(PostShareActivity.intent(this, camp.id, item.id, item.network))), weight(false));
        }
        if (buttons.getChildCount() > 0) {
            card.addView(buttons, Ui.wide(this, 10));
        }
        card.setOnClickListener(v -> {
            if (kind == ContentCalendar.Kind.DRAFT) {
                openCampaign(camp);
            } else {
                withItem(camp, item, (c, it) -> PostActions.menu(this, c, it, this::draw));
            }
        });
        Ui.press(card);
        return card;
    }

    /** A post's card: its picture beside the top line, the campaign, and the words. */
    private LinearLayout card(Campaign camp, Campaign.Item item, String top, int dot) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 12);
        card.setPadding(p, p, p, p);
        card.setBackground(Ui.round(this, Ui.CARD, Ui.BORDER, 14));
        LinearLayout row = new LinearLayout(this);
        Bitmap pic = thumb(item);
        if (pic != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(pic);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setBackground(Ui.round(this, Ui.SURFACE, 0, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72));
            lp.setMarginEnd(Ui.dp(this, 12));
            row.addView(iv, lp);
        }
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        android.text.SpannableStringBuilder t = new android.text.SpannableStringBuilder("● ");
        t.setSpan(new android.text.style.ForegroundColorSpan(dot), 0, 1, 0);
        t.append(top);
        TextView title = Ui.text(this, "", 14, Ui.TEXT, true);
        title.setText(t);
        words.addView(title);
        words.addView(Ui.text(this, camp.name, 12, Ui.SUB, false), Ui.wide(this, 2));
        String w = item.text.replaceAll("\\s+", " ").trim();
        TextView text = Ui.text(this, w.length() > 120 ? w.substring(0, 120) + "…" : w, 14, Ui.TEXT, false);
        words.addView(text, Ui.wide(this, 4));
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(row);
        return card;
    }

    /** The post's picture, small: its drawn picture, else the first photo added to it. */
    private Bitmap thumb(Campaign.Item it) {
        String path = !it.imagePath.isEmpty() && new File(it.imagePath).isFile() ? it.imagePath
                : !it.photos.isEmpty() && new File(it.photos.get(0)).isFile() ? it.photos.get(0) : null;
        if (path == null) {
            return null;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int side = Math.max(o.outWidth, o.outHeight), want = Ui.dp(this, 144);
        o.inSampleSize = 1;
        while (side / (o.inSampleSize * 2) >= want) {
            o.inSampleSize *= 2;
        }
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(path, o);
    }

    private TextView small(String label, View.OnClickListener l) {
        TextView b = Ui.text(this, label, 14, Ui.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(Ui.dp(this, 40));
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        b.setBackground(Ui.round(this, Ui.SURFACE, Ui.LINE, 12));
        b.setOnClickListener(l);
        Ui.press(b);
        return b;
    }

    private LinearLayout.LayoutParams weight(boolean gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        if (gap) {
            lp.setMarginStart(Ui.dp(this, 8));
        }
        return lp;
    }

    private interface WithItem {
        void run(Campaign c, Campaign.Item it);
    }

    /** Acts on the saved post (it may have changed since the page was drawn); redraws when it's gone. */
    private void withItem(Campaign camp, Campaign.Item item, WithItem w) {
        Campaign c = CampaignRunner.store(this).get(camp.id);
        Campaign.Item it = c == null ? null : find(c, item.id);
        if (it == null) {
            draw();
        } else {
            w.run(c, it);
        }
    }

    private void openCampaign(Campaign c) {
        startActivity(new Intent(this, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, c.id));
    }

    private static Campaign.Item find(Campaign c, String id) {
        for (Campaign.Item it : c.items) {
            if (it.id.equals(id)) {
                return it;
            }
        }
        return null;
    }
}
