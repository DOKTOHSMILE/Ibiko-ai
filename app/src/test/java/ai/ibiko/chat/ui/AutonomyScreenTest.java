package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ai.ibiko.marketing.AgentCore;
import ai.ibiko.marketing.MarketingTools;

/** Settings › Autopilot: the four controls are on one page and the agent follows what is set there. */
@RunWith(RobolectricTestRunner.class)
public class AutonomyScreenTest {
    @Test
    public void theControlsSetTheAgent() {
        Context c = RuntimeEnvironment.getApplication();
        AgentCore before = MarketingTools.core(c);
        assertEquals(AgentCore.Autonomy.ASK_OUTWARD, before.autonomy);
        assertTrue("spending asks by default", before.askSpend);
        assertFalse(before.stopped);

        SettingsAutonomyActivity a = Robolectric.buildActivity(SettingsAutonomyActivity.class).create().start().resume().visible().get();
        View root = a.getWindow().getDecorView();
        ((RadioButton) root.findViewWithTag("level_auto")).setChecked(true);
        ((EditText) root.findViewWithTag("cap_" + MarketingTools.DAY_CAP)).setText("5000");
        ((EditText) root.findViewWithTag("cap_" + MarketingTools.CAMPAIGN_CAP)).setText("₦20,000");
        CheckBox draft = root.findViewWithTag("free_post");
        assertNotNull(draft);
        org.junit.Assert.assertEquals("a plain label, not the tool's code name", "Post: posts publicly", draft.getText().toString());
        draft.setChecked(true);
        assertNotNull(root.findViewWithTag("autonomy_stop_state"));

        c.getSharedPreferences(HomeActivity.PREFS, Context.MODE_PRIVATE).edit()
                .putStringSet(HomeActivity.STOPPED, new java.util.HashSet<String>()).apply();
        AgentCore after = MarketingTools.core(c);
        assertEquals(AgentCore.Autonomy.AUTO, after.autonomy);
        assertEquals(5000, after.dayCap);
        assertEquals(20000, after.campaignCap);
        assertTrue(after.free.contains("post"));
        assertTrue("Home's stop holds the agent", after.stopped);
    }
}
