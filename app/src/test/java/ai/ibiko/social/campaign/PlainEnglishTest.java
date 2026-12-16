package ai.ibiko.social.campaign;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlainEnglishTest {
    @Test
    public void spotsPidginInPostsAndHeadlines() {
        assertTrue(PlainEnglish.pidgin("Are you buying gas that your pot no fit finish? Buy the cylinder size that match your cooking."));
        assertTrue(PlainEnglish.pidgin("Yesterday, one customer call say her regulator dey leak small. We tell am: off cylinder."));
        assertTrue(PlainEnglish.pidgin("Need gas sharp sharp? 3 taps. PGS go handle the rest."));
        assertTrue(PlainEnglish.pidgin("Small Leak Big Wahala"));
        assertTrue(PlainEnglish.pidgin("This morning, one customer say e no wan stress."));
    }

    @Test
    public void leavesStandardEnglishAlone() {
        assertFalse(PlainEnglish.pidgin("Buy the cylinder size that matches your cooking. Less waste, more value. Chat with us: wa.me/2348000000000"));
        assertFalse(PlainEnglish.pidgin("Your neighbour ordered gas and got prompt delivery. Why not you? Order on WhatsApp now."));
        assertFalse(PlainEnglish.pidgin("Fresh suya spice, ₦2,500. Order today and we deliver in Ikeja."));
        assertFalse(PlainEnglish.pidgin("Demand is high this week, so order early."));
        assertFalse(PlainEnglish.pidgin(""));
    }
}
