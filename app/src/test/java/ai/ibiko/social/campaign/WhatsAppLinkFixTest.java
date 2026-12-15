package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** WhatsApp links in posts open a chat: no "+" and no local 0 in the number. */
public class WhatsAppLinkFixTest {
    @Test
    public void plusAndLocalNumbersBecomeDigitsWithCountryCode() {
        assertEquals("Order: wa.me/2348031234567 today", WhatsApp.fixLinks("Order: wa.me/+2348031234567 today"));
        assertEquals("https://wa.me/2348031234567?text=Hi", WhatsApp.fixLinks("https://wa.me/08031234567?text=Hi"));
        assertEquals("wa.me/2348031234567", WhatsApp.fixLinks("wa.me/%2B2348031234567"));
        assertEquals("Call +234 803 123 4567", WhatsApp.fixLinks("Call +234 803 123 4567"));
        assertEquals("wa.me/2348031234567?text=Hi%20ref%20Q4-7", Funnel.shorten("wa.me/+2348031234567?text=Hi%20ref%20Q4-7"));
    }

    @Test
    public void aLocalNumberOnThePosterGetsTheCountryCode() {
        assertEquals("+234 803 123 4567", AdPoster.phone("0803 123 4567"));
        assertEquals("+234 803 123 4567", AdPoster.phone("+2348031234567"));
    }
}
