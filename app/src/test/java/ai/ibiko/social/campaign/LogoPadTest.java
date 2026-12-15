package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.File;
import java.nio.file.Files;

import org.junit.Test;

/** The space around a logo is kept with it, stays in range, and goes when the logo is removed. */
public class LogoPadTest {
    @Test
    public void paddingIsKeptClampedAndRemovedWithTheLogo() throws Exception {
        File dir = Files.createTempDirectory("logo").toFile();
        File logo = new File(dir, "b1-logo.png");
        Files.write(logo.toPath(), new byte[] {1, 2, 3});
        assertEquals(10, CampaignArt.logoPad(logo));
        CampaignArt.setLogoPad(logo, 0);
        assertEquals(0, CampaignArt.logoPad(logo));
        CampaignArt.setLogoPad(logo, 80);
        assertEquals(30, CampaignArt.logoPad(logo));
        CampaignArt.removeLogo(logo);
        assertFalse(logo.exists());
        assertFalse(new File(logo.getPath() + ".pad").exists());
    }
}
