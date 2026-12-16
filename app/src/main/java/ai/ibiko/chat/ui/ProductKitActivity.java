package ai.ibiko.chat.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.util.List;

import ai.ibiko.marketing.ProductKit;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/**
 * Product-to-Ad: one product's words for every network, each shown as the buyer first sees it (cut where the network
 * puts "See more"), with what to fix before it goes out, and Copy or Share with the product's own photo.
 */
public final class ProductKitActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    public static final String EXTRA_ID = "product";

    private LinearLayout body;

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
        ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_arrow_back, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Back");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        head.addView(Ui.text(this, "Posts and ads", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, TabBar.CREATE);
        setContentView(root);
        Ui.fitInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    void draw() {
        body.removeAllViews();
        String id = getIntent().getStringExtra(EXTRA_ID);
        final Product p = id == null ? null : CampaignRunner.catalog(this).get(id);
        Brand current = CampaignRunner.brands(this).current();
        List<ProductKit.Piece> kit = ProductKit.make(p, current);
        if (kit.isEmpty()) {
            body.addView(Cards.emptyState(this, p == null ? "No product" : "Nothing to sell",
                    p == null ? "Pick a product in Products first." : p.name + " is sold out. Update its stock to make posts for it.",
                    "Open products", v -> startActivity(new Intent(this, CatalogActivity.class))), Ui.wide(this, 12));
            return;
        }
        body.addView(Ui.text(this, "Made only from what you typed for " + p.name + ": nothing added, and the cost is"
                + " never shown. Share puts the product's own photo with the words.", 13, Ui.SUB, false), Ui.wide(this, 4));
        final File photo = CampaignRunner.catalog(this).photoFile(p.id);
        body.addView(videoCard(p, current, photo), Ui.wide(this, 12));
        TextView test = Ui.button(this, "Test 3 versions and see which sells", false);
        test.setTag("kit_experiment");
        test.setOnClickListener(v -> startActivity(new Intent(this, ExperimentsActivity.class)
                .putExtra(ExperimentsActivity.EXTRA_PRODUCT, p.id)));
        body.addView(test, Ui.wide(this, 12));
        TextView advertise = Ui.button(this, "Advertise this product", false);
        advertise.setTag("kit_advertise");
        advertise.setOnClickListener(v -> startActivity(new Intent(this, AdvertiseActivity.class)
                .putExtra(AdvertiseActivity.EXTRA_PRODUCT, p.id)));
        body.addView(advertise, Ui.wide(this, 8));
        for (final ProductKit.Piece piece : kit) {
            ProductKit.Preview v = ProductKit.preview(piece);
            String shown = (piece.headline.isEmpty() ? "" : piece.headline + "\n\n") + v.shown;
            LinearLayout card = Cards.actionCard(this, piece.network.shown, shown, null, null);
            card.setTag("kit_" + piece.network.name().toLowerCase(java.util.Locale.ROOT));
            for (String problem : v.problems) {
                card.addView(Ui.text(this, "⚠ " + problem, 13, Ui.AMBER, false), Ui.wide(this, 6));
            }
            LinearLayout buttons = new LinearLayout(this);
            TextView copy = Ui.button(this, "Copy", false);
            copy.setOnClickListener(x -> copy(piece));
            TextView share = Ui.button(this, "Share", true);
            share.setOnClickListener(x -> share(piece, photo));
            buttons.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1f);
            sl.leftMargin = Ui.dp(this, 8);
            buttons.addView(share, sl);
            card.addView(buttons, Ui.wide(this, 10));
            body.addView(card, Ui.wide(this, 12));
        }
    }

    /** A video made right now, so a second tap waits for it. */
    private boolean making;

    /** Short videos from the product's own photo: 5, 15 or 30 seconds, captions set by the app. */
    private LinearLayout videoCard(final Product p, final Brand b, final File photo) {
        LinearLayout card = Cards.actionCard(this, "Video", photo.isFile()
                ? "A short upright video from the product's photo, with its name, price and how to order."
                : "Add the product's photo first: the video is made from it.", null, null);
        card.setTag("kit_video");
        if (!photo.isFile()) {
            return card;
        }
        LinearLayout buttons = new LinearLayout(this);
        for (final int seconds : ai.ibiko.marketing.ProductVideo.LENGTHS) {
            TextView go = Ui.button(this, seconds + " s", seconds == 15);
            go.setTag("video_" + seconds);
            go.setOnClickListener(x -> video(p, b, photo, seconds));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = buttons.getChildCount() == 0 ? 0 : Ui.dp(this, 8);
            buttons.addView(go, lp);
        }
        card.addView(buttons, Ui.wide(this, 10));
        return card;
    }

    private void video(final Product p, final Brand b, final File photo, final int seconds) {
        if (making) {
            return;
        }
        final ai.ibiko.marketing.ProductVideo.Board board = ai.ibiko.marketing.ProductVideo.of(p, b, seconds);
        if (board.lines.isEmpty()) {
            return;
        }
        making = true;
        Toast.makeText(this, "Making the " + seconds + "-second video…", Toast.LENGTH_SHORT).show();
        final File out = new File(new File(getCacheDir(), "kit"), p.id + "-" + seconds + "s.mp4");
        new Thread(() -> {
            out.getParentFile().mkdirs();
            File made = null;
            try {
                made = ai.ibiko.social.campaign.ClipMaker.explainer(java.util.Collections.singletonList(photo),
                        board.lines, board.ms, out, null);
            } catch (RuntimeException ignored) {
                // said below
            }
            final File done = made;
            runOnUiThread(() -> {
                making = false;
                if (isFinishing()) {
                    return;
                }
                android.net.Uri u = done == null ? null : ai.ibiko.main.Shareable.uri(this, done);
                if (u == null) {
                    Toast.makeText(this, "The video couldn't be made on this phone.", Toast.LENGTH_LONG).show();
                    return;
                }
                Intent send = new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(Intent.createChooser(send, p.name + ", " + seconds + " seconds"));
                } catch (android.content.ActivityNotFoundException e) {
                    Toast.makeText(this, "Saved; no app here can share a video.", Toast.LENGTH_LONG).show();
                }
            });
        }, "kit-video").start();
    }

    private String words(ProductKit.Piece piece) {
        return piece.headline.isEmpty() ? piece.text : piece.headline + "\n" + piece.text;
    }

    private void copy(ProductKit.Piece piece) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(piece.network.shown, words(piece)));
        }
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
    }

    private void share(ProductKit.Piece piece, File photo) {
        Intent send = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, words(piece));
        android.net.Uri u = photo.isFile() ? ai.ibiko.main.Shareable.uri(this, photo) : null;
        if (u != null) {
            send.setType("image/*").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            send.setType("text/plain");
        }
        try {
            startActivity(Intent.createChooser(send, piece.network.shown));
        } catch (android.content.ActivityNotFoundException e) {
            copy(piece);
        }
    }
}
