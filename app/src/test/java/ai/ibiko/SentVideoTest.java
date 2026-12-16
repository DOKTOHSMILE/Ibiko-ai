package ai.ibiko;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import ai.ibiko.chat.ui.ComposerAttachments;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

/** A video or song sent in the chat is kept as one, so a campaign posts the video itself and not a picture. */
public class SentVideoTest {
    @Test
    public void aSentVideoIsKeptAsAVideo() throws Exception {
        File f = File.createTempFile("clip", ".mp4");
        Files.write(f.toPath(), new byte[]{1, 2, 3});
        assertEquals("video", Attachments.movingKind(new ComposerAttachments.Item("doc", "clip.mp4", f.getPath(), "1;2\nVideo\nvideo/mp4")));
        assertEquals("audio", Attachments.movingKind(new ComposerAttachments.Item("doc", "song.mp3", f.getPath(), "\nAudio\naudio/mpeg")));
        assertNull(Attachments.movingKind(new ComposerAttachments.Item("doc", "a.pdf", f.getPath(), "1\nPDF\napplication/pdf")));
        assertNull("a video that wasn't kept stays a card", Attachments.movingKind(new ComposerAttachments.Item("file", "big.mp4", null, "too big")));
        f.delete();
    }

    @Test
    public void aVideoWithoutANameEndingGetsOne() {
        assertEquals(".mp4", ai.ibiko.chat.ui.AttachmentReader.movingExtension("video/mp4"));
        assertEquals(".mov", ai.ibiko.chat.ui.AttachmentReader.movingExtension("video/quicktime"));
        assertEquals(".mp3", ai.ibiko.chat.ui.AttachmentReader.movingExtension("audio/mpeg"));
    }
}
