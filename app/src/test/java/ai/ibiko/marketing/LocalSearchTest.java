package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Product;

public class LocalSearchTest {
    private static Product product(String id, String name, String price, String about) {
        Product p = new Product();
        p.id = id;
        p.name = name;
        p.price = price;
        p.about = about;
        return p;
    }

    @Test
    public void writesTheListingAndPostsOnlyFromWhatWasTyped() {
        Brand b = new Brand();
        b.name = "Capital Oracle";
        b.about = "handmade leather sandals and bags in Yaba";
        b.whatsapp = "08031234567";
        List<Product> products = Arrays.asList(product("1", "Leather sandals", "15000", "Soft soles, made in Aba"),
                product("2", "Tote bag", "", ""));
        assertEquals("Handmade leather sandals and bags in Yaba. We sell Leather sandals, Tote bag. Order on WhatsApp: 08031234567.",
                LocalSearch.description(b, products));
        assertEquals("", LocalSearch.description(null, new ArrayList<Product>()));
        assertEquals("Leather sandals, now ₦15,000. Soft soles, made in Aba. Order on WhatsApp: 08031234567.",
                LocalSearch.post(products.get(0), b));
        assertEquals("Tote bag. Call or message us to order.", LocalSearch.post(products.get(1), null));

        StringBuilder longAbout = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            longAbout.append("word ");
        }
        b.about = longAbout.toString();
        String d = LocalSearch.description(b, products);
        assertTrue(d.length() <= LocalSearch.DESCRIPTION);
        assertTrue(d, d.endsWith("…"));
    }

    @Test
    public void repliesToReviewsWithTheBrainOrTheTemplate() {
        assertEquals("Thank you Ada! We're glad you're happy with Capital Oracle. We look forward to seeing you again.",
                LocalSearch.reply(5, "Ada Obi", "Lovely sandals", "Capital Oracle", null));
        String low = LocalSearch.reply(2, "", "Late delivery", "Capital Oracle", (s, p, t) -> null);
        assertTrue(low, low.startsWith("Thank you for telling us, and we're sorry") && low.contains("put it right"));
        final String[] asked = new String[2];
        String got = LocalSearch.reply(1, "Bola", "Rude staff", "Capital Oracle", (s, p, t) -> {
            asked[0] = s;
            asked[1] = p;
            return "\"Bola, we're sorry to hear this. Please message us so we can look into it.\"";
        });
        assertEquals("Bola, we're sorry to hear this. Please message us so we can look into it.", got);
        assertTrue(asked[0].contains("Never promise refunds"));
        assertTrue(asked[1], asked[1].contains("Stars: 1 of 5") && asked[1].contains("Review: Rude staff"));
        assertEquals(5, LocalSearch.checklist().length);
    }
}
