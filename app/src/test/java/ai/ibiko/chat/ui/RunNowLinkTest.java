package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;

import android.net.Uri;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class RunNowLinkTest {
    @Test
    public void theCalendarLinkNamesItsCampaign() {
        assertEquals("c123", RunNowActivity.campaign(Uri.parse(ai.ibiko.social.campaign.CampaignCalendar.link("c123"))));
        assertEquals("", RunNowActivity.campaign(Uri.parse("ibiko://run")));
        assertEquals("", RunNowActivity.campaign(Uri.parse("https://run?campaign=x")));
        assertEquals("abc", RunNowActivity.campaign(Uri.parse("ibiko://run?campaign=a/b%20c")));
    }
}
