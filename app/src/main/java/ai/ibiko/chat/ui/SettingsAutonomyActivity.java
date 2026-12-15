package ai.ibiko.chat.ui;

import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;

import ai.ibiko.marketing.AgentCore;
import ai.ibiko.marketing.MarketingTools;
import ai.ibiko.marketing.Tool;

/**
 * Settings › Autopilot: the four autonomy controls on one page. They are the level with the spending limits (per day,
 * per campaign and per month), the action permissions (tools that may run without asking), the approval policy
 * (what always needs a tap), and the emergency stop's state.
 */
public class SettingsAutonomyActivity extends SettingsActivity {
    static final String[][] LEVELS = {
            {AgentCore.Autonomy.ASK_ALL.name(), "Ask for everything", "Ibiko only reads; every draft, post and payment waits for you."},
            {AgentCore.Autonomy.ASK_OUTWARD.name(), "Auto-draft, ask to post", "Ibiko drafts alone; posting and spending wait for you."},
            {AgentCore.Autonomy.AUTO.name(), "Autopilot within a budget", "Ibiko runs approved work alone, inside the limits below."},
    };

    @Override
    protected int layoutRes() {
        return ai.ibiko.R.layout.activity_settings_about;
    }

    @Override
    protected String sectionTitle() {
        return "Autopilot";
    }

    @Override
    protected void buildSection() {
        prefs = getSharedPreferences(MarketingTools.PREFS, MODE_PRIVATE); // this page's settings are the agent's own

        LinearLayout level = group("How much Ibiko does alone", null);
        level.addView(Ui.text(this, "1. LEVEL AND SPENDING LIMITS", 12, Ui.SUB, true));
        RadioGroup g = new RadioGroup(this);
        String now = prefs.getString(MarketingTools.AUTONOMY, AgentCore.Autonomy.ASK_OUTWARD.name());
        for (final String[] l : LEVELS) {
            RadioButton b = new RadioButton(this);
            b.setText(l[1] + "\n" + l[2]);
            b.setTextColor(Ui.TEXT);
            b.setTag("level_" + l[0].toLowerCase(java.util.Locale.ROOT));
            b.setId(android.view.View.generateViewId());
            b.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            g.addView(b);
            if (l[0].equals(now)) {
                b.setChecked(true);
            }
            b.setOnCheckedChangeListener((v, on) -> {
                if (on) {
                    prefs.edit().putString(MarketingTools.AUTONOMY, l[0]).apply();
                }
            });
        }
        level.addView(g, Ui.wide(this, 6));
        level.addView(cap("Most per day (₦)", MarketingTools.DAY_CAP), Ui.wide(this, 8));
        level.addView(cap("Most per campaign (₦)", MarketingTools.CAMPAIGN_CAP), Ui.wide(this, 8));
        level.addView(cap("Most per month (₦)", MarketingTools.MONTH_CAP), Ui.wide(this, 8));
        level.addView(Ui.text(this, "0 means Ibiko never spends without asking.", 12, Ui.SUB, false), Ui.wide(this, 4));

        LinearLayout perms = group("Action permissions", null);
        perms.addView(Ui.text(this, "2. MAY RUN WITHOUT ASKING", 12, Ui.SUB, true));
        for (final Tool t : MarketingTools.registry(this).all()) {
            if (t.permission() == Tool.Permission.READ) {
                continue; // reading always runs
            }
            perms.addView(freeToggle(t), Ui.wide(this, 2));
        }

        LinearLayout policy = group("Approval policy", null);
        policy.addView(Ui.text(this, "3. ALWAYS NEEDS YOUR TAP", 12, Ui.SUB, true));
        policy.addView(toggle("Spending money", "Even on Autopilot and within the limits", MarketingTools.ASK_SPEND, true, null));
        policy.addView(toggle("A first message to someone new", "Replies to people who wrote first are not included",
                MarketingTools.ASK_FIRST, true, null));
        policy.addView(toggle("Posting publicly", "Posts can be deleted, but people may see them first", MarketingTools.ASK_PUBLISH,
                false, null));

        LinearLayout stop = group("Emergency stop", null);
        stop.addView(Ui.text(this, "4. EMERGENCY STOP", 12, Ui.SUB, true));
        boolean stopped = getSharedPreferences(HomeActivity.PREFS, MODE_PRIVATE).contains(HomeActivity.STOPPED);
        TextView state = Ui.text(this, stopped ? "Stopped: nothing runs on its own until you resume on Home."
                : "Running. \"Stop everything\" on Home pauses every scheduled and automatic action at once.", 14,
                stopped ? Ui.CORAL : Ui.TEXT, stopped);
        state.setTag("autonomy_stop_state");
        stop.addView(state, Ui.wide(this, 6));
        stop.addView(link("Open Home", "Where the Stop everything button is", HomeActivity.class), Ui.wide(this, 6));
    }

    private android.view.View cap(String label, final String key) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.addView(Ui.text(this, label, 15, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        final EditText f = Ui.field(this, "0", prefs.getLong(key, 0) > 0 ? String.valueOf(prefs.getLong(key, 0)) : "", false, false);
        f.setInputType(InputType.TYPE_CLASS_NUMBER);
        f.setTag("cap_" + key);
        f.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(android.text.Editable s) {
                String d = s.toString().replaceAll("\\D", "");
                prefs.edit().putLong(key, d.isEmpty() || d.length() > 12 ? 0 : Long.parseLong(d)).apply();
            }
        });
        row.addView(f, new LinearLayout.LayoutParams(Ui.dp(this, 140), -2));
        return row;
    }

    /** "Record sale: makes a draft", not the tool's code name ("record_sale (draft)"). */
    static String label(Tool t) {
        String n = t.name().replace('_', ' ');
        n = n.isEmpty() ? n : Character.toUpperCase(n.charAt(0)) + n.substring(1);
        switch (t.permission()) {
            case READ: return n + ": only reads";
            case DRAFT: return n + ": makes a draft";
            case PUBLISH: return n + ": posts publicly";
            default: return n + ": spends money";
        }
    }

    private android.view.View freeToggle(final Tool t) {
        android.widget.CheckBox box = new android.widget.CheckBox(this);
        box.setText(label(t));
        box.setTextColor(Ui.TEXT);
        box.setTag("free_" + t.name());
        box.setChecked(prefs.getStringSet(MarketingTools.FREE, new HashSet<String>()).contains(t.name()));
        box.setOnCheckedChangeListener((v, on) -> {
            Set<String> s = new HashSet<String>(prefs.getStringSet(MarketingTools.FREE, new HashSet<String>()));
            if (on) {
                s.add(t.name());
            } else {
                s.remove(t.name());
            }
            prefs.edit().putStringSet(MarketingTools.FREE, s).apply();
        });
        return box;
    }
}
