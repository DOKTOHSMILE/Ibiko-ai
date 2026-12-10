package ai.ibiko.chat.ui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import ai.ibiko.social.campaign.Lead;
import ai.ibiko.social.campaign.LeadSender;

/** Leads have their own screen, with what each person said and where each stands. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w320dp-h640dp-xhdpi")
public class LeadsScreenTest {
    @Test
    public void leadsHaveTheirOwnScreenWithEveryOneOnIt() throws Exception {
        android.content.Context app = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        Lead waiting = lead("l1", "c1", "Anyone know a cake shop in Lekki for Saturday?", Lead.State.NEW, now);
        Lead talking = lead("l2", "c1", "Need 50 cupcakes for an office party", Lead.State.SENT, now);
        talking.stage = Lead.Stage.TALKING;
        Lead other = lead("l3", "c2", "Looking for a wedding cake", Lead.State.NEW, now);
        LeadSender.store(app).put(waiting);
        LeadSender.store(app).put(talking);
        LeadSender.store(app).put(other);
        assertArrayEquals("waiting, pitched, talking, bought, due", new int[] {2, 1, 1, 0, 0},
                LeadSender.tally(LeadSender.store(app).all(), now));

        ActivityController<SocialActivity> a = Robolectric.buildActivity(SocialActivity.class,
                SocialActivity.leads(app, "c1")).create().start().resume().visible();
        ShadowLooper.idleMainLooper();
        View page = a.get().getWindow().getDecorView();
        assertNotNull(find(page, "Leads"));
        assertNotNull("what they said", find(page, "cake shop in Lekki"));
        assertNotNull("where it stands", find(page, "Talking"));
        assertNull("only this campaign's", find(page, "wedding cake"));
        assertNull("no account settings here", find(page, "Sign in on the sites themselves"));
        a.pause().stop().destroy();
    }

    private static Lead lead(String id, String campaign, String snippet, Lead.State state, long now) {
        Lead l = new Lead();
        l.id = id;
        l.campaign = campaign;
        l.network = "facebook";
        l.snippet = snippet;
        l.fit = 0.8;
        l.state = state;
        l.at = now;
        l.sentAt = now;
        l.url = "https://m.facebook.com/p/" + id;
        return l;
    }

    private static View find(View v, String part) {
        if (v instanceof TextView && String.valueOf(((TextView) v).getText()).contains(part)) {
            return v;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = find(((ViewGroup) v).getChildAt(i), part);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }
}
