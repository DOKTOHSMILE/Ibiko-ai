package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ai.ibiko.social.campaign.Campaign;

/** After a brief change, only posts not out yet are offered for rewriting, with the new detail. */
public class BriefRewriteTest {
    @Test
    public void onlyPostsStillToGo() {
        Campaign c = new Campaign();
        Campaign.State[] states = {Campaign.State.POSTED, Campaign.State.PLANNED, Campaign.State.PLANNED};
        for (Campaign.State st : states) {
            Campaign.Item it = new Campaign.Item();
            it.text = "words";
            it.state = st;
            c.items.add(it);
        }
        assertEquals(2, CampaignActivity.toGo(c));
        String ask = CampaignActivity.rewriteAsk("WhatsApp number", "+2348000000000");
        assertTrue(ask, ask.contains("whatsapp number is now: “+2348000000000”") && ask.contains("haven't gone out"));
    }
}
