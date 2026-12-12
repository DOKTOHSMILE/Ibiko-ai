package ai.ibiko.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;

/** A chat with no real title gets one from what it is about; a name the person gave stays. */
public class ChatTitlerTest {
    @Test
    public void aNewChatIsTitledFromItsContext() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("titles").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        ChatBook.Section s = book.open("New chat", "ibiko");
        book.add("user", "text", "Hi, can you help me price my used laptops for resale in Sapele?", "ibiko");
        assertFalse("not answered yet", ChatTitler.wanted(s));
        book.reply("ibiko", "Sure. Tell me the models and their condition.");
        assertTrue(ChatTitler.wanted(s));
        assertTrue(ChatTitler.prompt(s).contains("price my used laptops"));
        assertEquals("Price my used laptops for resale", ChatTitler.fallback(s));
        assertEquals("Pricing used laptops for resale", ChatTitler.clean("Title: \"Pricing used laptops for resale.\""));
        assertTrue(book.retitle(s.id, "Pricing used laptops for resale"));
        assertFalse("titled once", ChatTitler.wanted(s));
        ChatBook again = new ChatBook(new File(dir, "chats.json"));
        assertEquals("Pricing used laptops for resale", again.current().title);
        assertTrue(again.current().titled);
    }

    @Test
    public void aNameTheyGaveOrACampaignNameStays() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("titles").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        ChatBook.Section campaign = book.open("Shoe sale week", "ibiko");
        assertTrue(campaign.named);
        ChatBook.Section s = book.open("New chat", "ibiko");
        book.add("user", "text", "hello", "ibiko");
        book.rename(s.id, "My notes");
        assertFalse(book.retitle(s.id, "Something else"));
        assertEquals("My notes", s.title);
    }

    @Test
    public void aFirstMessageOfOnlyPunctuationHasNoTitle() {
        ChatBook.Section s = new ChatBook.Section("t", "Chat", "");
        s.messages.add(new ChatBook.Message("user", "text", "---", ""));
        assertEquals("", ChatTitler.fallback(s));
    }
}
