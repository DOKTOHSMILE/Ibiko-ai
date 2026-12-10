package ai.ibiko.chat;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.File;
import java.util.List;

/** The drawer lists each chat once: a copy of one above it, or a second empty chat, is left out. */
public class DistinctChatsTest {
    @Test
    public void copiesAreListedOnce() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("chats").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        book.add("user", "text", "/Plan a campaign for my shop", "ibiko");
        ChatBook.Section first = book.current();
        assertEquals("Plan a campaign for my shop", first.title); // no slash in front
        book.open("New chat", "ibiko");
        book.add("user", "text", "Plan a campaign for my shop", "ibiko");
        ChatBook.Section copy = book.current();
        book.open("New chat", "ibiko");
        book.open("New chat", "ibiko");
        List<ChatBook.Section> shown = ChatBook.distinct(book.groups(), null);
        assertEquals("one of the two copies, one empty chat", 2, shown.size());
        List<ChatBook.Section> onScreen = ChatBook.distinct(book.groups(), first.group);
        assertEquals(true, onScreen.contains(first)); // the chat on screen is always listed
        assertEquals(false, onScreen.contains(copy));
    }
}
