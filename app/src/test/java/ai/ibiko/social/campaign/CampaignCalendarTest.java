package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class CampaignCalendarTest {
    @Test
    public void eachEventCarriesItsWordsTheLinkAndItsCampaign() {
        Campaign c = new Campaign();
        c.id = "camp1";
        c.name = "Shoes";
        Campaign.Item it = new Campaign.Item();
        it.network = "Facebook";
        it.text = "New sneakers in stock today";
        assertEquals("Ibiko: Facebook post · Shoes", CampaignCalendar.title(c, it));
        String d = CampaignCalendar.description(c, it);
        assertTrue(d, d.startsWith("New sneakers"));
        assertTrue(d, d.contains("ibiko://run?campaign=camp1"));
        assertTrue(d, d.endsWith("ibiko-campaign:camp1"));
    }

    @Test
    public void withoutTheCalendarPermissionNothingIsWritten() {
        Campaign c = new Campaign();
        c.id = "x";
        c.calendar = true;
        c.status = Campaign.Status.ACTIVE;
        assertEquals(CampaignCalendar.NO_PERMISSION,
                CampaignCalendar.sync(org.robolectric.RuntimeEnvironment.getApplication(), c));
        assertTrue(Campaign.of(c.json()).calendar);
    }
}
