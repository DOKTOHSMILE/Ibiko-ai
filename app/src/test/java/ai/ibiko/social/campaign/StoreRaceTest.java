package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.io.File;
import java.nio.file.Files;

import org.junit.Test;

/** Two store objects writing the same file: neither throws away the other's write, and a posted post stays posted. */
public class StoreRaceTest {
    private static Campaign camp(String id) {
        Campaign c = new Campaign();
        c.id = id;
        Campaign.Item it = new Campaign.Item();
        it.id = id + "-1";
        it.network = "facebook";
        c.items.add(it);
        return c;
    }

    @Test
    public void writesThroughAnotherStoreAreKept() throws Exception {
        File dir = Files.createTempDirectory("camps").toFile();
        new CampaignStore(dir).put(camp("a"));
        CampaignStore runner = new CampaignStore(dir), studio = new CampaignStore(dir);
        Campaign old = studio.get("a"); // the studio's copy, from before the post went out
        Campaign posting = runner.get("a");
        posting.items.get(0).state = Campaign.State.POSTED;
        runner.put(posting);
        runner.put(camp("b"));
        old.name = "Renamed";
        studio.put(old); // an old copy written back
        CampaignStore now = new CampaignStore(dir);
        assertNotNull("b kept", now.get("b"));
        assertEquals("Renamed", now.get("a").name);
        assertEquals(Campaign.State.POSTED, now.get("a").items.get(0).state);
    }
}
