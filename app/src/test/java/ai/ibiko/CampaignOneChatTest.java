package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignChat;
import ai.ibiko.social.campaign.CampaignDraft;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.CampaignStudio;

/** A campaign asked for in a chat is built in that chat: planning shows as one card there (also when done while away), then the plan. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w320dp-h640dp-xhdpi")
public class CampaignOneChatTest {
    @Test
    public void theCampaignIsBuiltInTheChatItWasAskedInWithEveryStep() throws Exception {
        android.content.Context app = RuntimeEnvironment.getApplication();
        ActivityController<MainActivity> a = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible();
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        String chat = a.get().chatsForTest().current().id;

        Campaign c = new Campaign();
        c.id = "one1";
        c.name = "Cakes week";
        CampaignRunner.store(app).put(c);
        CampaignStudio.chat(app, c.id).add(CampaignChat.YOU, "brief", "New social media campaign\n\nBusiness: Ada's Bakery", 1L);
        a.get().campaignRoom.adopt(c.id, chat);

        // planned while the owner looked elsewhere: every step still comes, then the plan, in this same chat
        CampaignDraft.started(c.id);
        CampaignDraft.at(app, c.id, c.name, "Writing posts 1-8 of 14");
        CampaignDraft.at(app, c.id, c.name, "Writing posts 9-14 of 14");
        CampaignDraft.finished(app, c.id);
        CampaignStudio.chat(app, c.id).add(CampaignChat.STUDIO, "plan", "Your campaign is planned: 14 posts.", 2L);
        a.get().campaignRoom.sync();
        ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS);

        ai.ibiko.chat.ChatBook.Section page = a.get().chatsForTest().current();
        assertEquals("no second chat", chat, page.id);
        StringBuilder all = new StringBuilder();
        int steps = -1, plan = -1;
        for (int i = 0; i < page.messages.size(); i++) {
            ai.ibiko.chat.ChatBook.Message m = page.messages.get(i);
            all.append(m.role).append(' ').append(m.kind).append(": ").append(m.body).append('\n');
            if ("planning".equals(m.kind) && m.body.equals(c.id)) {
                steps = i; // the planning card, which follows the plan as it's made
            }
            if (m.body.contains("The plan is ready")) {
                plan = i;
            }
        }
        assertTrue("the planning shows as a card in the chat: " + all, steps >= 0);
        for (ai.ibiko.chat.ChatBook.Message m : page.messages) {
            assertTrue("no working steps for background planning: " + all, !"activity".equals(m.kind));
        }
        assertTrue("then the plan: " + all, plan > steps);
        assertTrue("the brief isn't repeated (it was said here): " + all, all.indexOf("Campaign brief") < 0);
        a.pause().stop().destroy();
        CampaignRunner.delete(app, c);
    }
}
