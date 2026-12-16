package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignDraft;
import ai.ibiko.social.campaign.CampaignRunner;

/** The planning card counts the time while it plans, and says so when a plan stopped without one. */
@RunWith(RobolectricTestRunner.class)
public class PlanningCardTest {
    private static Campaign draft(String id) throws Exception {
        Campaign c = new Campaign();
        c.id = id;
        c.name = "Land sale";
        c.status = Campaign.Status.DRAFT;
        return c;
    }

    @Test
    public void whilePlanningItShowsTheStepAndTheClock() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).create().get();
        CampaignRunner.store(a).put(draft("card-1"));
        CampaignDraft.started("card-1");
        View card = PlanningCard.make(a, "card-1");
        String title = ((TextView) card.findViewWithTag("planning_title")).getText().toString();
        assertTrue(title, title.startsWith("Planning \u201cLand sale\u201d \u00B7 0:0"));
        assertEquals("Planning the campaign", ((TextView) card.findViewWithTag("planning_line")).getText().toString());
        CampaignDraft.finished(null, "card-1");
    }

    @Test
    public void aPlanThatStoppedWithNothingSaysSo() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).create().get();
        CampaignRunner.store(a).put(draft("card-2"));
        View card = PlanningCard.make(a, "card-2");
        assertEquals("Planning \u201cLand sale\u201d didn't finish", ((TextView) card.findViewWithTag("planning_title")).getText().toString());
        assertTrue(((TextView) card.findViewWithTag("planning_line")).getText().toString().contains("plan it"));
    }
}
