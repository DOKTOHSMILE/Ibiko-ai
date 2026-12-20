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

    @Test
    public void aQuietDayStillShows() {
        Campaign c = new Campaign();
        long day = 86_400_000L;
        long start = 1_700_000_000_000L - 1_700_000_000_000L % day + 3_600_000L;
        Campaign.Item a = new Campaign.Item();
        a.state = Campaign.State.POSTED;
        a.at = start;
        Campaign.Item b = new Campaign.Item();
        b.state = Campaign.State.PLANNED;
        b.at = start + 2 * day;
        c.items.add(a);
        c.items.add(b);
        List<CampaignChart.Row> days = CampaignChart.days(c, null, TimeZone.getTimeZone("UTC"));
        assertEquals(3, days.size());
        assertEquals(0, days.get(1).out);
        assertEquals(0, days.get(1).planned);
        assertEquals(0, days.get(1).failed);
        assertEquals(1, days.get(0).out);
        assertEquals(1, days.get(2).planned);
    }

    @Test
    public void aLongCampaignDrawsOnANarrowCard() {
        // 30 days on a 300px card: labels are thinned out to fit, and drawing never fails
        java.util.List<CampaignChart.Row> rows = new java.util.ArrayList<CampaignChart.Row>();
        for (int i = 0; i < 30; i++) {
            CampaignChart.Row r = new CampaignChart.Row();
            r.label = (i + 1) + " Dec";
            r.out = i % 4;
            r.views = i * 120;
            r.reactions = i % 5;
            r.talk = i % 3;
            rows.add(r);
        }
        android.content.Context ctx = org.robolectric.RuntimeEnvironment.getApplication();
        for (boolean curves : new boolean[]{false, true}) {
            for (boolean people : new boolean[]{false, true}) {
                android.view.View c = CampaignChart.chart(ctx, rows, people, curves);
                c.measure(android.view.View.MeasureSpec.makeMeasureSpec(300, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(400, android.view.View.MeasureSpec.EXACTLY));
                c.layout(0, 0, 300, 400);
                c.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(300, 400, android.graphics.Bitmap.Config.ARGB_8888)));
            }
        }
        for (boolean people : new boolean[]{false, true}) {
            android.view.View v = CampaignChart.card(ctx, "Chart", rows, people);
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(300, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
            v.layout(0, 0, 300, v.getMeasuredHeight());
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(300, v.getMeasuredHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            v.draw(new android.graphics.Canvas(b));
            org.junit.Assert.assertTrue(v.getMeasuredHeight() > 0);
        }
    }
}
