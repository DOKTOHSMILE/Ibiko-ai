package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import ai.ibiko.social.campaign.Campaign;

/** Every line of the "About this campaign" card reads and writes its own field of the brief. */
public class BriefFieldsTest {
    @Test
    public void eachLineIsItsOwnField() {
        Campaign.Brief b = new Campaign.Brief();
        for (String[] f : CampaignActivity.BRIEF) {
            CampaignActivity.setBrief(b, f[1], "v-" + f[1]);
        }
        for (String[] f : CampaignActivity.BRIEF) {
            assertEquals("v-" + f[1], CampaignActivity.briefValue(b, f[1]));
        }
        assertEquals("v-whatsapp", b.whatsapp);
        assertEquals("v-market", b.market);
    }
}
