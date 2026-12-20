package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** The Activity tab opens on the overview; its campaigns list puts the running one first; every tab has the same top bar with the menu. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
public class ActivityTabTest {

    private static Campaign running(String id, String name, long now) {
        Campaign c = new Campaign();
        c.id = id;
        c.name = name;
        c.status = Campaign.Status.ACTIVE;
        for (int i = 0; i < 3; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = id + "-" + i;
            it.network = "facebook";
            it.account = "gone";
            it.text = "Post " + i;
            it.at = now - 3_600_000L + i * 3_600_000L;
            it.state = i == 0 ? Campaign.State.POSTED : Campaign.State.PLANNED;
            c.items.add(it);
        }
        return c;
    }

    @Test
    public void theActivityTabShowsTheRunningCampaignAndOpensIt() throws Exception {
        android.content.Context app = RuntimeEnvironment.getApplication();
        CampaignRunner.store(app).put(running("run1", "Gas week", System.currentTimeMillis()));
        LibraryActivity a = Robolectric.buildActivity(LibraryActivity.class,
                LibraryActivity.intent(app, LibraryActivity.CAMPAIGNS)).create().start().resume().visible().get();
        ShadowLooper.idleMainLooper();
        assertEquals("Activity", TabBar.RESULTS);
        View root = a.getWindow().getDecorView();
        View card = root.findViewWithTag("activity_campaign_run1");
        assertNotNull("the running campaign is on the tab", card);
        View nets = root.findViewWithTag("campaign_networks_run1");
        assertNotNull("the campaign row shows its networks", nets);
        assertEquals("Facebook", nets.getContentDescription().toString());
        View accounts = root.findViewWithTag("activity_accounts");
        assertNotNull("the connected accounts strip is on the tab", accounts);
        View hub = root.findViewWithTag("activity_hub");
        assertNotNull("the activity page is two columns of actions", hub);
        assertNotNull(root.findViewWithTag("activity_hub_campaigns"));
        assertNotNull(root.findViewWithTag("activity_hub_results"));
        card.performClick();
        Intent opened = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(CampaignActivity.class.getName(), opened.getComponent().getClassName());
        assertEquals("run1", opened.getStringExtra(CampaignActivity.EXTRA_ID));
    }

    @Test
    public void theActivityTabOpensOnTheOverviewWithItsNumbers() throws Exception {
        android.content.Context app = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        CampaignRunner.store(app).put(running("run2", "Rice week", now));
        LibraryActivity a = Robolectric.buildActivity(LibraryActivity.class).create().start().resume().visible().get();
        ShadowLooper.idleMainLooper();
        View root = a.getWindow().getDecorView();
        assertNotNull("the overview is the first thing on the tab", root.findViewWithTag("activity_overview"));
        for (String tile : new String[]{"overview_posts", "overview_customers", "overview_feedback", "overview_performance",
                "overview_notifications", "overview_followers", "overview_campaigns", "overview_sales", "overview_media",
                "overview_accounts"}) {
            assertNotNull(tile + " is on the overview", root.findViewWithTag(tile));
        }
        assertEquals("Posts, 1", root.findViewWithTag("overview_posts").getContentDescription().toString());
        assertEquals("Campaigns, 1 running", root.findViewWithTag("overview_campaigns").getContentDescription().toString());
        assertEquals("nothing new, no red count", null, root.findViewWithTag("overview_feedback_new"));
        root.findViewWithTag("overview_feedback").performClick();
        ShadowLooper.idleMainLooper();
        assertNotNull("Feedback opens the results", a.getWindow().getDecorView().findViewWithTag("results_periods"));
        a.getWindow().getDecorView().findViewById(ai.ibiko.R.id.results_overview).performClick();
        ShadowLooper.idleMainLooper();
        a.getWindow().getDecorView().findViewWithTag("overview_notifications").performClick();
        Intent opened = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(NotificationsActivity.class.getName(), opened.getComponent().getClassName());
    }

    @Test
    public void everyTabHasTheMenu() {
        for (Class<? extends TabsActivity> screen : java.util.Arrays.<Class<? extends TabsActivity>>asList(
                CalendarActivity.class, InboxActivity.class, LibraryActivity.class)) {
            TabsActivity a = Robolectric.buildActivity(screen).create().start().resume().visible().get();
            ShadowLooper.idleMainLooper();
            View root = a.getWindow().getDecorView();
            assertNotNull(screen.getSimpleName() + " has the menu", root.findViewWithTag("home_menu"));
            assertNotNull(screen.getSimpleName() + " has Ibiko's chat", root.findViewWithTag("home_chat"));
            assertTrue(screen.getSimpleName() + " has the model", root.findViewWithTag("model_pick") != null);
        }
    }
}
