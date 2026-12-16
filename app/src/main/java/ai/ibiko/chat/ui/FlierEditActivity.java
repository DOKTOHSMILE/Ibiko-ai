package ai.ibiko.chat.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import ai.ibiko.R;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.FlierDesign;

/**
 * Editing a flier the model designed (its Fabric.js layers): drag a part to move it, pull a corner to resize or turn
 * it, and change its words or colour, add words, bring a part to the front or take it out. Save draws the flier
 * again with the changes and keeps them with the post. Layout: res/layout/screen_flier_edit.xml.
 */
public final class FlierEditActivity extends Activity {
    public static final String EXTRA_CAMPAIGN = "campaign", EXTRA_ITEM = "item";
    /** A few colours to choose from at once; any other as #rrggbb. */
    static final String[][] COLOURS = {{"White", "#ffffff"}, {"Black", "#111111"}, {"Gold", "#f5b700"}, {"Red", "#e53935"},
            {"Green", "#2e7d32"}, {"Blue", "#1f6feb"}, {"Orange", "#fb8c00"}, {"Purple", "#7e57c2"}};

    private WebView web;
    private Campaign camp;
    private Campaign.Item item;
    private boolean saving;

    /** The edit screen for a post whose picture is a flier; null when it isn't one. */
    public static Intent of(Context c, Campaign camp, Campaign.Item it) {
        if (camp == null || it == null || FlierDesign.layersOf(it.imageHtml).isEmpty()) {
            return null;
        }
        return new Intent(c, FlierEditActivity.class).putExtra(EXTRA_CAMPAIGN, camp.id).putExtra(EXTRA_ITEM, it.id);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Screen s = Screen.of(this, R.layout.screen_flier_edit);
        setContentView(s.root);
        Ui.fitInsets(s.root);
        camp = CampaignRunner.store(this).get(getIntent().getStringExtra(EXTRA_CAMPAIGN));
        String itemId = getIntent().getStringExtra(EXTRA_ITEM);
        if (camp != null) {
            for (Campaign.Item it : camp.items) {
                if (it.id.equals(itemId)) {
                    item = it;
                }
            }
        }
        String layers = item == null ? "" : FlierDesign.layersOf(item.imageHtml);
        if (layers.isEmpty()) {
            Toast.makeText(this, "This picture's design can't be edited here.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Ui.look(s.find(R.id.flier_hint), 13, Ui.SUB, false);
        TextView save = s.find(R.id.flier_save);
        Ui.buttonLook(save, true);
        save.setOnClickListener(v -> save());
        LinearLayout tools = s.find(R.id.flier_tools);
        tool(tools, "Edit text", this::editText);
        tool(tools, "Add text", this::addText);
        tool(tools, "Colour", this::colour);
        tool(tools, "Bring to front", () -> web.evaluateJavascript("window.__front&&window.__front()", null));
        tool(tools, "Remove", () -> web.evaluateJavascript("window.__remove&&window.__remove()", null));

        web = s.find(R.id.flier_web);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true); // the whole flier fits the screen's width
        ws.setSupportZoom(false);
        final Context app = getApplicationContext();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest r) {
                WebResourceResponse lib = ai.ibiko.social.campaign.CampaignImage.bundled(app, r);
                if (lib != null) {
                    return lib;
                }
                String scheme = r.getUrl().getScheme();
                if ("data".equals(scheme) || HtmlViewActivity.libraryRequest(r)) {
                    return null; // the photos (inlined) and the design's Google Fonts
                }
                return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", null, new java.io.ByteArrayInputStream(new byte[0]));
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest r) {
                return true;
            }
        });
        int[] wh = FlierDesign.sizeOf(item.imageHtml);
        String page = FlierDesign.page(layers, wh == null ? 1080 : wh[0], wh == null ? 1080 : wh[1], FlierDesign.photosOf(item.imageHtml), true);
        final String shown = CampaignRunner.forDrawing(this, camp, page);
        web.loadDataWithBaseURL("https://ibiko.local/", shown, "text/html", "utf-8", null);
    }

    private void tool(LinearLayout row, String label, Runnable does) {
        TextView b = Ui.button(this, label, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(Ui.dp(this, 8));
        b.setOnClickListener(v -> does.run());
        row.addView(b, lp);
    }

    private void editText() {
        web.evaluateJavascript("window.__text?window.__text():null", v -> {
            String now = decode(v);
            if (now == null) {
                Toast.makeText(this, "Tap some words on the design first.", Toast.LENGTH_SHORT).show();
                return;
            }
            final EditText field = Ui.field(this, "The words", now, false, true);
            new AlertDialog.Builder(this).setTitle("Edit text").setView(field)
                    .setPositiveButton("Done", (d, w) -> web.evaluateJavascript("window.__setText(" + quote(field.getText().toString()) + ")", null))
                    .setNegativeButton("Cancel", null).show();
        });
    }

    private void addText() {
        final EditText field = Ui.field(this, "The words to add", "", false, true);
        new AlertDialog.Builder(this).setTitle("Add text").setView(field)
                .setPositiveButton("Add", (d, w) -> {
                    String t = field.getText().toString().trim();
                    if (!t.isEmpty()) {
                        web.evaluateJavascript("window.__addText(" + quote(t) + ")", null);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void colour() {
        String[] names = new String[COLOURS.length + 1];
        for (int i = 0; i < COLOURS.length; i++) {
            names[i] = COLOURS[i][0];
        }
        names[COLOURS.length] = "Another colour (#rrggbb)";
        new AlertDialog.Builder(this).setTitle("Colour of the part chosen").setItems(names, (d, which) -> {
            if (which < COLOURS.length) {
                web.evaluateJavascript("window.__colour(" + quote(COLOURS[which][1]) + ")", null);
                return;
            }
            final EditText field = Ui.field(this, "#rrggbb", "#", false, false);
            new AlertDialog.Builder(this).setTitle("Another colour").setView(field)
                    .setPositiveButton("Use it", (d2, w) -> {
                        String c = field.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
                        if (c.matches("#[0-9a-f]{6}")) {
                            web.evaluateJavascript("window.__colour(" + quote(c) + ")", null);
                        } else {
                            Toast.makeText(this, "Write a colour like #1f6feb.", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Cancel", null).show();
        }).show();
    }

    /** Keeps the edited layers with the post and draws the flier again, off the main thread. */
    private void save() {
        if (saving) {
            return;
        }
        web.evaluateJavascript("window.__save?window.__save():''", v -> {
            String layers = FlierDesign.layers(decode(v));
            if (layers.isEmpty()) {
                Toast.makeText(this, "The design hasn't finished opening yet.", Toast.LENGTH_SHORT).show();
                return;
            }
            saving = true;
            Toast.makeText(this, "Saving the design…", Toast.LENGTH_SHORT).show();
            final int[] wh = FlierDesign.sizeOf(item.imageHtml);
            final String page = FlierDesign.page(layers, wh == null ? 1080 : wh[0], wh == null ? 1080 : wh[1], FlierDesign.photosOf(item.imageHtml), false);
            final Context app = getApplicationContext();
            ai.ibiko.Background.job(() -> {
                java.io.File made = CampaignRunner.redraw(app, camp, item, page);
                runOnUiThread(() -> {
                    saving = false;
                    if (made == null) {
                        Toast.makeText(this, "The design couldn't be drawn. Try again.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    setResult(RESULT_OK);
                    finish();
                });
            });
        });
    }

    /** A value evaluateJavascript gave back (a JSON string, or null) as text. */
    static String decode(String v) {
        if (v == null || "null".equals(v)) {
            return null;
        }
        Object o = ai.ibiko.brain.MiniJson.parse(v);
        return o instanceof String ? (String) o : null;
    }

    /** Text as a JavaScript string literal. */
    static String quote(String s) {
        return ai.ibiko.brain.MiniJson.write(s).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029").replace("</", "<\\/");
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }
}
