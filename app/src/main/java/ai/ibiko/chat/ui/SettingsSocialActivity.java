package ai.ibiko.chat.ui;

import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Settings › Social media and campaigns: the accounts, the campaigns and their library, how posts go out (official
 * APIs or the web page), and how the charts look. Its own screen and layout (activity_settings_social.xml).
 */
public class SettingsSocialActivity extends SettingsActivity {
    @Override
    protected int layoutRes() {
        return ai.ibiko.R.layout.activity_settings_social;
    }

    @Override
    protected String sectionTitle() {
        return "Social media and campaigns";
    }

    @Override
    protected void buildSection() {
        LinearLayout g = group("Social media and campaigns", "Accounts, campaigns, posts and their results");
        g.addView(link("Social accounts", "Sign in to Facebook, X, Instagram, Reddit, Telegram; limits used today",
                SocialActivity.class), Ui.wide(this, 4));
        g.addView(link("Campaigns", "Every campaign, its posts, calendar and leads", CampaignsActivity.class), Ui.wide(this, 10));
        g.addView(link("Today", "What goes out today, and late posts", TodayActivity.class), Ui.wide(this, 10));
        g.addView(link("Products", "What the business sells, with photos and prices", CatalogActivity.class), Ui.wide(this, 10));
        g.addView(action("Media library", "Every picture and video across campaigns", () ->
                startActivity(LibraryActivity.intent(this, LibraryActivity.MEDIA))), Ui.wide(this, 10));
        g.addView(action("Post results", "Every post that went out, best first, with its link", () ->
                startActivity(LibraryActivity.intent(this, LibraryActivity.RESULTS))), Ui.wide(this, 10));
        LinearLayout look = group("Charts", "How campaign numbers are drawn");
        look.addView(toggle("Curved lines", "Off: stacked bars. Each chart can also switch with its own button.",
                CampaignChart.CURVES, false, null));
        LinearLayout run = group("Posting", "How campaign posts go out");
        run.addView(toggle("Post reliably in the background", "Ibiko draws the network's page in an invisible window"
                + " that lets your touches through, so posts go out while you use other apps. Needs \u201cDisplay over other apps\u201d.",
                ai.ibiko.social.campaign.CampaignRunner.OPEN_TO_POST, false, on -> {
                    if (on && !android.provider.Settings.canDrawOverlays(this)) {
                        try {
                            startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:" + getPackageName())));
                        } catch (RuntimeException ignored) {
                            // no such screen on this phone
                        }
                    }
                }));
        officialApis();
    }

    /**
     * Settings › Post through official APIs: the owner's own Facebook Page token and X token, so campaigns post the
     * way Buffer and Meta Business Suite do. Tokens are sealed with the phone's Keystore and never shown again.
     */
    private void officialApis() {
        LinearLayout g = group("Post through official APIs", "Most reliable: posts go out without opening the site,"
                + " and each post's exact link is saved");
        g.addView(Ui.text(this, "Facebook posts only to a Page, not a personal profile. 1) At business.facebook.com make a business"
                + " portfolio and add your Page to it. 2) In Meta for Developers make an app (choose that portfolio), add Pages API, then get a Page"
                + " access token with pages_manage_posts and pages_read_engagement (Graph API Explorer, then exchange it"
                + " for a long-lived token). X: in the X developer portal make an app with Read and write, then an OAuth"
                + " 2.0 user token with tweet.write, users.read and media.write. Leave a token box empty to keep the one"
                + " saved.", 13, Ui.SUB, false), Ui.wide(this, 6));
        final android.widget.EditText page = Ui.field(this, "Facebook Page ID (numbers)", ai.ibiko.social.ApiPoster.page(this), false, false);
        final android.widget.EditText fb = Ui.field(this, ai.ibiko.social.ApiPoster.has(this, ai.ibiko.social.ApiPoster.FB_TOKEN)
                ? "Facebook Page token: saved \u2713" : "Facebook Page access token", "", true, false);
        final android.widget.EditText x = Ui.field(this, ai.ibiko.social.ApiPoster.has(this, ai.ibiko.social.ApiPoster.X_TOKEN)
                ? "X token: saved \u2713" : "X OAuth 2.0 user token", "", true, false);
        g.addView(page, Ui.wide(this, 8));
        g.addView(fb, Ui.wide(this, 8));
        g.addView(x, Ui.wide(this, 8));
        TextView save = Ui.button(this, "Save", true);
        save.setOnClickListener(v -> {
            String f = fb.getText().toString(), t = x.getText().toString();
            ai.ibiko.social.ApiPoster.save(this, page.getText().toString(), f.trim().isEmpty() ? null : f, t.trim().isEmpty() ? null : t);
            fb.setText("");
            x.setText("");
            android.widget.Toast.makeText(this, "Saved. Campaigns post through the APIs that have a key.",
                    android.widget.Toast.LENGTH_SHORT).show();
        });
        g.addView(save, Ui.wide(this, 10));
        TextView test = Ui.button(this, "Check the keys", false);
        test.setOnClickListener(v -> {
            test.setEnabled(false);
            test.setText("Checking\u2026");
            final android.content.Context app = getApplicationContext();
            ai.ibiko.Background.run("ibiko-api-check", () -> {
                final String said = ai.ibiko.social.ApiPoster.check(app);
                runOnUiThread(() -> {
                    test.setEnabled(true);
                    test.setText("Check the keys");
                    new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Official APIs").setMessage(said)
                            .setPositiveButton("OK", null).show();
                });
            });
        });
        g.addView(test, Ui.wide(this, 6));
        TextView clear = Ui.button(this, "Remove the saved tokens", false);
        clear.setOnClickListener(v -> {
            ai.ibiko.social.ApiPoster.save(this, page.getText().toString(), "", "");
            android.widget.Toast.makeText(this, "Removed. Campaigns post through the web pages.", android.widget.Toast.LENGTH_SHORT).show();
        });
        g.addView(clear, Ui.wide(this, 6));
    }

}
