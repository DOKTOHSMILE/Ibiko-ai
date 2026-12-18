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

    @Test
    public void weekAndGridViewsLateWarningAndMovingAPost() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        java.util.TimeZone zone = java.util.TimeZone.getDefault();
        long now = System.currentTimeMillis();
        Campaign camp = new Campaign();
        camp.id = "plan";
        camp.name = "Shoes week";
        camp.status = Campaign.Status.ACTIVE;
        Campaign.Item soon = new Campaign.Item();
        soon.id = "plan-1";
        soon.network = "facebook";
        soon.text = "New sandals in";
        soon.at = now + 3600_000L;
        Campaign.Item late = new Campaign.Item();
        late.id = "plan-2";
        late.network = "facebook";
        late.text = "Yesterday's post";
        late.at = now - 3 * 3600_000L;
        camp.items.add(soon);
        camp.items.add(late);
        CampaignRunner.store(c).put(camp);

        CalendarActivity a = Robolectric.buildActivity(CalendarActivity.class).create().start().resume().visible().get();
        android.view.View root = a.getWindow().getDecorView();
        android.widget.TextView month = (android.widget.TextView) root.findViewWithTag("mode_month");
        org.junit.Assert.assertEquals("the selected view uses the accent's own ink, not plain white",
                Ui.ON_CORAL, month.getCurrentTextColor());
        org.junit.Assert.assertTrue("the view button keeps its inset", month.getPaddingLeft() >= Ui.dp(a, 8));
        org.junit.Assert.assertNotNull("late posts are warned about", root.findViewWithTag("late_warning"));
        assertTrue(text(root), text(root).contains("1 post didn't go out on time"));

        root.findViewWithTag("mode_week").performClick();
        for (int i = 0; i < 7; i++) {
            org.junit.Assert.assertNotNull("day " + i, root.findViewWithTag("week_day_" + i));
        }
        assertTrue(text(root), text(root).contains("New sandals in") && text(root).contains("Hold a post and drag it"));

        int later = ai.ibiko.social.campaign.ContentCalendar.day(now + 3L * 24 * 3600_000L, zone);
        a.page(CalendarActivity.Page.class).moveTo("plan", "plan-1", later);
        Campaign kept = CampaignRunner.store(c).get("plan");
        long moved = 0;
        for (Campaign.Item it : kept.items) {
            moved = "plan-1".equals(it.id) ? it.at : moved;
        }
        org.junit.Assert.assertEquals(later, ai.ibiko.social.campaign.ContentCalendar.day(moved, zone));

        root.findViewWithTag("mode_grid").performClick();
        assertTrue(text(root), text(root).contains("Next 30 days") && text(root).contains("Shoes week"));
        root.findViewWithTag("mode_queues").performClick();
        org.junit.Assert.assertNotNull("facebook's queue", root.findViewWithTag("queue_facebook"));
        assertTrue(text(root), text(root).contains("Queues") && text(root).contains(" of 10 today"));
        CampaignRunner.store(c).remove("plan");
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
