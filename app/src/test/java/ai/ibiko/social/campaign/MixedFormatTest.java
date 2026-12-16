package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MixedFormatTest {

    private static Campaign.Item item(String id, long at, String network) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.at = at;
        it.network = network;
        return it;
    }

    @Test
    public void postsTakeTurnsBySlot() {
        Campaign c = new Campaign();
        c.mixed = true;
        c.clips = true;
        c.items.add(item("a", 1000, "facebook"));
        c.items.add(item("b", 1000, "x"));
        c.items.add(item("c", 2000, "facebook"));
        c.items.add(item("d", 3000, "facebook"));
        assertEquals(Campaign.FORMAT_MIX, c.format());
        assertEquals(Campaign.FORMAT_VIDEO, c.formatOf(c.items.get(0)));
        assertEquals("one slot, one format on every network", Campaign.FORMAT_VIDEO, c.formatOf(c.items.get(1)));
        assertEquals(Campaign.FORMAT_PICTURE, c.formatOf(c.items.get(2)));
        assertEquals(Campaign.FORMAT_VIDEO, c.formatOf(c.items.get(3)));
        c.items.get(3).format = Campaign.FORMAT_TEXT;
        assertEquals("a post's own choice wins", Campaign.FORMAT_TEXT, c.formatOf(c.items.get(3)));
    }

    @Test
    public void mixIsKept() throws Exception {
        Campaign c = new Campaign();
        c.id = "c1";
        c.mixed = true;
        c.clips = true;
        Campaign back = Campaign.of(c.json());
        assertTrue(back.mixed);
        assertEquals(Campaign.FORMAT_MIX, back.format());
    }
}
