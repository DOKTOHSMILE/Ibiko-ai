package ai.ibiko.chat.ui;

import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Settings › Social media and campaigns: the accounts, the campaigns and their library, how posts go out (official
 * APIs or the web page), and how the charts look. Its own screen and layout (activity_settings_social.xml).
 */
public class SettingsSocialActivity extends SettingsActivity {
    /** The photo picked for the test post, then posted (registered before the screen starts, as Android requires). */
    private final androidx.activity.result.ActivityResultLauncher<String> pickTestPhoto =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.GetContent(), this::testPost);
    private TextView testLine;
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
        g.addView(link("Your business", "Name, what you sell, who buys, WhatsApp, city, goal and budget",
                BusinessSetupActivity.class), Ui.wide(this, 10));
        g.addView(action("Home", "Your goal and sales, what needs a tap, today's posts; Sold, reply drafts, stop everything",
                () -> startActivity(TabBar.intent(this, TabBar.HOME))), Ui.wide(this, 10));
        g.addView(toggle("Open Ibiko on Home", "Once a business is set up, Ibiko opens on Home; the chat is one tap away",
                HomeActivity.FIRST, true, null), Ui.wide(this, 4));
        g.addView(toggle("Show advanced tools in the menu", "Workspace and the Ibiko network in the chat menu; they are always in Settings \u203a Advanced",
                Advanced.SHOW, false, null), Ui.wide(this, 4));
        g.addView(link("Autopilot", "How much Ibiko does alone: spending limits, permissions, what always needs your tap",
                SettingsAutonomyActivity.class), Ui.wide(this, 10));
        g.addView(link("Payments", "Bring in Paystack payments: customers marked paid and sales counted", PaymentsActivity.class),
                Ui.wide(this, 10));
        g.addView(link("Your plan", "The strategy for your goal, and what Ibiko knows about your market", PlanActivity.class), Ui.wide(this, 10));
        g.addView(link("Today", "What goes out today, and late posts", TodayActivity.class), Ui.wide(this, 10));
        g.addView(link("Products", "What the business sells, with photos and prices", CatalogActivity.class), Ui.wide(this, 10));
        g.addView(action("Media library", "Every picture and video across campaigns", () ->
                startActivity(LibraryActivity.intent(this, LibraryActivity.MEDIA))), Ui.wide(this, 10));
        g.addView(action("Post results", "Every post that went out, best first, with its link", () ->
                startActivity(TabBar.intent(this, TabBar.RESULTS))), Ui.wide(this, 10));
        g.addView(action("On-time report", "Of the posts due in the last 14 days: how many went out, failed or waited,"
                + " and how late. For the tester trial; share it with whoever runs it", () -> {
            final android.content.Context app = getApplicationContext();
            ai.ibiko.Background.run("ibiko-on-time", () -> {
                long now = System.currentTimeMillis();
                final String said = ai.ibiko.social.campaign.OnTime.of(ai.ibiko.social.campaign.CampaignRunner.store(app).all(),
                        now - 14L * 24 * 3600_000L, now).words(14);
                runOnUiThread(() -> new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("On-time report").setMessage(said)
                        .setPositiveButton("Share", (d, w) -> {
                            try {
                                startActivity(android.content.Intent.createChooser(new android.content.Intent(android.content.Intent.ACTION_SEND)
                                        .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "Ibiko on-time report\n" + said), "Share"));
                            } catch (RuntimeException ignored) {
                                // no app to share with
                            }
                        }).setNegativeButton("Close", null).show());
            });
        }), Ui.wide(this, 10));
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
                + " access token with pages_manage_posts and pages_read_engagement (Graph API Explorer). Add the app's App ID and App"
                + " secret (App settings › Basic) once: Ibiko then turns the key into a Page token that doesn't run out;"
                + " without them a Graph API Explorer key stops working after about an hour. A personal token for an account that manages the Page also works: Ibiko"
                + " swaps it for the Page's own token. Instagram: link the Instagram professional account to the Page; the Page key posts there too. Threads: in the same app add the Threads use case (threads_basic, threads_content_publish) and generate a token in its User Token Generator. X: in the X developer portal make an app with Read and write, then an OAuth"
                + " 2.0 user token with tweet.write, users.read and media.write. Leave a token box empty to keep the one"
                + " saved.", 13, Ui.SUB, false), Ui.wide(this, 6));
        final android.widget.EditText page = Ui.field(this, "Facebook Page ID (numbers)", ai.ibiko.social.ApiPoster.page(this), false, false);
        final android.widget.EditText fb = Ui.field(this, ai.ibiko.social.ApiPoster.has(this, ai.ibiko.social.ApiPoster.FB_TOKEN)
                ? "Facebook Page token: saved" : "Facebook Page access token", "", true, false);
        final android.widget.EditText th = Ui.field(this, ai.ibiko.social.ApiPoster.has(this, ai.ibiko.social.ApiPoster.THREADS_TOKEN)
                ? "Threads token: saved" : "Threads access token (Meta app, Threads use case)", "", true, false);
        final android.widget.EditText x = Ui.field(this, ai.ibiko.social.ApiPoster.has(this, ai.ibiko.social.ApiPoster.X_TOKEN)
                ? "X token: saved" : "X OAuth 2.0 user token", "", true, false);
        final android.widget.EditText appId = Ui.field(this, "Meta App ID (so the key doesn't run out)",
                ai.ibiko.social.ApiPoster.app(this), false, false);
        appId.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        final android.widget.EditText appSecret = Ui.field(this, ai.ibiko.social.ApiPoster.has(this, ai.ibiko.social.ApiPoster.FB_SECRET)
                ? "Meta App secret: saved" : "Meta App secret", "", true, false);
        g.addView(page, Ui.wide(this, 8));
        g.addView(appId, Ui.wide(this, 8));
        g.addView(appSecret, Ui.wide(this, 8));
        g.addView(fb, Ui.wide(this, 8));
        g.addView(th, Ui.wide(this, 8));
        g.addView(x, Ui.wide(this, 8));
        TextView save = Ui.button(this, "Save", true);
        save.setOnClickListener(v -> {
            String f = fb.getText().toString(), t = x.getText().toString();
            String s = appSecret.getText().toString();
            ai.ibiko.social.ApiPoster.saveApp(this, appId.getText().toString(), s.trim().isEmpty() ? null : s);
            ai.ibiko.social.ApiPoster.save(this, page.getText().toString(), f.trim().isEmpty() ? null : f, t.trim().isEmpty() ? null : t);
            String tt = th.getText().toString();
            ai.ibiko.social.ApiPoster.saveThreads(this, tt.trim().isEmpty() ? null : tt);
            th.setText("");
            fb.setText("");
            x.setText("");
            appSecret.setText("");
            final android.content.Context app = getApplicationContext();
            ai.ibiko.Background.run("ibiko-fb-prepare", () -> ai.ibiko.social.ApiPoster.prepare(app)); // while the new key still works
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
            ai.ibiko.social.ApiPoster.saveThreads(this, "");
            android.widget.Toast.makeText(this, "Removed. Campaigns post through the web pages.", android.widget.Toast.LENGTH_SHORT).show();
        });
        g.addView(clear, Ui.wide(this, 6));
        testPostGroup();
    }

    /**
     * Step 0: one real post on the owner's own Page through the API, with a photo they pick and the WhatsApp link,
     * and the post's link kept so they can open it and see it is really there.
     */
    private void testPostGroup() {
        LinearLayout g = group("Send a test post", "Proves posting works: one real post with your photo and WhatsApp link"
                + " goes to your Facebook Page through the official API, and its link is kept here");
        testLine = Ui.text(this, lastTest(), 13, Ui.SUB, false);
        g.addView(testLine, Ui.wide(this, 6));
        TextView send = Ui.button(this, "Pick a photo and post it", true);
        send.setOnClickListener(v -> {
            if (!ai.ibiko.social.ApiPoster.ready(this, ai.ibiko.social.Platform.FACEBOOK)) {
                android.widget.Toast.makeText(this, "Save your Facebook Page ID and Page token above first.",
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            pickTestPhoto.launch("image/*");
        });
        g.addView(send, Ui.wide(this, 8));
        TextView open = Ui.button(this, "Open the test post", false);
        open.setOnClickListener(v -> {
            String url = getSharedPreferences(ai.ibiko.social.campaign.TestPost.PREFS, MODE_PRIVATE)
                    .getString(ai.ibiko.social.campaign.TestPost.URL, "");
            if (url.isEmpty()) {
                android.widget.Toast.makeText(this, "No test post yet.", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
            } catch (RuntimeException e) {
                android.widget.Toast.makeText(this, url, android.widget.Toast.LENGTH_LONG).show();
            }
        });
        g.addView(open, Ui.wide(this, 6));
    }

    private String lastTest() {
        android.content.SharedPreferences p = getSharedPreferences(ai.ibiko.social.campaign.TestPost.PREFS, MODE_PRIVATE);
        String url = p.getString(ai.ibiko.social.campaign.TestPost.URL, ""), said = p.getString(ai.ibiko.social.campaign.TestPost.SAID, "");
        long at = p.getLong(ai.ibiko.social.campaign.TestPost.AT, 0);
        if (at == 0) {
            return "No test post sent yet.";
        }
        String when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                .format(new java.util.Date(at));
        return url.isEmpty() ? "Last try, " + when + ": not posted. " + said : "Posted " + when + ": " + url;
    }

    private void testPost(android.net.Uri photo) {
        if (photo == null) {
            return;
        }
        String business = "", whatsapp = "";
        ai.ibiko.social.campaign.Brand b = ai.ibiko.social.campaign.CampaignRunner.brands(this).current();
        if (b != null) {
            business = b.name;
            whatsapp = b.whatsapp;
        }
        final android.widget.EditText number = Ui.field(this, "WhatsApp number, e.g. +234 803 123 4567", whatsapp, false, false);
        final String name = business;
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Post this photo to your Page?")
                .setMessage("It goes out now on your Facebook Page, with a WhatsApp link to this number. You can delete it on Facebook afterwards.")
                .setView(number)
                .setPositiveButton("Post", (d, w) -> {
                    final String words = ai.ibiko.social.campaign.TestPost.caption(name, number.getText().toString());
                    testLine.setText("Posting…");
                    final android.content.Context app = getApplicationContext();
                    ai.ibiko.Background.run("ibiko-test-post", () -> {
                        java.io.File f = new java.io.File(app.getCacheDir(), "test-post.jpg");
                        ai.ibiko.social.ApiPoster.Sent s;
                        try (java.io.InputStream in = app.getContentResolver().openInputStream(photo)) {
                            if (in == null) {
                                throw new java.io.IOException("photo not readable");
                            }
                            java.nio.file.Files.copy(in, f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            s = ai.ibiko.social.ApiPoster.post(app, ai.ibiko.social.Platform.FACEBOOK, words, f);
                        } catch (java.io.IOException | RuntimeException e) {
                            s = null;
                        }
                        final ai.ibiko.social.ApiPoster.Sent sent = s;
                        app.getSharedPreferences(ai.ibiko.social.campaign.TestPost.PREFS, MODE_PRIVATE).edit()
                                .putString(ai.ibiko.social.campaign.TestPost.URL, sent != null && sent.ok ? sent.url : "")
                                .putString(ai.ibiko.social.campaign.TestPost.SAID, sent == null ? "The photo couldn't be read."
                                        : sent.ok ? "" : sent.why + " " + ai.ibiko.social.campaign.Fix.hint(sent.why))
                                .putLong(ai.ibiko.social.campaign.TestPost.AT, System.currentTimeMillis()).apply();
                        f.delete();
                        runOnUiThread(() -> {
                            testLine.setText(lastTest());
                            android.widget.Toast.makeText(this, sent != null && sent.ok ? "Posted. Tap Open the test post to see it."
                                    : "Not posted; the reason is shown under Send a test post.", android.widget.Toast.LENGTH_LONG).show();
                        });
                    });
                })
                .setNegativeButton("Cancel", null).show();
    }

}
