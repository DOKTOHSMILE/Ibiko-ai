package ai.ibiko.chat.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;

import ai.ibiko.marketing.Deal;
import ai.ibiko.marketing.DealStore;
import ai.ibiko.marketing.PriceSites;

/**
 * A marketplace's search for the deal's product, browsed as anyone would. On a listing worth keeping, "Add this
 * listing" reads its title, price, seller and condition into the deal, on the phone only.
 */
public class SourceBrowserActivity extends AppCompatActivity {
    static final String DEAL = "deal", SITE = "site";

    private WebView web;
    private String dealId;

    static Intent intent(Context c, String dealId, String site) {
        return new Intent(c, SourceBrowserActivity.class).putExtra(DEAL, dealId).putExtra(SITE, site);
    }

    @Override
    @SuppressLint("SetJavaScriptEnabled") // the marketplaces need it to show their listings
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        dealId = getIntent().getStringExtra(DEAL);
        String site = getIntent().getStringExtra(SITE);
        Deal d = DealStore.of(this).get(dealId == null ? "" : dealId);
        if (d == null || site == null) {
            finish();
            return;
        }
        // the frame (title, Add this listing, the page) is res/layout/screen_source_browser.xml
        Screen s = Screen.of(this, ai.ibiko.R.layout.screen_source_browser);
        LinearLayout root = s.column();
        Ui.oneLine(Ui.look(s.title, 17, Ui.TEXT, true)).setText(site);
        TextView add = s.button(ai.ibiko.R.id.source_add, true);
        add.setOnClickListener(v -> add());
        web = s.find(ai.ibiko.R.id.source_web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        setContentView(root);
        Ui.fitInsets(root);
        String url = PriceSites.search(site, d.product);
        if (url != null) {
            web.loadUrl(url);
        }
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (web.canGoBack()) {
                    web.goBack(); // back through the site's pages first
                } else {
                    finish();
                }
            }
        });
    }

    /** Reads the open listing into the deal. */
    private void add() {
        web.evaluateJavascript(PriceSites.READER, json -> {
            Deal.Offer f = PriceSites.read(json);
            if (f == null) {
                Toast.makeText(this, "No price on this page. Open one listing, then add it.", Toast.LENGTH_LONG).show();
                return;
            }
            f.at = System.currentTimeMillis();
            String said = added(this, dealId, f);
            Toast.makeText(this, said, Toast.LENGTH_SHORT).show();
        });
    }

    /** Adds a listing to a deal (the same page added twice is kept once, with its newest price). */
    static String added(Context c, String dealId, Deal.Offer f) {
        DealStore store = DealStore.of(c);
        Deal d = store.get(dealId);
        if (d == null) {
            return "The deal is gone.";
        }
        d.offers.removeIf(o -> !o.url.isEmpty() && o.url.equals(f.url));
        d.offers.add(f);
        d.lastAt = System.currentTimeMillis();
        try {
            store.put(d);
        } catch (IOException e) {
            return "The listing couldn't be saved.";
        }
        return "Added " + Deal.naira(f.price) + (f.site.isEmpty() ? "" : " from " + f.site);
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }
}
