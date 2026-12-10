package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.TimeZone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import ai.ibiko.social.campaign.Campaign;

/** The campaign's numbers by day and network, as the charts draw them. */
@RunWith(RobolectricTestRunner.class)
public class CampaignChartTest {
    @Test
    public void postsAreCountedByDayAndNetwork() {
        Campaign c = new Campaign();
        long day = 86_400_000L, start = 1_700_000_000_000L - 1_700_000_000_000L % day + 3_600_000L;
        String[] nets = {"facebook", "x", "facebook"};
        Campaign.State[] states = {Campaign.State.POSTED, Campaign.State.FAILED, Campaign.State.PLANNED};
        for (int i = 0; i < 3; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = "p" + i;
            it.network = nets[i];
            it.state = states[i];
            it.at = start + (i == 2 ? day : 0);
            c.items.add(it);
        }
        List<CampaignChart.Row> days = CampaignChart.days(c, null, TimeZone.getTimeZone("UTC"));
        assertEquals(2, days.size());
        assertEquals(1, days.get(0).out);
        assertEquals(1, days.get(0).failed);
        assertEquals(1, days.get(1).planned);
        List<CampaignChart.Row> byNet = CampaignChart.networks(c, null);
        assertEquals("Facebook", byNet.get(0).label);
        assertEquals(2, byNet.size());
    }
}
