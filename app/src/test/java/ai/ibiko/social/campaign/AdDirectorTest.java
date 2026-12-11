package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The model directs the poster; whatever it claims beyond the brief is dropped. */
public class AdDirectorTest {
    @Test
    public void thePlanKeepsOnlyWhatTheBriefSupports() {
        Campaign.Brief b = AdPosterTest.land().brief;
        String reply = "Sure! {\"concept\":\"Calm confidence for first-time land buyers\",\"trade\":\"property\",\"style\":\"luxury\","
                + "\"colors\":[\"#0b3d1f\",\"#f5b81c\"],\"kicker\":\"Sapele plots\",\"headline\":\"Own Land in Sapele\","
                + "\"line\":\"Plots from N2,000,000 with 20% discount\",\"benefits\":[\"Flexible payment plan\",\"Free C of O\",\"Good road access\"],"
                + "\"cta\":\"Book a site visit\",\"photo\":\"green plots under a blue sky\","
                + "\"tiles\":[{\"label\":\"Good road access\",\"photo\":\"a paved estate road\"},{\"label\":\"Swimming pool\",\"photo\":\"a pool\"}]}";
        AdDirector.Plan p = AdDirector.plan(reply, b);
        assertEquals("Own Land in Sapele", p.headline);
        assertEquals("a price and a discount the business never gave are dropped", "", p.line);
        assertEquals("[Flexible payment plan, Good road access]", p.benefits.toString());
        assertEquals(1, p.tiles.size());
        assertEquals("Book a site visit", p.cta);
        AdPoster.Art art = new AdPoster.Art();
        AdDirector.direct(p, art);
        Campaign.Item it = AdPosterTest.item(1);
        it.headline = p.headline;
        it.line = p.line;
        String html = AdPoster.make(AdPosterTest.land(), it, art, 1920, 800);
        assertTrue(html.contains("Book a site visit"));
        assertTrue(html.contains("Playfair Display")); // the director's style
        assertNull(AdDirector.plan("no json here", b));
        assertEquals("Website banner", AdDirector.size("make a website banner for my shop")[0]);
        assertEquals("Story and WhatsApp Status", AdDirector.size("a WhatsApp status flyer")[0]);
    }
}
