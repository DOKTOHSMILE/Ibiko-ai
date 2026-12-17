package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.Arrays;
import java.util.TimeZone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.ContentCalendar;
import ai.ibiko.social.campaign.TodayPlan;

/** Today and tomorrow across every campaign, what needs the person first, and a post skipped and let go from there. */
@RunWith(RobolectricTestRunner.class)
public class TodayScreenTest {
    private static final TimeZone ZONE = TimeZone.getTimeZone("UTC");

    private static Campaign.Item item(String id, String net, long at, Campaign.State s, String text) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.network = net;
        it.at = at;
        it.state = s;
        it.text = text;
        return it;
    }

    @Test
    public void thePlanSortsTodayTomorrowAndWhatNeedsYou() {
        long day = TodayPlan.dayStart(1_765_000_000_000L, 0, ZONE), now = day + 12 * 3_600_000L;
        Campaign run = new Campaign();
        run.id = "run";
        run.status = Campaign.Status.ACTIVE;
        run.items.add(item("a", "facebook", day + 9 * 3_600_000L, Campaign.State.POSTED, "went out"));
        run.items.add(item("b", "x", day + 10 * 3_600_000L, Campaign.State.FAILED, "failed"));
        Campaign.Item share = item("c", "instagram", day + 11 * 3_600_000L, Campaign.State.POSTED, "to share");
        share.handoff = true;
        run.items.add(share);
        run.items.add(item("d", "facebook", day + 18 * 3_600_000L, Campaign.State.PLANNED, "this evening"));
        run.items.add(item("e", "facebook", day + 33 * 3_600_000L, Campaign.State.PLANNED, "tomorrow"));
        run.items.add(item("f", "facebook", day + 60 * 3_600_000L, Campaign.State.PLANNED, "later"));
        Campaign draft = new Campaign();
        draft.id = "draft";
        draft.items.add(item("g", "reddit", day + 30 * 3_600_000L, Campaign.State.PLANNED, "plan 1"));
        draft.items.add(item("h", "reddit", day + 40 * 3_600_000L, Campaign.State.PLANNED, "plan 2"));

        TodayPlan p = TodayPlan.of(Arrays.asList(run, draft), now, ZONE);
        assertEquals(4, p.today.size());
        assertEquals(3, p.tomorrow.size());
        assertEquals("d", p.today.get(3).item.id);
        assertEquals(2, p.out); // went out, and the one handed over to share
        assertEquals(1, p.toCome);
        assertEquals(3, p.needs.size());
        assertEquals(TodayPlan.Need.SHARE, p.needs.get(0).need);
        assertEquals(TodayPlan.Need.RETRY, p.needs.get(1).need);
        assertEquals(TodayPlan.Need.APPROVE, p.needs.get(2).need); // one card for the plan, not one per post
        assertEquals("Review plan", TodayPlan.act(TodayPlan.Need.APPROVE));
    }

    @Test
    public void theScreenListsPostsAndSkipsOneUntilItIsLetGo() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        Campaign camp = new Campaign();
        camp.id = "today";
        camp.name = "Cakes week";
        camp.status = Campaign.Status.ACTIVE;
        long later = Math.min(now + 60_000, TodayPlan.dayStart(now, 1, TimeZone.getDefault()) - 1);
        camp.items.add(item("today-1", "facebook", later, Campaign.State.PLANNED, "Fresh cakes for your weekend"));
        camp.items.add(item("today-2", "x", TodayPlan.dayStart(now, 1, TimeZone.getDefault()) + 3_600_000L,
                Campaign.State.PLANNED, "Tomorrow's cupcakes"));
        CampaignRunner.store(c).put(camp);
        try {
            TodayActivity a = Robolectric.buildActivity(TodayActivity.class).create().start().resume().visible().get();
            View root = a.getWindow().getDecorView();
            String all = text(root);
            assertTrue(all, all.contains("Fresh cakes for your weekend") && all.contains("Tomorrow's cupcakes")
                    && all.contains("Cakes week") && all.contains("to come") && all.contains("Skip"));
            find(root, "Calendar").performClick();
            Intent open = Shadows.shadowOf(a).getNextStartedActivity();
            assertNotNull(open);
            assertEquals("Calendar is the tab, not a second copy of the app", HomeActivity.class.getName(),
                    open.getComponent().getClassName());
            assertEquals(TabBar.CALENDAR, open.getStringExtra(TabsActivity.EXTRA_TAB));
            find(root, "Skip").performClick();
            assertTrue(ContentCalendar.held(CampaignRunner.store(c).get("today").items.get(0)));
            find(a.getWindow().getDecorView(), "Let it go out").performClick();
            assertEquals(Campaign.State.PLANNED, CampaignRunner.store(c).get("today").items.get(0).state);
        } finally {
            CampaignRunner.store(c).remove("today");
        }
    }

    private static View find(View v, String label) {
        if (v instanceof TextView && label.contentEquals(((TextView) v).getText())) {
            return v;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = find(((ViewGroup) v).getChildAt(i), label);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    private static String text(View v) {
        StringBuilder s = new StringBuilder();
        if (v instanceof TextView) {
            s.append(((TextView) v).getText()).append('\n');
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                s.append(text(((ViewGroup) v).getChildAt(i)));
            }
        }
        return s.toString();
    }
}
