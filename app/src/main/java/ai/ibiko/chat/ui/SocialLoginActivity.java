package ai.ibiko.chat.ui;

import android.os.Bundle;
import android.view.Gravity;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;

/**
 * Signing in to a social network on the site itself, inside the app: the password goes only to the site. When the
 * site says the account is signed in, the user names it and its sign-in is kept, encrypted, on this phone. Adding a
 * second account on a network keeps the first one's sign-in aside and starts from a signed-out page.
 */
public final class SocialLoginActivity extends AppCompatActivity {
    public static final String EXTRA_PLATFORM = "platform";
    private WebView web;
    private Platform platform;
    private SocialAccounts.Account before;
    private boolean saved;
    /** "Not yet" was tapped: the page's own sign-in no longer asks again on every page; Done does. */
    private boolean declined;
    private android.widget.ProgressBar loading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        platform = Platform.valueOf(getIntent().getStringExtra(EXTRA_PLATFORM));
        SocialAccounts accounts = SocialWeb.accounts(this);
        before = accounts.inUse(platform);
        if (before != null && SocialWeb.signedInNow(platform)) {
            SocialWeb.keep(this, before); // kept aside: this page starts signed out, for the new account
        }
        SocialWeb.clear(platform);

        // the frame (title, Done, the note, the loading bar, the page) is res/layout/screen_social_login.xml
        Screen sc = Screen.of(this, ai.ibiko.R.layout.screen_social_login);
        LinearLayout page = sc.column();
        Ui.look(sc.title, 18, Ui.TEXT, true).setText("Sign in to " + platform.shown);
        TextView done = sc.text(ai.ibiko.R.id.login_done, 16, Ui.ACCENT, true);
        Ui.press(done);
        done.setOnClickListener(v -> {
            declined = false; // Done is the person asking: the name is asked for now
            if (platform == Platform.TELEGRAM) {
                checkTelegram(true);
            } else if (SocialWeb.signedInNow(platform)) {
                name();
            } else {
                android.widget.Toast.makeText(this, "Not signed in yet. Sign in on the page first.", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        TextView note = sc.text(ai.ibiko.R.id.login_note, 12, Ui.SUB, false);
        note.setText(platform == Platform.TELEGRAM
                ? "Sign in on Telegram's own page: scan the QR code with Telegram on another device (Settings › Devices › Link"
                + " Desktop Device), or use your number and the code Telegram sends. Ibiko reads your chats only when you"
                + " ask, and never sends a message without your yes."
                : "Your password goes only to " + platform.shown + ". Ibiko keeps the sign-in on this device,"
                + " encrypted, and uses it within safe limits. Sign in with your username or email and password; “Continue"
                + " with Google” doesn't work inside apps.");
        // the site takes a few seconds: a thin bar says it is loading instead of a blank page
        loading = sc.find(ai.ibiko.R.id.login_loading);
        loading.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        web = sc.find(ai.ibiko.R.id.login_web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setUserAgentString(SocialWeb.userAgent(this));
        android.webkit.CookieManager.getInstance().setAcceptCookie(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                return !"https".equals(scheme); // no app links, no plain http
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!saved && !declined && SocialWeb.signedInNow(platform)) {
                    name(); // after "Not yet" it waited for Done; it used to pop up again on every page
                }
            }
        });
        web.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int progress) {
                if (loading != null) {
                    loading.setProgress(progress);
                    loading.setVisibility(progress >= 100 ? android.view.View.INVISIBLE : android.view.View.VISIBLE);
                }
            }
        });

        setContentView(page);
        Ui.fitInsets(page);
        web.loadUrl(platform.login);
        if (platform == Platform.TELEGRAM) {
            web.postDelayed(telegramWatch, 3000); // Telegram signs in inside its page (a QR scan): watched, not a page load
        }
    }

    /** While Telegram's page is open: every few seconds, whether it is signed in now. */
    private final Runnable telegramWatch = new Runnable() {
        @Override
        public void run() {
            if (saved || isFinishing() || web == null) {
                return;
            }
            checkTelegram(false);
            web.postDelayed(this, 2500);
        }
    };

    private void checkTelegram(final boolean asked) {
        if (web == null) {
            return;
        }
        web.evaluateJavascript(SocialWeb.TELEGRAM_SIGNED_IN, v -> {
            boolean in = "true".equals(v);
            if (in) {
                SocialWeb.telegramSignedIn(this, true);
                name();
            } else if (asked) {
                android.widget.Toast.makeText(this, "Not signed in yet. Sign in on the page first.", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** Signed in: the user names the account (a blank name becomes "X 2"), and it is kept. */
    private void name() {
        if (saved || isFinishing()) {
            return;
        }
        saved = true;
        final android.widget.EditText field = Ui.field(this, "A name for this account (e.g. Work)", "", false, false);
        LinearLayout box = new LinearLayout(this);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        box.addView(field, new LinearLayout.LayoutParams(-1, -2));
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Signed in to " + platform.shown)
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("Not yet", (d, w) -> {
                    saved = false; // not signed in after all: the page stays open to sign in
                    declined = true; // asked again on Done, not on every page
                    if (platform == Platform.TELEGRAM && web != null) {
                        SocialWeb.telegramSignedIn(this, false);
                        web.removeCallbacks(telegramWatch);
                        web.postDelayed(telegramWatch, 8000); // asked again only after a real sign-in
                    }
                })
                .setPositiveButton("Keep", (d, w) -> {
                    SocialAccounts.Account a = SocialWeb.accounts(this).add(platform, field.getText().toString(), System.currentTimeMillis());
                    SocialWeb.keep(this, a);
                    ai.ibiko.act.ActionLog.add(getFilesDir(), "sign-in", platform.shown + " · " + a.label, "user", "added", "");
                    finish();
                })
                .show();
    }

    /** Back steps back through the site's own pages (a password step to the username step) before it closes. */
    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.removeCallbacks(telegramWatch);
        }
        if (!saved && before != null) {
            SocialWeb.restore(this, before); // no new account: the one in use comes back
        }
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
