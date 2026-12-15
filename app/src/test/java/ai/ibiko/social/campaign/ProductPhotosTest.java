package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

/** A product with several photos: they're kept, and its posts take turns showing them. */
public class ProductPhotosTest {
    @Test
    public void morePhotosAreKeptAndPostsTakeTurns() {
        Product p = new Product();
        p.id = "p1";
        p.name = "Torch";
        p.more.add("p1-2");
        p.more.add("p1-3");
        Product back = Product.of(p.json());
        assertEquals(2, back.more.size());
        assertEquals("p1-3", back.more.get(1));

        Campaign c = new Campaign();
        c.brief.products.add(back);
        Set<String> shown = new HashSet<String>();
        for (int i = 0; i < 40; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = "post" + i;
            it.product = "p1";
            String ref = Catalog.photoOf(c, it);
            assertTrue(ref, ref.startsWith(Catalog.PHOTO + "p1"));
            assertEquals("the same post always shows the same photo", ref, Catalog.photoOf(c, it));
            shown.add(ref);
        }
        assertEquals("all three photos get used", 3, shown.size());
    }

    @Test
    public void aProductWithOnePhotoAlwaysShowsIt() {
        Product p = new Product();
        p.id = "p9";
        assertEquals("p9", p.photoFor("anything"));
    }
}
