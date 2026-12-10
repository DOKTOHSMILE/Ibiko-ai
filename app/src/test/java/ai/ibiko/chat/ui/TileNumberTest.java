package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Big totals are shortened so a tile never overflows into the next one. */
public class TileNumberTest {
    @Test
    public void bigNumbersAreShort() {
        assertEquals("950", CampaignActivity.compact(950));
        assertEquals("9999", CampaignActivity.compact(9999));
        assertEquals("12.3k", CampaignActivity.compact(12_345));
        assertEquals("40k", CampaignActivity.compact(40_000));
        assertEquals("4.5M", CampaignActivity.compact(4_500_000));
    }
}
