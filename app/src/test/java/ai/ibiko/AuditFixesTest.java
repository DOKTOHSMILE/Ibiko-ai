package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/** "Delete all chats" stays deleted, and an unreadable funnel file is kept aside, not overwritten. */
public class AuditFixesTest {
    @Test
    public void deletedChatsAreNotWrittenBack() throws Exception {
        File dir = Files.createTempDirectory("book").toFile();
        File f = new File(dir, "chats.json");
        ai.ibiko.chat.ChatBook b = ai.ibiko.chat.ChatBook.open(f);
        b.coalesce(true);
        b.open("Secret chat", "create");
        b.wipe();
        b.flush();
        String left = f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : "";
        assertTrue(left, !left.contains("Secret chat"));
    }

    @Test
    public void anUnreadableFunnelIsKeptAside() throws Exception {
        File dir = Files.createTempDirectory("funnel").toFile();
        Files.write(new File(dir, "funnel.json").toPath(), "{broken".getBytes(StandardCharsets.UTF_8));
        ai.ibiko.social.campaign.Funnel f = new ai.ibiko.social.campaign.Funnel(dir);
        f.save();
        assertEquals("{broken", new String(Files.readAllBytes(new File(dir, "funnel.json.unreadable").toPath()), StandardCharsets.UTF_8));
    }
}
