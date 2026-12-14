package ai.ibiko.chat.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import ai.ibiko.llm.LocalModel;
import ai.ibiko.llm.ModelHub;

/** Settings \u203A Work and actions: its own screen and layout (activity_settings_work.xml), opened from the list of sections. */
public class SettingsWorkActivity extends SettingsActivity {
    @Override
    protected int layoutRes() {
        return ai.ibiko.R.layout.activity_settings_work;
    }

    @Override
    protected String sectionTitle() {
        return "Work and actions";
    }

    @Override
    protected void buildSection() {
            LinearLayout work = group("Work and actions", "What long work says in the chat; sharing and posting");
            work.addView(toggle("Say what each step found", "During long work, a line in the chat after each step: what it looked for"
                    + " and what it found. The full summary comes at the end.", "narrate_steps", true, null));
            work.addView(toggle("Share and post without asking first", "Off (recommended): each share, post or copy is shown and waits"
                    + " for your yes.", "actions_auto", false, null), Ui.wide(this, 10));
            work.addView(link("What Ibiko remembers", "Answers you marked correct, what it knows about you, actions done", MemoryActivity.class),
                    Ui.wide(this, 10));
            keepRunning();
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

    /** Settings › Keep Ibiko running: the phone's own power saving, which can freeze posts and replies with the screen off. */
    private void keepRunning() {
        final String family = ai.ibiko.main.StayAwake.family();
        LinearLayout g = group("Keep Ibiko running", "So posts go out and WhatsApp gets answered with the screen off");
        boolean exempt = ai.ibiko.main.StayAwake.exempt(this);
        g.addView(action(exempt ? "Battery saving: Ibiko is left out \u2713" : "Leave Ibiko out of battery saving",
                exempt ? "Android won't hold Ibiko back. Your phone's own saver may still: see the steps below."
                        : "Android asks once; say Allow.", () -> open(exempt
                        ? ai.ibiko.main.StayAwake.appPage(this) : ai.ibiko.main.StayAwake.askExempt(this))));
        final Intent manager = ai.ibiko.main.StayAwake.manager(this);
        if (manager != null) {
            g.addView(action("Open " + ("transsion".equals(family) ? "Phone Master" : "the phone's power manager"),
                    "Allow Ibiko in auto-start and take it out of power saving there", () -> open(manager)), Ui.wide(this, 4));
        }
        g.addView(toggle("Post reliably in the background", "Ibiko draws the network's page in an invisible window"
                + " that lets your touches through, so posts go out while you use other apps and Ibiko never comes on"
                + " screen. Needs \u201cDisplay over other apps\u201d.",
                ai.ibiko.social.campaign.CampaignRunner.OPEN_TO_POST, false, on -> {
                    if (on && !android.provider.Settings.canDrawOverlays(this)) {
                        open(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + getPackageName())));
                    }
                }), Ui.wide(this, 4));
        g.addView(action("Ibiko's app settings", "Battery: Unrestricted; on some phones auto-start is here too",
                () -> open(ai.ibiko.main.StayAwake.appPage(this))), Ui.wide(this, 4));
        StringBuilder steps = new StringBuilder(ai.ibiko.main.StayAwake.label(family)
                + " can pause apps in the background until you open them again. To stop that:\n");
        String[] list = ai.ibiko.main.StayAwake.steps(family);
        for (int i = 0; i < list.length; i++) {
            steps.append('\n').append(i + 1).append(". ").append(list[i]);
        }
        TextView t = Ui.text(this, steps.toString(), 13, Ui.SUB, false);
        t.setTag("stay_awake_steps");
        t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 12));
        g.addView(t);
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            try {
                startActivity(ai.ibiko.main.StayAwake.appPage(this));
            } catch (RuntimeException ignored) {
                toast("That screen isn't on this phone.");
            }
        }
    }
}
