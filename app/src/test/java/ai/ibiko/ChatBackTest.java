package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** The chat is the main screen. Back leaves it there; it does not open the campaign Home over it. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w320dp-h640dp-xhdpi")
public class ChatBackTest {
    @Test
    @SuppressWarnings("deprecation")
    public void backFromTheChatStaysOnTheChat() throws Exception {
        Campaign camp = new Campaign();
        camp.id = "c1";
        camp.name = "Bags week";
        CampaignRunner.store(RuntimeEnvironment.getApplication()).put(camp);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible().get();
        while (Shadows.shadowOf(a).getNextStartedActivity() != null) {
            // what start-up opened
        }
        a.onBackPressed();
        assertEquals("Back does not open the campaign Home", null, Shadows.shadowOf(a).getNextStartedActivity());
        assertFalse(a.isFinishing());
    }
}
