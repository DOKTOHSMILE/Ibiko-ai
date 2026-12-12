package ai.ibiko.chat.ui;

import android.widget.LinearLayout;

/** Settings \u203A About: its own screen and layout (activity_settings_about.xml), opened from the list of sections. */
public class SettingsAboutActivity extends SettingsActivity {
    @Override
    protected int layoutRes() {
        return ai.ibiko.R.layout.activity_settings_about;
    }

    @Override
    protected String sectionTitle() {
        return "About";
    }

    @Override
    protected void buildSection() {
            // ---- about
            LinearLayout about = card();
            about.addView(Ui.text(this, "Ibiko " + version(), 16, Ui.TEXT, false));
            about.addView(Ui.text(this, "Your assistant for chat, campaigns and work, with the AI models you choose or the one on this device. No Ibiko account, no ads, no tracking.", 13, Ui.SUB, false), Ui.wide(this, 4));
            body.addView(about, Ui.wide(this, 8));
            LinearLayout legal = card();
            legal.addView(action("Privacy policy", "What stays on your phone, what goes to the services you choose, and your rights",
                    () -> Legal.open(this, Legal.page(this, Legal.PRIVACY))));
            legal.addView(action("Terms of use", "Your responsibilities, AI answers, social networks, and the limits of Ibiko's liability",
                    () -> Legal.open(this, Legal.page(this, Legal.TERMS))), Ui.wide(this, 6));
            legal.addView(action("Open-source licences", "The parts Ibiko is built with",
                    () -> Legal.open(this, Legal.licences(this))), Ui.wide(this, 6));
            body.addView(legal, Ui.wide(this, 8));
    }
}
