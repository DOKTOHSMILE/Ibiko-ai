package ai.ibiko.chat.ui;

import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** The calendar opens on this month and lists today's posts. */
@RunWith(RobolectricTestRunner.class)
public class CalendarScreenTest {
    @Test
    public void todaysPostsAreListed() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Campaign camp = new Campaign();
        camp.id = "cal";
        camp.name = "Cakes week";
        camp.status = Campaign.Status.ACTIVE;
        Campaign.Item it = new Campaign.Item();
        it.id = "cal-1";
        it.network = "facebook";
        it.text = "Fresh cakes for your weekend";
        it.at = System.currentTimeMillis() + 60_000;
        if (ai.ibiko.social.campaign.ContentCalendar.day(it.at, java.util.TimeZone.getDefault())
                != ai.ibiko.social.campaign.ContentCalendar.day(System.currentTimeMillis(), java.util.TimeZone.getDefault())) {
            it.at = System.currentTimeMillis();
        }
        camp.items.add(it);
        CampaignRunner.store(c).put(camp);
        CalendarActivity a = Robolectric.buildActivity(CalendarActivity.class).create().start().resume().visible().get();
        String all = text(a.getWindow().getDecorView());
        assertTrue(all, all.contains("Fresh cakes for your weekend") && all.contains("Cakes week") && all.contains("Planned"));
        CampaignRunner.store(c).remove("cal");
    }

    private static String text(android.view.View v) {
        StringBuilder s = new StringBuilder();
        if (v instanceof android.widget.TextView) {
            s.append(((android.widget.TextView) v).getText()).append('\n');
        }
        if (v instanceof android.view.ViewGroup) {
            for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
                s.append(text(((android.view.ViewGroup) v).getChildAt(i)));
            }
        }
        return s.toString();
    }
}
