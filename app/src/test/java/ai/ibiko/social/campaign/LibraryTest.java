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
    public void madeVideosShowInTheMediaToo() {
        Campaign c = new Campaign();
        c.id = "c2";
        c.name = "Land";
        c.items.add(item("v", "tiktok", "/m/v.jpg", Campaign.State.PLANNED, 1));
        c.items.add(item("p", "x", "/m/p.jpg", Campaign.State.PLANNED, 2));
        List<Library.Media> m = Library.media(Arrays.asList(c), p -> true, (camp, it) -> "v".equals(it.id) ? "/m/v-studio.mp4" : null);
        assertEquals("/m/v-studio.mp4", m.get(0).path);
        assertEquals(3, m.size());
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

    @Test
    public void filesAreGroupedByDayNewestFirst() {
        Campaign c = new Campaign();
        c.id = "c3";
        c.name = "Shop";
        c.items.add(item("a", "x", "/m/old.jpg", Campaign.State.POSTED, 1));
        c.items.add(item("b", "x", "/m/today1.jpg", Campaign.State.PLANNED, 2));
        c.items.add(item("c", "x", "/m/yday.jpg", Campaign.State.PLANNED, 3));
        c.items.add(item("d", "x", "/m/today2.jpg", Campaign.State.PLANNED, 4));
        java.util.Calendar now = java.util.Calendar.getInstance();
        now.set(2026, java.util.Calendar.DECEMBER, 16, 15, 0, 0);
        long n = now.getTimeInMillis(), hour = 3600_000L;
        java.util.Map<String, Long> t = new java.util.HashMap<String, Long>();
        t.put("/m/today1.jpg", n - hour);
        t.put("/m/today2.jpg", n - 2 * hour);
        t.put("/m/yday.jpg", n - 20 * hour);
        t.put("/m/old.jpg", n - 400 * 24 * hour);
        java.util.Map<String, List<Library.Media>> days = Library.byDay(Library.media(Arrays.asList(c), p -> true), t::get, n);
        assertEquals(Arrays.asList("Today", "Yesterday", "11 November 2025"), new java.util.ArrayList<String>(days.keySet()));
        assertEquals("/m/today1.jpg", days.get("Today").get(0).path);
        assertEquals(2, days.get("Today").size());
        now.add(java.util.Calendar.DAY_OF_YEAR, -5);
        assertEquals("Friday 11 December", Library.dayLabel(now.getTimeInMillis(), n));
    }

    @Test
    public void sizesReadLikeAGallery() {
        assertEquals("512 B", Library.size(512));
        assertEquals("820 KB", Library.size(820 * 1024));
        assertEquals("4.2 MB", Library.size((long) (4.2 * 1024 * 1024)));
        assertEquals("25 MB", Library.size(25L * 1024 * 1024));
    }

    @Test
    public void madeVideosAreMarkedMade() {
        Campaign c = new Campaign();
        c.id = "c4";
        c.name = "Land";
        c.items.add(item("v", "tiktok", "/m/v.jpg", Campaign.State.PLANNED, 1));
        List<Library.Media> m = Library.media(Arrays.asList(c), p -> true, (camp, it) -> "/m/v-studio.mp4");
        assertEquals(true, m.get(0).made);
        assertEquals(false, m.get(1).made);
    }
}
