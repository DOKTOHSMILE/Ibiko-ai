package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** A campaign downloads as one zip: its posts, its plan and the pictures already made. */
public class CampaignExportTest {
    @Test
    public void postsPlanAndPictures() throws Exception {
        File dir = Files.createTempDirectory("export").toFile();
        File pic = new File(dir, "a.jpg");
        Files.write(pic.toPath(), new byte[]{1, 2, 3});
        Campaign c = new Campaign();
        c.name = "Shoe sale, week 1";
        c.brief.business = "Ada's Shoes";
        c.brief.whatsapp = "+2348000000000";
        for (int i = 0; i < 2; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = "p" + i;
            it.network = "facebook";
            it.text = i == 0 ? "Say \"hello\" to new shoes" : "Second post";
            c.items.add(it);
        }
        File out = new File(dir, CampaignExport.fileName(c));
        assertEquals("Shoe-sale-week-1-posts.zip", out.getName());
        int pics = CampaignExport.write(c, out, it -> it.id.equals("p0") ? pic : null, TimeZone.getTimeZone("UTC"));
        assertEquals(1, pics);
        List<String> names = new ArrayList<String>();
        try (ZipFile z = new ZipFile(out)) {
            for (java.util.Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                names.add(e.nextElement().getName());
            }
            String csv = new String(z.getInputStream(z.getEntry("posts.csv")).readAllBytes(), "UTF-8");
            assertTrue(csv, csv.contains("\"Say \"\"hello\"\" to new shoes\""));
            String plan = new String(z.getInputStream(z.getEntry("plan.txt")).readAllBytes(), "UTF-8");
            assertTrue(plan.contains("WhatsApp: +2348000000000"));
        }
        assertEquals("[posts.csv, plan.txt, pictures/001-facebook.jpg]", names.toString());
    }
}
