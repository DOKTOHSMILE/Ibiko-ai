package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What the owner said in the chat is kept when the campaign is made: posts a day and the WhatsApp number. */
public class AskedDetailsTest {
    @Test
    public void postsADay() {
        assertEquals(10, CampaignCommand.askedPerDay("run for 7 days 10 post contents a day and make it catchy"));
        assertEquals(3, CampaignCommand.askedPerDay("3 posts daily please"));
        assertEquals(0, CampaignCommand.askedPerDay("run it for 7 days"));
    }

    @Test
    public void whatsappNumberGivenEarlier() {
        assertEquals("+2348114242536", CampaignCommand.whatsappIn("Add this WhatsApp mobile number to the campaign +234 811 424 2536"));
        assertEquals("", CampaignCommand.whatsappIn("call me on +2348114242536"));
    }
}
