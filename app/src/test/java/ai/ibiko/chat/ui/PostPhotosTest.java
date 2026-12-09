package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Arrays;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/** The person's own photos on one post: kept with it, in order, after its own picture; videos left out. */
@RunWith(RobolectricTestRunner.class)
public class PostPhotosTest {
    @Test
    public void photosAreAddedToThePostAndPostedAfterItsOwnPicture() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        Campaign camp = new Campaign();
        camp.id = "camp-photos";
        Campaign.Item it = new Campaign.Item();
        it.id = "camp-photos-1";
        it.network = "x";
        it.text = "New cakes";
        camp.items.add(it);
        CampaignRunner.store(c).put(camp);
        File dir = java.nio.file.Files.createTempDirectory("photos").toFile();
        File a = new File(dir, "a.jpg"), b = new File(dir, "b.jpg"), v = new File(dir, "c.mp4");
        for (File f : new File[]{a, b, v}) {
            java.nio.file.Files.write(f.toPath(), new byte[]{1, 2, 3});
        }
        String said = PostPhotosActivity.add(c, camp.id, it.id, Arrays.asList(a.getPath(), v.getPath(), b.getPath()));
        assertTrue(said, said.startsWith("2 photos added"));
        assertTrue(said, said.contains("X shows the first four") && said.contains("1 left out"));
        Campaign back = CampaignRunner.store(c).get(camp.id);
        assertEquals(Arrays.asList(a.getPath(), b.getPath()), back.items.get(0).photos);
        File main = new File(dir, "main.jpg");
        java.nio.file.Files.write(main.toPath(), new byte[]{9});
        assertEquals(Arrays.asList(main, a, b), CampaignRunner.pictures(main, back.items.get(0)));
        b.delete(); // a photo deleted from the phone is left out, not posted broken
        assertEquals(Arrays.asList(main, a), CampaignRunner.pictures(main, back.items.get(0)));
    }
}
