package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GroundedTest {

    private static final String BRIEF = "Offer: 100 by 50 plots at Ugberikoko, Sapele, Delta State. Price: 2M per plot.\n"
            + "Link: https://jiji.ng/sapele/land-and-plots-for-sale/multiple-plots";

    @Test
    public void inventedClaimsAreCaught() {
        assertFalse(Grounded.unbacked("No Agent Markup Here", BRIEF).isEmpty());
        assertFalse(Grounded.unbacked("A friend nearly paid a middleman for Sapele land.", BRIEF).isEmpty());
        assertFalse(Grounded.unbacked("Owner direct plots in Ugberikoko", BRIEF).isEmpty());
        assertFalse(Grounded.unbacked("Sapele Land Rising", BRIEF).isEmpty());
        assertFalse(Grounded.unbacked("Real plots, real photos", BRIEF).isEmpty());
    }

    @Test
    public void madeUpWebsitesAreCaught() {
        assertEquals("valineto3.com", Grounded.unbacked("Visit valineto3.com for more plots", BRIEF));
        assertEquals("www.sapeleplots.ng", Grounded.madeUpSite("See www.sapeleplots.ng today", BRIEF));
        assertEquals("", Grounded.madeUpSite("Listing: https://jiji.ng/sapele/land-and-plots-for-sale/x and https://wa.me/2348114242536", BRIEF));
        assertEquals("", Grounded.madeUpSite("2.5M per plot. No. 1 choice", BRIEF));
    }

    @Test
    public void factsFromTheBriefPass() {
        assertEquals("", Grounded.unbacked("100x50 plots at Ugberikoko, Sapele. 2M per plot.", BRIEF));
        assertEquals("", Grounded.unbacked("See it: https://jiji.ng/sapele/land-and-plots-for-sale/agent-photos", BRIEF));
        assertEquals("", Grounded.unbacked("Buy straight from the owner", BRIEF + "\nFacts: sold by the owner"));
    }

    @Test
    public void headlineFallsBackToWhatIsSold() {
        Campaign.Brief b = new Campaign.Brief();
        b.offer = "100 by 50 plots at Ugberikoko, Sapele, Delta State, for sale";
        assertEquals("100 by 50 plots at Ugberikoko", Grounded.headline(b, null).replaceAll(",$", ""));
        Product p = new Product();
        p.name = "Plots at Ugberikoko";
        p.price = "₦2M per plot";
        assertEquals("Plots at Ugberikoko", Grounded.headline(b, p));
        assertEquals("₦2M per plot", Grounded.line(p));
        assertTrue(AdPoster.site("https://jiji.ng/sapele/land-and-plots-for-sale/multiple-plots-of-land.html").equals("jiji.ng"));
    }
}
