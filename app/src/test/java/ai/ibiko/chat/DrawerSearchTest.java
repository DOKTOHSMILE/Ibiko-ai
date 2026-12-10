package ai.ibiko.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/** Chats found by their words, how old a chat is, and a reply's questions answered in one form. */
public class DrawerSearchTest {
    @Test
    public void chatsAreFoundByTitleOrWords() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("search").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        book.add("user", "text", "price my used laptops", "ibiko");
        book.open("New chat", "ibiko");
        book.add("user", "text", "a poem about rain", "ibiko");
        book.reply("ibiko", "Rain on the tin roof in Sapele");
        assertEquals(1, book.search("laptops").size());
        assertEquals(1, book.search("tin SAPELE").size()); // every word, any case, in the answers too
        assertEquals(0, book.search("cars").size());
        assertTrue(book.lastActive(book.current()) > System.currentTimeMillis() - 60_000);
        assertEquals(0, ChatBook.timeOf("old-id"));
    }

    @Test
    public void severalQuestionsAreOneForm() {
        String reply = "Happy to build your campaign! A few things would help: who's your ideal customer (age, location)?"
                + " Which platforms should I focus on?\n- What's your goal number for chats?\n[buttons: Skip]";
        List<String> q = ReplyQuestions.of(reply);
        assertEquals(3, q.size());
        assertEquals("Which platforms should I focus on?", q.get(1));
        assertEquals("Which platforms should I focus on? Facebook and WhatsApp\nWhat's your goal number for chats? 50",
                ReplyQuestions.answered(q, Arrays.asList("", "Facebook and WhatsApp", "50")));
        assertEquals(0, ReplyQuestions.of("All done. Posts go out tomorrow.").size());
    }
}
