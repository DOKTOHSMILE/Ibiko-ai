package ai.ibiko.chat.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

import ai.ibiko.social.campaign.Catalog;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Product;

/**
 * The business's products: each with its photo, name, price and a few words, saved once and used by every campaign
 * (the real photo in the pictures, the real price in posts and replies). Without {@link #EXTRA_ID} the list; with
 * it, one product to add or change.
 */
public final class CatalogActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        if (editing == null) {
            list();
        }
    }

    static final String EXTRA_ID = "product";
    private static final int PICK = 7;
    /** The longest side a product photo is kept at (a campaign picture is 1080 across). */
    static final int PHOTO_SIDE = 1080;

    private LinearLayout body;
    private Catalog catalog;
    private Product editing;
    private ImageView photoView;
    private File pickedPhoto;
    /** The product's other photos: ids already kept, and photos just picked (not saved yet). */
    private final java.util.List<String> keptMore = new java.util.ArrayList<String>();
    private final java.util.List<File> newMore = new java.util.ArrayList<File>();
    private LinearLayout moreStrip;
    private boolean replaceMain;
    static final int MOST_MORE = 8;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        catalog = CampaignRunner.catalog(this);
        String id = getIntent().getStringExtra(EXTRA_ID);
        // the frame (top bar, scroll, body) is res/layout/screen_catalog.xml; the cards are drawn into the body
        Screen s = Screen.of(this, ai.ibiko.R.layout.screen_catalog);
        LinearLayout root = s.column();
        body = s.body;
        int pad = Ui.dp(this, 16);
        s.title.setText(id == null ? "Products" : id.isEmpty() ? "New product" : "Product");
        if (id != null) {
            editing = id.isEmpty() ? null : catalog.get(id);
            if (editing == null) {
                editing = new Product();
                editing.id = "p" + System.currentTimeMillis();
            }
            root.addView(editFoot(pad));
        }
        TabBar.attach(this, root, "");
        setContentView(root);
        Ui.fitInsets(root);
        if (id != null) {
            editForm();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ai.ibiko.marketing.MarketWorker.keep(this); // deals and market prices, looked up in the background
        if (editing == null) {
            list(); // back from a product
        }
    }

    private void list() {
        body.removeAllViews();
        body.addView(Ui.text(this, "Add what you sell once. Campaigns show the real photo in their pictures and use the"
                + " real price in posts and replies, so neither is made up.", 14, Ui.SUB, false));
        TextView add = Ui.button(this, "Add a product", true);
        add.setOnClickListener(v -> startActivity(new Intent(this, CatalogActivity.class).putExtra(EXTRA_ID, "")));
        body.addView(add, Ui.wide(this, 16));
        if (!catalog.all().isEmpty()) {
            TextView share = Ui.button(this, "Share price list", false);
            share.setTag("share_price_list");
            share.setOnClickListener(v -> sharePriceList());
            body.addView(share, Ui.wide(this, 8));
        }
        final java.util.List<Product> restock = ai.ibiko.social.campaign.Stock.toRestock(catalog.all());
        if (!restock.isEmpty()) {
            TextView re = Ui.button(this, "Restock list (" + restock.size() + ")", false);
            re.setTag("restock_list");
            re.setOnClickListener(v -> {
                ai.ibiko.social.campaign.Brand b = CampaignRunner.brands(this).current();
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, ai.ibiko.social.campaign.Stock.restockList(b == null ? "" : b.name, catalog.all())),
                        "Send the restock list with"));
            });
            body.addView(re, Ui.wide(this, 8));
        }
        body.addView(select.bar(this, Select.ids(catalog.all(), x -> x.id), "product", "products",
                "Their photos go too. Campaigns already planned keep their words.", this::list, ids -> {
                    for (String id : ids) {
                        try {
                            catalog.remove(id);
                        } catch (java.io.IOException e) {
                            android.widget.Toast.makeText(this, "A product couldn't be deleted.", android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }
                }), Ui.wide(this, 8));
        for (final Product p : catalog.all()) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            ImageView pic = new ImageView(this);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setBackground(Ui.round(this, Ui.FIELD, 0, 12));
            pic.setClipToOutline(true);
            File f = catalog.photoFile(p.id);
            if (f.isFile()) {
                PostGrid.thumb(this, pic, null, f.getPath(), Ui.dp(this, 56)); // off the main thread
            }
            pic.setContentDescription(p.name);
            row.addView(pic, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(Ui.dp(this, 12), 0, 0, 0);
            words.addView(Ui.text(this, p.name, 15, Ui.TEXT, true));
            String under = (p.price.isEmpty() ? "No price" : p.price) + (p.about.isEmpty() ? "" : " · " + p.about.replaceAll("\\s+", " "));
            TextView u = Ui.text(this, under, 13, Ui.SUB, false);
            u.setMaxLines(2);
            u.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(u);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            Ui.press(row);
            row.setOnClickListener(v -> startActivity(new Intent(this, CatalogActivity.class).putExtra(EXTRA_ID, p.id)));
            body.addView(select.item(this, p.id, row, this::list));
        }
    }

    final Select select = new Select();

    private EditText name, price, about, cost, stock, variants, faqs;

    private void editForm() {
        body.removeAllViews();
        photoView = new ImageView(this);
        photoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photoView.setBackground(Ui.round(this, Ui.FIELD, 0, 16));
        photoView.setClipToOutline(true);
        photoView.setContentDescription("Product photo. Tap to choose one");
        File f = catalog.photoFile(editing.id);
        if (f.isFile()) {
            PostGrid.thumb(this, photoView, null, f.getPath(), Ui.dp(this, 240));
        }
        photoView.setOnClickListener(v -> {
            replaceMain = true;
            pickPhoto();
        });
        body.addView(photoView, new LinearLayout.LayoutParams(-1, Ui.dp(this, 220)));
        keptMore.clear();
        keptMore.addAll(editing.more);
        newMore.clear();
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        moreStrip = new LinearLayout(this);
        moreStrip.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(moreStrip);
        body.addView(scroll, Ui.wide(this, 8));
        TextView add = Ui.button(this, "Add photos from the gallery", false);
        add.setTag("product_add_photos");
        add.setOnClickListener(v -> {
            replaceMain = false;
            pickPhoto();
        });
        body.addView(add, Ui.wide(this, 8));
        drawMore();
        TextView pick = Ui.text(this, f.isFile() ? "Change the photo" : "Choose a photo", 14, Ui.ACCENT, false);
        pick.setMinHeight(Ui.dp(this, 48));
        pick.setGravity(Gravity.CENTER);
        pick.setOnClickListener(v -> pickPhoto());
        body.addView(pick);
        if (catalog.get(editing.id) != null) {
            TextView kit = Ui.button(this, "Make posts and ads", true);
            kit.setTag("make_kit");
            kit.setOnClickListener(v -> startActivity(new Intent(this, ProductKitActivity.class)
                    .putExtra(ProductKitActivity.EXTRA_ID, editing.id)));
            body.addView(kit, Ui.wide(this, 8));
            TextView plan = Ui.button(this, "Plan a campaign for it", false);
            plan.setTag("product_campaign");
            plan.setOnClickListener(v -> startActivity(CampaignWizardActivity.forProduct(this, editing.id)));
            body.addView(plan, Ui.wide(this, 8));
            body.addView(Ui.text(this, marketLine(ai.ibiko.marketing.MarketPrice.Store.of(this).get(editing.id), editing.price),
                    13, Ui.SUB, false), Ui.wide(this, 12));
            TextView market = Ui.button(this, "Check market price", false);
            market.setTag("product_market_check");
            market.setOnClickListener(v -> Toast.makeText(this, ai.ibiko.marketing.MarketWorker.priceNow(this, editing.id)
                    ? "Checking the marketplaces. Open the product again in a minute or two." : "Couldn't start the check. Try again.",
                    Toast.LENGTH_SHORT).show());
            body.addView(market, Ui.wide(this, 6));
            askedFor(editing);
        }
        name = field("Name", "E.g. Rechargeable stun torch", editing.name, 1);
        price = field("Price in naira", "E.g. 18,000", plain(editing.price), 1);
        about = field("About it", "What it does, what's in the box, delivery", editing.about, 4);
        variants = field("Sizes or colours", "E.g. Black, silver; small, large", editing.variants, 1);
        cost = field("What it costs you, in naira (private)", "E.g. 11,500. Ibiko uses it for profit, never in posts", plain(editing.cost), 1);
        stock = field("How many are left", "E.g. 12. Leave empty if you don't count; 0 stops Ibiko promoting it", editing.stock, 1);
        stock.setInputType(InputType.TYPE_CLASS_NUMBER);
        Ui.money(price);
        Ui.money(cost);
        faqs = field("Customers' questions and your answers", "One a line, e.g. Do you deliver to Abuja? Yes, ₦3,000, 2 days",
                editing.faqs, 3);
    }

    private EditText field(String label, String hint, String value, int lines) {
        EditText e = Ui.field(this, hint, value, false, lines > 1);
        if (lines > 1) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(lines);
            e.setMaxLines(10);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        }
        e.setId(android.view.View.generateViewId());
        TextView l = Ui.text(this, label, 13, Ui.SUB, true);
        l.setLabelFor(e.getId());
        body.addView(l, Ui.wide(this, 16));
        body.addView(e, Ui.wide(this, 6));
        return e;
    }

    private LinearLayout editFoot(int pad) {
        LinearLayout foot = new LinearLayout(this);
        foot.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 12));
        TextView remove = Ui.button(this, "Delete", false);
        remove.setOnClickListener(v -> {
            try {
                catalog.remove(editing.id);
            } catch (IOException ignored) {
                // the list shows what was kept
            }
            finish();
        });
        TextView save = Ui.button(this, "Save", true);
        save.setOnClickListener(v -> save());
        foot.addView(remove, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 2f);
        sl.leftMargin = Ui.dp(this, 12);
        foot.addView(save, sl);
        return foot;
    }

    private void save() {
        editing.name = name.getText().toString().trim();
        editing.price = naira(price.getText().toString().trim());
        editing.about = about.getText().toString().trim();
        editing.variants = variants.getText().toString().trim();
        editing.cost = naira(cost.getText().toString().trim());
        editing.stock = stock.getText().toString().trim();
        editing.faqs = faqs.getText().toString().trim();
        if (editing.name.isEmpty()) {
            name.setError("Give it a name");
            name.requestFocus();
            return;
        }
        if (pickedPhoto != null && pickedPhoto.isFile()) {
            File to = catalog.photoFile(editing.id);
            to.getParentFile().mkdirs();
            if (!pickedPhoto.renameTo(to)) {
                Toast.makeText(this, "The photo couldn't be kept.", Toast.LENGTH_SHORT).show();
            }
        }
        editing.photo = catalog.photoFile(editing.id).isFile() ? catalog.photoFile(editing.id).getName() : "";
        keepMore();
        try {
            catalog.put(editing);
            finish();
        } catch (IOException e) {
            Toast.makeText(this, "Not saved: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void pickPhoto() {
        Gallery.open(this, PICK, 1 + MOST_MORE); // several at once: the first is the main photo when there's none
    }

    /** The other photos as small tiles; a tap offers to make it the main photo or remove it. */
    private void drawMore() {
        if (moreStrip == null) {
            return;
        }
        moreStrip.removeAllViews();
        int side = Ui.dp(this, 76);
        java.util.List<Object> all = new java.util.ArrayList<Object>(keptMore);
        all.addAll(newMore);
        for (final Object o : all) {
            final File f = o instanceof File ? (File) o : catalog.photoFile((String) o);
            ImageView t = new ImageView(this);
            t.setScaleType(ImageView.ScaleType.CENTER_CROP);
            t.setBackground(Ui.round(this, Ui.FIELD, 0, 12));
            t.setClipToOutline(true);
            t.setContentDescription("Another photo of it. Tap to make it the main photo or remove it");
            PostGrid.thumb(this, t, null, f.getPath(), side);
            t.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("This photo")
                    .setItems(new String[] {"Make it the main photo", "Remove it"}, (d, w) -> {
                        if (w == 0) {
                            mainFrom(o, f);
                        } else {
                            keptMore.remove(o);
                            newMore.remove(o);
                        }
                        drawMore();
                    }).setNegativeButton("Cancel", null).show());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
            lp.rightMargin = Ui.dp(this, 8);
            moreStrip.addView(t, lp);
        }
        moreStrip.setVisibility(all.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
    }

    /** Swaps a tile with the main photo (the main one joins the others). */
    private void mainFrom(Object o, File f) {
        File copy = new File(getCacheDir(), "product-" + editing.id + "-main-" + System.nanoTime() + ".jpg");
        try {
            java.nio.file.Files.copy(f.toPath(), copy.toPath());
        } catch (IOException e) {
            Toast.makeText(this, "That photo couldn't be moved.", Toast.LENGTH_SHORT).show();
            return;
        }
        File oldMain = pickedPhoto != null && pickedPhoto.isFile() ? pickedPhoto : catalog.photoFile(editing.id);
        keptMore.remove(o);
        newMore.remove(o);
        if (oldMain.isFile()) {
            File keep = new File(getCacheDir(), "product-" + editing.id + "-was-" + System.nanoTime() + ".jpg");
            try {
                java.nio.file.Files.copy(oldMain.toPath(), keep.toPath());
                newMore.add(0, keep);
            } catch (IOException ignored) {
                // the old main photo is let go
            }
        }
        pickedPhoto = copy;
        PostGrid.thumb(this, photoView, null, copy.getPath(), Ui.dp(this, 240));
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        final java.util.List<Uri> uris = Gallery.picked(data);
        if (request != PICK || result != RESULT_OK || uris.isEmpty()) {
            return;
        }
        final boolean main = replaceMain || !(pickedPhoto != null && pickedPhoto.isFile()) && !catalog.photoFile(editing.id).isFile();
        final String stamp = String.valueOf(System.nanoTime());
        ai.ibiko.Background.job(() -> {
            final java.util.List<File> got = new java.util.ArrayList<File>();
            for (int i = 0; i < uris.size(); i++) {
                File out = new File(getCacheDir(), "product-" + editing.id + "-" + stamp + "-" + i + ".jpg");
                if (shrink(uris.get(i), out)) {
                    got.add(out);
                }
            }
            runOnUiThread(() -> {
                if (got.isEmpty()) {
                    Toast.makeText(this, uris.size() == 1 ? "That photo couldn't be read." : "Those photos couldn't be read.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                int from = 0;
                if (main) {
                    pickedPhoto = got.get(0);
                    PostGrid.thumb(this, photoView, null, pickedPhoto.getPath(), Ui.dp(this, 240));
                    from = 1;
                }
                for (int i = from; i < got.size() && keptMore.size() + newMore.size() < MOST_MORE; i++) {
                    newMore.add(got.get(i));
                }
                if (got.size() - from > 0 && keptMore.size() + newMore.size() >= MOST_MORE) {
                    Toast.makeText(this, "A product keeps up to " + (MOST_MORE + 1) + " photos.", Toast.LENGTH_SHORT).show();
                }
                drawMore();
            });
        }, "ibiko-product-photo").start();
    }

    /** The picked photo, at most {@link #PHOTO_SIDE} on its longest side, saved as a JPEG. */
    private boolean shrink(Uri uri, File out) {
        try {
            BitmapFactory.Options size = new BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, size);
            }
            if (size.outWidth <= 0 || size.outHeight <= 0) {
                return false;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (Math.max(size.outWidth, size.outHeight) / (o.inSampleSize * 2) >= PHOTO_SIDE) {
                o.inSampleSize *= 2;
            }
            Bitmap b;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                b = BitmapFactory.decodeStream(in, null, o);
            }
            if (b == null) {
                return false;
            }
            float k = PHOTO_SIDE / (float) Math.max(b.getWidth(), b.getHeight());
            if (k < 1f) {
                Bitmap s = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
                b.recycle();
                b = s;
            }
            int turn = AttachmentReader.rotation(this, uri); // a phone photo stored sideways is kept upright
            if (turn != 0) {
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.postRotate(turn);
                Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (r != b) {
                    b.recycle();
                    b = r;
                }
            }
            File part = new File(out.getParentFile(), out.getName() + ".part");
            try (FileOutputStream fo = new FileOutputStream(part)) {
                if (!b.compress(Bitmap.CompressFormat.JPEG, 85, fo)) {
                    part.delete();
                    return false;
                }
                fo.getFD().sync();
            }
            b.recycle();
            if (part.length() == 0 || !part.renameTo(out)) {
                part.delete();
                return false;
            }
            return true;
        } catch (IOException | RuntimeException e) {
            new File(out.getParentFile(), out.getName() + ".part").delete();
            return false;
        }
    }

    /** A small copy of a photo for the screen. */
    static Bitmap thumb(File f, int side) {
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), size);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 1;
        while (Math.max(size.outWidth, size.outHeight) / (o.inSampleSize * 2) >= side) {
            o.inSampleSize *= 2;
        }
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    /** Saves the other photos beside the main one ("<id>-2"…) and lets go of the ones removed. */
    private void keepMore() {
        java.util.List<String> ids = new java.util.ArrayList<String>(keptMore);
        for (File f : newMore) {
            String id = null;
            for (int n = 2; n < 100 && id == null; n++) {
                String tryId = editing.id + "-" + n;
                if (!ids.contains(tryId) && !editing.more.contains(tryId) && !catalog.photoFile(tryId).isFile()) {
                    id = tryId;
                }
            }
            File to = id == null ? null : catalog.photoFile(id);
            if (to != null && f.isFile()) {
                to.getParentFile().mkdirs();
                if (f.renameTo(to)) {
                    ids.add(id);
                }
            }
        }
        for (String old : editing.more) {
            if (!ids.contains(old)) {
                catalog.photoFile(old).delete();
            }
        }
        editing.more.clear();
        editing.more.addAll(ids);
        newMore.clear();
    }

    /** "₦18,000" as "18,000" for the number pad; anything else as it is. */
    static String plain(String saved) {
        String t = saved == null ? "" : saved.trim();
        return t.matches("\u20a6\\s*[0-9][0-9,]*(\\.[0-9]+)?") ? t.replaceFirst("^\u20a6\\s*", "") : t;
    }

    /** "18,000" typed on the number pad is kept as "₦18,000", as posts show it. */
    static String naira(String typed) {
        return typed.matches("[0-9][0-9,]*(\\.[0-9]+)?") ? "\u20a6" + typed : typed;
    }

    /** The product's market price in plain words, or how it is found when there is none yet. */
    static String marketLine(ai.ibiko.marketing.MarketPrice m, String ownPrice) {
        if (m == null) {
            return "Market price: not found yet. Ibiko looks it up on Jiji, Jumia, Konga and Facebook Marketplace every few days.";
        }
        String cmp = m.compare(ownPrice);
        return "Market price: " + m.line() + "." + (cmp.isEmpty() ? "" : " " + cmp);
    }

    /** Every product with its price as plain text, to send in WhatsApp (a chat, Status or a group) or anywhere else. */
    private void sharePriceList() {
        ai.ibiko.social.campaign.Brand b = CampaignRunner.brands(this).current();
        String text = ai.ibiko.social.campaign.PriceList.of(b == null ? "" : b.name, catalog.all(), b == null ? "" : b.whatsapp);
        if (text.isEmpty()) {
            Toast.makeText(this, "Give your products a name first.", Toast.LENGTH_SHORT).show();
            return;
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Share price list")
                .setItems(new String[] {"As text", "As a picture (for Status)"}, (d, which) -> {
                    if (which == 0) {
                        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, text), "Send the price list with"));
                    } else {
                        sharePriceListPicture(b == null ? "" : b.name, b == null ? "" : b.whatsapp);
                    }
                })
                .show();
    }

    /** The price list drawn as one tall picture, off the main thread, then sent. */
    private void sharePriceListPicture(String business, String whatsapp) {
        final android.content.Context app = getApplicationContext();
        final String html = ai.ibiko.social.campaign.PriceList.html(business, catalog.all(), whatsapp);
        Toast.makeText(this, "Drawing the price list\u2026", Toast.LENGTH_SHORT).show();
        ai.ibiko.Background.job(() -> {
            File out = new File(new File(app.getFilesDir(), "reports"), "price-list.jpg");
            out.getParentFile().mkdirs();
            final File made = ai.ibiko.social.campaign.CampaignImage.drawn(app, html, out,
                    ai.ibiko.social.campaign.PriceList.WIDTH, ai.ibiko.social.campaign.PriceList.HEIGHT).file;
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                if (made == null) {
                    Toast.makeText(this, "The picture couldn't be drawn. Try again, or share it as text.", Toast.LENGTH_SHORT).show();
                    return;
                }
                android.net.Uri uri = ai.ibiko.main.Shareable.uri(this, made);
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("image/jpeg")
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Send the price list with"));
            });
        }, "ibiko-price-list").start();
    }

    /** The customers who asked for something like this product, each with a WhatsApp message to tell them it's available. */
    private void askedFor(final Product p) {
        java.util.List<ai.ibiko.marketing.Customer> who = ai.ibiko.marketing.AskedFor.who(
                ai.ibiko.marketing.CustomerStore.of(this).all(), p.name, 8);
        if (who.isEmpty()) {
            return;
        }
        body.addView(Ui.text(this, "Customers who asked for it", 15, Ui.TEXT, true), Ui.wide(this, 18));
        for (final ai.ibiko.marketing.Customer c : who) {
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            words.addView(Ui.text(this, c.name.isEmpty() ? c.phone : c.name, 15, Ui.TEXT, false));
            String wanted = (c.product + " " + c.interest).trim();
            if (!wanted.isEmpty()) {
                words.addView(Ui.oneLine(Ui.text(this, "Wanted: " + wanted, 12, Ui.SUB, false)));
            }
            line.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            boolean told = ai.ibiko.marketing.AskedFor.told(c, p.name);
            TextView tell = Ui.button(this, told ? "Tell again" : "Tell them", false);
            tell.setTag("asked_for_" + c.id);
            tell.setOnClickListener(v -> tellAvailable(c, p));
            line.addView(tell, new LinearLayout.LayoutParams(-2, -2));
            body.addView(line, Ui.wide(this, 8));
        }
    }

    /** Opens WhatsApp to the customer with the message typed in; the owner sends it. */
    private void tellAvailable(ai.ibiko.marketing.Customer c, Product p) {
        String text = ai.ibiko.marketing.AskedFor.message(c, p.name, p.price);
        String link = ai.ibiko.social.campaign.WhatsApp.link(c.phone, text);
        if (link == null) {
            Toast.makeText(this, "No WhatsApp number with a country code for this customer.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "WhatsApp couldn't be opened.", Toast.LENGTH_SHORT).show();
            return;
        }
        c.said(text, System.currentTimeMillis());
        try {
            ai.ibiko.marketing.CustomerStore.of(this).put(c);
        } catch (java.io.IOException ignored) {
            // the message still went to WhatsApp
        }
    }
}
