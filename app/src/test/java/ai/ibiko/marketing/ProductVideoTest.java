package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Product;

public class ProductVideoTest {
    private static Product sandals() {
        Product p = new Product();
        p.name = "Leather sandals";
        p.price = "15000";
        p.cost = "9000";
        p.about = "Hand-made in Kano. Soft sole for long days. Lasts for years. Free size bag included.";
        p.variants = "40 to 45";
        p.stock = "2";
        return p;
    }

    @Test
    public void eachLengthAddsUpAndOpensWithPriceAndClosesWithOrder() {
        Brand b = new Brand();
        b.whatsapp = "0803 123 4567";
        for (int s : ProductVideo.LENGTHS) {
            ProductVideo.Board v = ProductVideo.of(sandals(), b, s);
            assertEquals(s * 1000, v.total());
            assertEquals(v.lines.size(), v.ms.length);
            assertEquals("Leather sandals\n₦15,000", v.lines.get(0));
            assertEquals("Order on WhatsApp\n0803 123 4567", v.lines.get(v.lines.size() - 1));
            for (String line : v.lines) {
                assertTrue("never the cost: " + line, !line.contains("9,000") && !line.contains("9000"));
            }
        }
        assertEquals(2, ProductVideo.of(sandals(), b, 5).lines.size());
        assertEquals(3, ProductVideo.of(sandals(), b, 15).lines.size());
        ProductVideo.Board longest = ProductVideo.of(sandals(), b, 30);
        assertEquals(5, longest.lines.size());
        assertEquals("Hand-made in Kano.", longest.lines.get(1));
        assertEquals(6000, longest.ms[0]);
    }

    @Test
    public void fewFactsMeanLongerSlidesAndSoldOutMeansNoVideo() {
        Product bare = new Product();
        bare.name = "Head wrap";
        ProductVideo.Board v = ProductVideo.of(bare, null, 30);
        assertEquals(2, v.lines.size());
        assertEquals("Order on WhatsApp", v.lines.get(1));
        assertEquals(15000, v.ms[0]);
        Product gone = sandals();
        gone.stock = "0";
        assertTrue(ProductVideo.of(gone, null, 15).lines.isEmpty());
        Brand old = new Brand();
        old.voice = "Pidgin"; // a voice saved before Pidgin was removed: still standard English
        assertTrue(ProductVideo.of(sandals(), old, 30).lines.contains("Available in: 40 to 45"));
    }
}
