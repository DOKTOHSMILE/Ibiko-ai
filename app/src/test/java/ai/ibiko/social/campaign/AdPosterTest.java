package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/** Posters set every word from the brief, invent nothing, and follow the trade's colours. */
public class AdPosterTest {
    static Campaign land() {
        Campaign c = new Campaign();
        c.id = "land";
        c.brief.business = "Valineto3 Enterprise";
        c.brief.offer = "Plots of land for sale in Sapele";
        c.brief.facts = "Strategic location\nGenuine survey and title\nFlexible payment plan\nGood road access\nSerene environment";
        c.brief.whatsapp = "+2348031234567";
        c.brief.link = "https://valineto3.com";
        return c;
    }

    static Campaign.Item item(long seed) {
        Campaign.Item it = new Campaign.Item();
        it.headline = "Land for Sale";
        it.line = "Invest today, secure tomorrow";
        it.theme = "Sapele area value";
        it.seed = seed;
        return it;
    }

    @Test
    public void wordsComeOnlyFromTheBrief() {
        Campaign c = land();
        String html = AdPoster.make(c, item(0), "", 1080, 1080);
        assertTrue(html.contains("Valineto3 Enterprise"));
        assertTrue(html.contains("+234 803 123 4567"));
        assertFalse("no web address on the banner: the phone number only", html.contains("valineto3.com"));
        assertTrue(html.contains("Flexible payment plan"));
        assertTrue(java.util.Arrays.stream(AdPoster.CALLS).anyMatch(html::contains));
        assertFalse("no badge or promise the brief doesn't make", html.replaceAll("(?s)<style.*?</style>|<[^>]+>", " ").matches("(?is).*(100%|trusted|guarantee|buy now).*"));
        assertEquals("property", AdPoster.trade(c.brief).name);
        String dump = System.getenv("POSTER_OUT");
        if (dump != null) {
            Campaign cake = new Campaign();
            cake.brief.business = "Ada's Bakery";
            cake.brief.offer = "Custom birthday and wedding cakes in Lagos";
            cake.brief.facts = "Fresh ingredients; Same day delivery";
            cake.brief.whatsapp = "2348031234567";
            Campaign.Item ci = item(5);
            ci.headline = "Your Birthday Deserves a Showstopper Cake";
            ci.line = "Baked fresh the morning of your party, delivered across Lagos";
            ci.theme = "Weekend orders";
            try {
                java.nio.file.Files.write(new java.io.File(dump, "p4.html").toPath(), AdPoster.make(cake, ci, "", 1080, 1080).getBytes("UTF-8"));
                ci.seed = 6;
                java.nio.file.Files.write(new java.io.File(dump, "p5.html").toPath(), AdPoster.make(cake, ci, "", 1080, 1080).getBytes("UTF-8"));
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
            try {
                Campaign.Item wide = item(1);
                AdPoster.Art art = new AdPoster.Art();
                art.tiles.add(new String[] {"tile.png", "Good road access"});
                art.tiles.add(new String[] {"tile.png", "Serene environment"});
                java.nio.file.Files.write(new java.io.File(dump, "w0.html").toPath(), AdPoster.make(c, wide, art, 1920, 800).getBytes("UTF-8"));
                java.nio.file.Files.write(new java.io.File(dump, "w1.html").toPath(), AdPoster.make(c, item(0), art, 1080, 1920).getBytes("UTF-8"));
                java.nio.file.Files.write(new java.io.File(dump, "w2.html").toPath(), AdPoster.make(c, item(2), art, 1080, 1350).getBytes("UTF-8"));
                java.nio.file.Files.write(new java.io.File(dump, "w3.html").toPath(), AdPoster.make(c, item(3), art, 1280, 720).getBytes("UTF-8"));
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
            for (int s = 0; s < 4; s++) {
                try {
                    java.nio.file.Files.write(new java.io.File(dump, "p" + s + ".html").toPath(),
                            AdPoster.make(c, item(s), "", 1080, 1080).getBytes("UTF-8"));
                } catch (java.io.IOException e) {
                    throw new RuntimeException(e);
                }
            }
        }
    }

    @Test
    public void benefitsAreShortFactsWithoutNumbersOrLinks() {
        Campaign.Brief b = new Campaign.Brief();
        b.facts = "Fast delivery in Lagos; Call 08031234567 now; We have been baking wedding and birthday cakes for families across the city since 2015.\nFresh ingredients";
        List<String> got = AdPoster.benefits(b, 5);
        assertEquals("[Fast delivery in Lagos, Fresh ingredients]", got.toString());
        assertEquals("", AdPoster.phone("call me"));
        assertEquals("+234 803 123 4567", AdPoster.phone("https://wa.me/2348031234567"));
        assertEquals(2, AdPoster.brandColours("green and gold").size());
    }

    @Test
    public void postersTakeDifferentCompositions() {
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (long seed = 0; seed < 40; seed++) {
            seen.add(AdPoster.composition(seed, ""));
        }
        org.junit.Assert.assertEquals("every composition comes up across a campaign", AdPoster.COMPOSITIONS.length, seen.size());
        org.junit.Assert.assertEquals("the director's choice is kept", "stamp", AdPoster.composition(0, "Stamp"));
        Campaign c = land();
        Campaign.Item it = new Campaign.Item();
        it.headline = "Pay In Stages";
        it.line = "Ask before you buy";
        for (String comp : AdPoster.COMPOSITIONS) {
            it.design = "{\"poster\":{\"layout\":\"" + comp + "\"}}";
            String html = AdPoster.make(c, it, new AdPoster.Art(), 1080, 1350);
            org.junit.Assert.assertTrue(comp, html.contains("Pay") && html.contains("Stages") && html.contains("Ask before you buy"));
        }
    }
}
