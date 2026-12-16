package ai.ibiko.chat.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

import ai.ibiko.marketing.LocalSearch;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.CampaignStudio;
import ai.ibiko.social.campaign.Product;

/**
 * Google (local search): the Business Profile's description, a weekly post for each product, and replies to reviews.
 * Each is copied and pasted into the profile, which opens from here; posting through Google's API needs Google's
 * approval first. Opened from Results.
 */
public final class LocalSearchActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    private LinearLayout body;
    private EditText reviewer, review, reply;
    private int stars = 5;
    private boolean drafting;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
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
        head.addView(Ui.text(this, "Google: listing and reviews", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.RESULTS);
        setContentView(root);
        Ui.fitInsets(root);
        reviewer = Ui.field(this, "Their name", state == null ? "" : state.getString("reviewer", ""), false, false);
        reviewer.setTag("local_reviewer");
        review = Ui.field(this, "Paste the review", state == null ? "" : state.getString("review", ""), false, true);
        review.setTag("local_review");
        reply = Ui.field(this, "Your reply", state == null ? "" : state.getString("reply", ""), false, true);
        reply.setTag("local_reply");
        stars = state == null ? 5 : state.getInt("stars", 5);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("reviewer", reviewer.getText().toString());
        out.putString("review", review.getText().toString());
        out.putString("reply", reply.getText().toString());
        out.putInt("stars", stars);
    }

    private Brand brand() {
        return CampaignRunner.brands(this).current();
    }

    void draw() {
        body.removeAllViews();
        Brand b = brand();
        List<Product> products = CampaignRunner.catalog(this).all();
        body.addView(Ui.text(this, "When people nearby search Google for what you sell, your Business Profile shows up."
                + " Ibiko writes it; you paste it in.", 13, Ui.SUB, false), Ui.wide(this, 4));

        LinearLayout listing = Cards.box(this);
        listing.setTag("local_listing");
        listing.addView(Cards.label(this, "Your listing"));
        StringBuilder steps = new StringBuilder();
        int n = 1;
        for (String s : LocalSearch.checklist()) {
            steps.append(n++).append(". ").append(s).append('\n');
        }
        listing.addView(Ui.text(this, steps.toString().trim(), 13, Ui.SUB, false), Ui.wide(this, 4));
        String description = LocalSearch.description(b, products);
        if (description.isEmpty()) {
            listing.addView(Ui.text(this, "Add your business in Brand and your products, and the description is written from them.",
                    13, Ui.CORAL, false), Ui.wide(this, 8));
        } else {
            TextView d = Ui.text(this, description, 14, Ui.TEXT, false);
            d.setTag("local_description");
            listing.addView(d, Ui.wide(this, 8));
            listing.addView(copy("Copy the description", "local_copy_description", description), Ui.wide(this, 8));
        }
        listing.addView(button("Open your Business Profile", true, "local_open", v -> open()), Ui.wide(this, 8));
        body.addView(listing, Ui.wide(this, 12));

        LinearLayout posts = Cards.box(this);
        posts.setTag("local_posts");
        posts.addView(Cards.label(this, "Posts"));
        posts.addView(Ui.text(this, "Post one a week under \"Add update\", with the product's photo.", 13, Ui.SUB, false), Ui.wide(this, 4));
        int shown = 0;
        for (Product p : products) {
            if (p.soldOut() || shown >= 5) {
                continue;
            }
            shown++;
            String post = LocalSearch.post(p, b);
            posts.addView(Ui.text(this, post, 14, Ui.TEXT, false), Ui.wide(this, 10));
            posts.addView(copy("Copy", "local_copy_post_" + p.id, post), Ui.wide(this, 4));
        }
        if (shown == 0) {
            posts.addView(Ui.text(this, "Add a product and its post is written here.", 13, Ui.SUB, false), Ui.wide(this, 8));
        }
        body.addView(posts, Ui.wide(this, 12));

        LinearLayout reviews = Cards.box(this);
        reviews.setTag("local_reviews");
        reviews.addView(Cards.label(this, "Reply to a review"));
        reviews.addView(Ui.text(this, "Reply to every review. Good ones get thanks; a bad one gets an apology and an invitation"
                + " to talk, never an argument.", 13, Ui.SUB, false), Ui.wide(this, 4));
        LinearLayout row = new LinearLayout(this);
        for (int i = 1; i <= 5; i++) {
            final int s = i;
            TextView star = Ui.button(this, i + "★", i == stars);
            star.setTag("local_stars_" + i);
            star.setOnClickListener(v -> {
                stars = s;
                draw();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = i == 1 ? 0 : Ui.dp(this, 4);
            row.addView(star, lp);
        }
        reviews.addView(row, Ui.wide(this, 8));
        for (EditText e : new EditText[] {reviewer, review}) {
            detach(e);
            reviews.addView(e, Ui.wide(this, 6));
        }
        TextView draft = button(drafting ? "Writing…" : "Draft the reply", false, "local_draft", v -> draft());
        draft.setEnabled(!drafting);
        reviews.addView(draft, Ui.wide(this, 8));
        detach(reply);
        reviews.addView(reply, Ui.wide(this, 8));
        reviews.addView(button("Copy the reply", true, "local_copy_reply", v -> clip("Reply", reply.getText().toString())), Ui.wide(this, 8));
        body.addView(reviews, Ui.wide(this, 12));
    }

    private static void detach(View v) {
        if (v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    void draft() {
        final int s = stars;
        final String who = reviewer.getText().toString(), words = review.getText().toString();
        Brand b = brand();
        final String business = b == null ? "" : b.name;
        final ai.ibiko.social.campaign.CampaignPlanner.Brain brain = words.trim().isEmpty() ? null : CampaignStudio.brain(this);
        if (brain == null) {
            reply.setText(LocalSearch.template(s, who, business));
            return;
        }
        drafting = true;
        draw();
        ai.ibiko.Background.job(() -> {
            final String got = LocalSearch.reply(s, who, words, business, brain);
            runOnUiThread(() -> {
                drafting = false;
                if (!isFinishing() && !isDestroyed()) {
                    reply.setText(got);
                    draw();
                }
            });
        }, "ibiko-review-reply").start();
    }

    private void open() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(LocalSearch.PROFILE)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "No browser could open it.", Toast.LENGTH_SHORT).show();
        }
    }

    private TextView copy(String label, String tag, final String text) {
        return button(label, false, tag, v -> clip(label, text));
    }

    private void clip(String label, String text) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null && !text.trim().isEmpty()) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            Toast.makeText(this, "Copied.", Toast.LENGTH_SHORT).show();
        }
    }

    private TextView button(String s, boolean main, String tag, View.OnClickListener click) {
        TextView b = Ui.button(this, s, main);
        b.setTag(tag);
        b.setOnClickListener(click);
        return b;
    }
}
