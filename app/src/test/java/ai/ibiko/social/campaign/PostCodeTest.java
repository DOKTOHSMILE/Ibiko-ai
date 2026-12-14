package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PostCodeTest {
    @Test
    public void shortStableAndDistinct() {
        String a = Campaign.Item.code("camp-1797000000-1");
        assertTrue(a, a.matches("P-[0-9A-Z]{6}"));
        assertEquals(a, Campaign.Item.code("camp-1797000000-1"));
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (int c = 0; c < 50; c++) {
            for (int n = 1; n <= 200; n++) {
                seen.add(Campaign.Item.code("camp-17970" + c + "-" + n));
            }
        }
        assertEquals("10,000 posts, no two alike", 10_000, seen.size());
    }
}
