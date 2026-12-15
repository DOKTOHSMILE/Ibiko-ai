package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import ai.ibiko.chat.ui.HomeActivity;
import ai.ibiko.chat.ui.TabBar;
import ai.ibiko.chat.ui.TabsActivity;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** Once Home is the app's main screen, Back in the chat returns to Home instead of leaving Ibiko. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w320dp-h640dp-xhdpi")
public class ChatBackTest {
    @Test
    @SuppressWarnings("deprecation")
    public void backFromTheChatOpensHome() throws Exception {
        Campaign camp = new Campaign();
        camp.id = "c1";
        camp.name = "Bags week";
        CampaignRunner.store(RuntimeEnvironment.getApplication()).put(camp);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible().get();
        while (Shadows.shadowOf(a).getNextStartedActivity() != null) {
            // what start-up opened
        }
        a.onBackPressed();
        Intent home = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull("Back opened a screen", home);
        assertEquals(HomeActivity.class.getName(), home.getComponent().getClassName());
        assertEquals(TabBar.HOME, home.getStringExtra(TabsActivity.EXTRA_TAB));
        assertFalse(a.isFinishing());
    }
}
