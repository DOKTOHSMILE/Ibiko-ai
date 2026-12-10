package ai.ibiko.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/** Long lists in a reply become a grid of tiles; short ones and plain words stay as they are. */
public class ListGridTest {
    @Test
    public void aLongListBecomesTilesWithItsDetailKept() {
        StringBuilder r = new StringBuilder("Cakes week is active: 2 of 6 posts out.\n");
        for (int i = 1; i <= 6; i++) {
            r.append("\n• Mon ").append(i).append(" Dec, 9:09 AM · facebook · posted: Fresh cakes number ").append(i);
            if (i == 1) {
                r.append("\n  [Open the post on Facebook](https://m.facebook.com/p/1)");
            }
        }
        r.append("\n\nWant to change any?");
        List<ListGrid.Block> b = ListGrid.blocks(r.toString());
        assertEquals(3, b.size());
        assertFalse(b.get(0).grid());
        assertTrue(b.get(1).grid());
        assertEquals(6, b.get(1).items.size());
        assertTrue("the link stays with its post", b.get(1).items.get(0).contains("https://m.facebook.com/p/1"));
        assertEquals("Want to change any?", b.get(2).text);
        String[] t = ListGrid.tile(b.get(1).items.get(0));
        assertEquals("Mon 1 Dec, 9:09 AM · facebook · posted", t[0]);
        assertEquals("Fresh cakes number 1", t[1]);
    }

    @Test
    public void shortListsAndWordsStayAsTheyAre() {
        String r = "Three things:\n1. One\n2. Two\n3. Three\nDone.";
        List<ListGrid.Block> b = ListGrid.blocks(r);
        assertEquals(1, b.size());
        assertEquals(r, b.get(0).text);
        assertTrue(ListGrid.blocks("").isEmpty());
    }
}
