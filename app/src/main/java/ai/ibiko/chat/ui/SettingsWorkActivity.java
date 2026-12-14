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
