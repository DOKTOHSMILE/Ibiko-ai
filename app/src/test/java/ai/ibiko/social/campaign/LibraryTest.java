package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class LibraryTest {
    private static Campaign.Item item(String id, String network, String picture, Campaign.State state, long at) {
        Campaign.Item it = new Campaign.Item();
        it.id = id;
        it.network = network;
        it.imagePath = picture;
        it.state = state;
        it.at = at;
        return it;
    }

    @Test
    public void eachFileOnceWithItsUses() {
        Campaign c = new Campaign();
        c.id = "c1";
        c.name = "Land";
        c.items.add(item("a", "facebook", "/m/1.jpg", Campaign.State.POSTED, 1));
        c.items.add(item("b", "x", "/m/1.jpg", Campaign.State.PLANNED, 2));
        c.items.add(item("c", "x", "/m/gone.jpg", Campaign.State.PLANNED, 3));
        c.media.add("/m/2.jpg");
        List<Library.Media> m = Library.media(Arrays.asList(c), p -> !p.contains("gone"));
        assertEquals(2, m.size());
        assertEquals("/m/1.jpg", m.get(0).path);
        assertEquals(2, m.get(0).usedBy.size());
    }

    @Test
    public void resultsBestFirst() {
        Campaign c = new Campaign();
        c.items.add(item("low", "x", "", Campaign.State.POSTED, 1));
        c.items.add(item("high", "x", "", Campaign.State.POSTED, 2));
        c.items.add(item("planned", "x", "", Campaign.State.PLANNED, 3));
        List<Library.Row> rows = Library.results(Arrays.asList(c), id -> {
            Results.Count n = new Results.Count();
            n.reactions = "high".equals(id) ? 9 : 1;
            return n;
        });
        assertEquals(2, rows.size());
        assertEquals("high", rows.get(0).item.id);
    }
}
