package ai.ibiko.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;

/** A reply streaming when the phone stops Ibiko is kept on disk and brought back, not lost. */
public class ReplyJournalTest {
    @Test
    public void aCutReplyIsKeptAndBroughtBack() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("journal").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        book.add("user", "text", "plan my week", "ibiko");
        String page = book.current().id;
        ReplyJournal.note(dir, page, "ibiko", "Monday: write the post. Tuesday: send", 1000L, true);

        ReplyJournal.Entry e = ReplyJournal.pending(dir, 2000L);
        assertNotNull(e);
        assertEquals(page, e.page);
        String rest = ReplyJournal.missing(e.text, book.lastAnswerOf(e.page));
        assertTrue(book.replyOn(e.page, e.persona, ReplyJournal.restored(rest)));
        ChatBook again = new ChatBook(new File(dir, "chats.json"));
        String said = again.current().messages.get(again.current().messages.size() - 1).body;
        assertTrue(said, said.contains("Tuesday: send") && said.contains("stopped before it finished"));
        assertEquals(java.util.Collections.singletonList("Continue"), ReplyButtons.split(said).buttons); // a tap goes on

        ReplyJournal.clear(dir);
        assertNull(ReplyJournal.pending(dir, 3000L));
    }

    @Test
    public void anOldOrFinishedReplyIsNotBroughtBack() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("journal").toFile();
        ReplyJournal.note(dir, "p", "ibiko", "Hello there", 0L, true);
        assertNull(ReplyJournal.pending(dir, 25L * 3600 * 1000));
        assertEquals("", ReplyJournal.missing("Hello there", "Hello there"));
    }

    @Test
    public void aDecisionQuestionComesBackWithItsChoices() {
        String back = ReplyJournal.restored("Shall I post it tonight or tomorrow?\n[buttons: Tonight | Tomorrow]");
        assertEquals(java.util.Arrays.asList("Tonight", "Tomorrow"), ReplyButtons.split(back).buttons);
        assertTrue(back, !back.contains("stopped"));
    }

    @Test
    public void workStoppedBeforeAnyWordComesBackWithContinue() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("journal").toFile();
        ReplyJournal.started(dir, "p", "ibiko", 1000L);
        ReplyJournal.Entry e = ReplyJournal.pending(dir, 2000L);
        assertNotNull(e);
        assertTrue(e.at < ReplyJournal.BOOT); // from a run before this one
        String back = ReplyJournal.restored(ReplyJournal.missing(e.text, null));
        assertTrue(back, back.contains("before it could answer"));
        assertEquals(java.util.Collections.singletonList("Continue"), ReplyButtons.split(back).buttons);
    }
}
