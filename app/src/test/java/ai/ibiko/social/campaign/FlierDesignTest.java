package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

/** A flier the model designs as Fabric.js layers: read, checked, kept in its page and given back for editing. */
public class FlierDesignTest {
    static final String LAYERS = "{\"version\":\"5.3.0\",\"background\":\"#0b132b\",\"objects\":["
            + "{\"type\":\"rect\",\"left\":0,\"top\":0,\"width\":1080,\"height\":1350,\"fill\":\"#0b132b\"},"
            + "{\"type\":\"image\",\"src\":\"photo:1\",\"left\":540,\"top\":300,\"width\":460,\"height\":600},"
            + "{\"type\":\"group\",\"objects\":[{\"type\":\"textbox\",\"text\":\"Own Land In Lekki\",\"fontFamily\":\"Anton\"}]},"
            + "{\"type\":\"textbox\",\"text\":\"Call or WhatsApp 0803 123 4567 </script>\",\"fontFamily\":\"'Poppins', sans-serif\"}]}";

    @Test
    public void theLayersAreTakenOutOfTheReply() {
        String got = FlierDesign.layers("Sure! ```json\n" + LAYERS + "\n``` Enjoy.");
        assertFalse(got.isEmpty());
        assertEquals("", FlierDesign.layers("no design here"));
        assertEquals("a canvas with no layers", "", FlierDesign.layers("{\"objects\":[]}"));
    }

    @Test
    public void theFlierCarriesOnlyTheBusinesssOwnWords() {
        assertEquals("", FlierDesign.problem(LAYERS, "Own land in Lekki", "0803 123 4567", 1));
        assertTrue(FlierDesign.problem(LAYERS, "Buy land now", "0803 123 4567", 1).startsWith("The headline"));
        assertTrue(FlierDesign.problem(LAYERS, "Own land in Lekki", "0809 000 1111", 1).startsWith("The phone number"));
        assertTrue(FlierDesign.problem(LAYERS.replace("4567 ", "4567 www.lekki.com "), "Own land in Lekki", "08031234567", 1).contains("web address"));
        assertTrue(FlierDesign.problem(LAYERS.replace("photo:1", "https://x/y.jpg"), "Own land in Lekki", "08031234567", 1).startsWith("The photos"));
        assertTrue(FlierDesign.problem("", "x", "", 0).startsWith("No Fabric.js"));
    }

    @Test
    public void thePageKeepsTheLayersThePhotosAndTheSize() {
        String layers = FlierDesign.layers(LAYERS);
        String page = FlierDesign.page(layers, 1080, 1350, Arrays.asList("ibiko-art:media/own-1.jpg"), false);
        assertTrue(page.contains("<script src=\"" + FlierDesign.LIBRARY + "\">"));
        assertTrue(page.contains("<img id=\"photo1\" src=\"ibiko-art:media/own-1.jpg\">"));
        assertTrue(page.contains("family=Anton") && page.contains("family=Poppins"));
        assertFalse("words can't end the data block early", page.contains("4567 </script>"));
        assertEquals(layers, FlierDesign.layersOf(page));
        assertEquals(Arrays.asList("ibiko-art:media/own-1.jpg"), FlierDesign.photosOf(page));
        assertEquals("[1080, 1350]", Arrays.toString(FlierDesign.sizeOf(page)));
        assertEquals("the drawing step reads its size", "[1080, 1350]", Arrays.toString(CampaignImage.sizeOf(page)));
        assertTrue(FlierDesign.page(layers, 1080, 1350, Arrays.<String>asList(), true).contains("var edit=true"));
        assertEquals("", FlierDesign.layersOf("<html>not a flier</html>"));
        assertNull(FlierDesign.sizeOf("<html></html>"));
    }

    @Test
    public void theModelIsToldTheCanvasAndThePhotos() {
        assertTrue(FlierDesign.system(1080, 1920).contains("exactly 1080 by 1920 pixels"));
        assertTrue(FlierDesign.rules(2).contains("\"photo:2\""));
        assertFalse(FlierDesign.rules(0).contains("photo:"));
        assertTrue(Arrays.asList(FlierDesign.ASSETS).contains("lib/fabric.min.js"));
    }
}
