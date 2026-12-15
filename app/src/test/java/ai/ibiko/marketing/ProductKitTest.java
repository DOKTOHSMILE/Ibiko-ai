package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Product;

public class ProductKitTest {
    private static Product gown() {
        Product p = new Product();
        p.id = "p1";
        p.name = "Ankara gown";
        p.price = "18000";
        p.cost = "11000";
        p.about = "Hand-sewn Ankara gown with pockets. Made in Aba.";
        p.variants = "S, M, L";
        p.stock = "3";
        return p;
    }

    private static Brand shop(String voice) {
        Brand b = new Brand();
        b.name = "Ada's Fabrics";
        b.whatsapp = "0803 123 4567";
        b.voice = voice;
        return b;
    }

    @Test
    public void everyPieceIsProductTrueAndWithinItsLimits() {
        List<ProductKit.Piece> kit = ProductKit.make(gown(), shop("warm, Nigerian English"));
        assertEquals(ProductKit.Network.values().length, kit.size());
        for (ProductKit.Piece p : kit) {
            assertTrue(p.network + ": " + p.text, p.text.length() <= p.network.most);
            assertTrue(p.network + ": " + p.text, p.text.contains("₦18,000") || p.network == ProductKit.Network.AD);
            assertFalse("the cost is never shown", p.text.contains("11,000") || p.text.contains("11000"));
            assertFalse("nothing made up", p.text.toLowerCase().contains("discount") || p.text.contains("% off"));
        }
        ProductKit.Piece fb = kit.get(0);
        assertEquals(ProductKit.Network.FACEBOOK, fb.network);
        assertTrue(fb.text, fb.text.startsWith("Ankara gown – ₦18,000\nHand-sewn Ankara gown with pockets.\n"));
        assertTrue(fb.text, fb.text.contains("Available in: S, M, L") && fb.text.contains("Only 3 left."));
        assertTrue(fb.text, fb.text.contains("https://wa.me/2348031234567?text=Hi%2C%20I%20want%20the%20Ankara%20gown"));
        ProductKit.Piece ad = kit.get(4);
        assertEquals("Ankara gown – ₦18,000", ad.headline);
        assertTrue(ad.headline.length() <= 40);
        assertTrue(ProductKit.preview(fb).problems.toString(), ProductKit.preview(fb).problems.isEmpty());
    }

    @Test
    public void standardEnglishSoldOutAndMissingFacts() {
        List<ProductKit.Piece> kit = ProductKit.make(gown(), shop("Pidgin, playful")); // an old saved voice: still standard English
        assertTrue(kit.get(0).text, kit.get(0).text.contains("Available in: S, M, L") && kit.get(0).text.contains("Only 3 left."));
        Product gone = gown();
        gone.stock = "0";
        assertTrue("sold out: nothing to sell", ProductKit.make(gone, shop("")).isEmpty());

        Product bare = new Product();
        bare.name = "Head wrap";
        ProductKit.Piece fb = ProductKit.make(bare, null).get(0);
        assertEquals("Head wrap\nSend us a message to order.", fb.text);
        List<String> problems = ProductKit.preview(fb).problems;
        assertTrue(problems.toString(), problems.contains("No price: buyers ask before they chat"));
        assertTrue(problems.toString(), problems.contains("No WhatsApp link: add your number in Your business"));
    }

    @Test
    public void thePreviewFoldsWhereTheNetworkDoes() {
        Product p = gown();
        p.about = "A very long description of this gown that goes on about the fabric, the colours, the cut and the"
                + " stitching for quite a while before it ends";
        p.price = "";
        ProductKit.Piece fb = ProductKit.make(p, shop("")).get(0);
        ProductKit.Preview v = ProductKit.preview(fb);
        assertTrue(v.folded);
        assertTrue(v.shown, v.shown.endsWith("… See more") && v.shown.length() <= 125);
        assertEquals("₦18,000", ProductKit.price("N18000"));
        assertEquals("₦1,500", ProductKit.price("1,500"));
    }

    @Test
    public void theEditorPreviewFollowsTheNetwork() {
        assertEquals(ProductKit.Network.X, ProductKit.network("x"));
        assertEquals(ProductKit.Network.INSTAGRAM, ProductKit.network("Instagram"));
        assertEquals(ProductKit.Network.FACEBOOK, ProductKit.network("linkedin"));
        String x = ProductKit.describe(ProductKit.Network.X, "Fresh sandals \u20a615,000 https://wa.me/2348031234567");
        assertTrue(x, x.startsWith("On X post (") && x.contains(" of 280 characters):\nFresh sandals"));
        assertFalse(x, x.contains("\u26a0"));
        String fb = ProductKit.describe(ProductKit.Network.FACEBOOK, "New stock in");
        assertTrue(fb, fb.contains("\u26a0 No price") && fb.contains("\u26a0 No WhatsApp link"));
    }
}
