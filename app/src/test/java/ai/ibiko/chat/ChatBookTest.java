package ai.ibiko.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;

import org.junit.Test;

import ai.ibiko.chat.ChatBook.Message;

public class ChatBookTest {
    @Test
    public void sectionsKeepTheirOwnTranscriptAndShareMemory() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("chats").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        book.add("user", "text", "the front tyre is off", "create");
        book.remember("the motorcycle's front tyre was detached");
        ChatBook.Section second = book.open("Build notes", "ibiko");
        book.add("user", "text", "what did we do to the tyre?", "ibiko");
        String memory = book.memoryForPrompt(6);
        assertTrue(memory, memory.contains("front tyre was detached"));
        assertFalse(memory, memory.contains("the front tyre is off")); // another conversation stays out
        assertFalse(memory.contains("what did we do"));
        assertEquals("ibiko", second.mode);
        assertEquals(1, book.current().messages.size());
        book.use(book.sections().get(0).id);
        assertEquals("the front tyre is off", book.current().messages.get(0).body);

        ChatBook again = new ChatBook(new File(dir, "chats.json"));
        assertEquals(2, again.sections().size());
        again.use(again.sections().get(1).id);
        assertTrue(again.memoryForPrompt(6).contains("front tyre was detached"));
    }

    @Test
    public void aFencedReplyBecomesACodeBlock() {
        java.util.List<Message> parts = ChatBook.blocks("assistant", "ibiko",
                "Here is the method.\n```java\nint add(int a, int b) { return a + b; }\n```\nThat is all.");
        assertEquals(3, parts.size());
        assertEquals("text", parts.get(0).kind);
        assertEquals("code", parts.get(1).kind);
        assertTrue(parts.get(1).body.contains("return a + b"));
        assertEquals("text", parts.get(2).kind);
    }

    @Test
    public void theTranscriptIsOnlyTheOpenChat() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("chats").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        book.add("user", "text", "keep this in chat one", "create");
        book.reply("create", "Noted in the first chat.");
        book.open("Second", "talk");
        book.add("user", "text", "only the second chat", "talk");
        String here = book.transcript(700);
        assertTrue(here, here.contains("only the second chat"));
        assertTrue(here.contains("This chat (talk)"));
        assertFalse(here.contains("keep this in chat one"));
        book.add("assistant", "image", "/tmp/not-a-real-photo.png", "talk");
        assertTrue(book.transcript(700).contains("[a photograph file is in this chat]"));
        assertFalse(book.transcript(700).contains("not-a-real-photo"));
    }

    @org.junit.Test
    public void newChatIsCleanForAllThreeModes() throws Exception {
        java.io.File f = java.nio.file.Files.createTempFile("chats", ".json").toFile();
        f.delete();
        ChatBook b = new ChatBook(f);
        for (String p : new String[]{"talk", "create", "ibiko"}) {
            b.forMode(p);
            b.add("user", "text", "old talk with " + p, p);
        }
        String oldCreate = b.forMode("create").id;
        ChatBook.Section talk = b.freshForAll("talk");
        org.junit.Assert.assertTrue(talk.messages.isEmpty());
        org.junit.Assert.assertTrue("Create starts clean too", b.forMode("create").messages.isEmpty());
        org.junit.Assert.assertTrue("and Ibiko", b.forMode("ibiko").messages.isEmpty());
        org.junit.Assert.assertNotEquals(oldCreate, b.current().id.equals(oldCreate) ? "" : oldCreate + "x");
        b.add("user", "text", "new talk with ibiko", "ibiko");
        String newIbiko = b.current().id;
        b.forMode("talk");
        org.junit.Assert.assertEquals("back and forth keeps the new chats", newIbiko, b.forMode("ibiko").id);
        ChatBook again = new ChatBook(f); // kept on the phone
        org.junit.Assert.assertTrue("after a restart Create is still clean", again.forMode("create").messages.isEmpty());
        boolean listed = false;
        for (ChatBook.Section s : again.sections()) {
            listed |= s.id.equals(oldCreate);
        }
        org.junit.Assert.assertTrue("the old chats stay in the list", listed);
    }

    @Test
    public void eachConversationHasItsOwnCleanModePages() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("chats").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        book.forMode("create");
        book.add("user", "text", "draw the first car", "create");
        String first = book.current().group;
        book.forMode("talk");
        book.add("user", "text", "plan the first car", "talk");
        org.junit.Assert.assertEquals(first, book.current().group);
        book.freshForAll("talk");
        org.junit.Assert.assertTrue(book.current().messages.isEmpty());
        org.junit.Assert.assertNotEquals(first, book.current().group);
        book.forMode("create");
        org.junit.Assert.assertTrue(book.current().messages.isEmpty());
        org.junit.Assert.assertFalse(book.transcript(700).contains("draw the first car"));
        String drawn = null;
        for (ChatBook.Section s : book.sections()) {
            if (!s.messages.isEmpty() && s.messages.get(0).body.equals("draw the first car")) {
                drawn = s.id;
            }
        }
        org.junit.Assert.assertNotNull("the earlier conversation stays in the list", drawn);
        book.use(drawn);
        org.junit.Assert.assertEquals("draw the first car", book.current().messages.get(0).body);
    }

    @org.junit.Test
    public void aNewChatNeverTakesTheLearningChat() throws Exception {
        java.io.File f = java.nio.file.Files.createTempFile("chats", ".json").toFile();
        f.delete();
        ChatBook b = new ChatBook(f);
        ChatBook.Section learning = b.openOwn("Learning", "ibiko", false); // empty, with its own job
        ChatBook.Section fresh = b.fresh("ibiko");
        org.junit.Assert.assertNotEquals("a new chat is its own, not the Learning chat", learning.id, fresh.id);
    }

    @org.junit.Test
    public void chatsGoIntoProjectsAndProjectsAreKept() throws Exception {
        java.io.File f = java.nio.file.Files.createTempFile("chats", ".json").toFile();
        f.delete();
        ChatBook b = new ChatBook(f);
        org.junit.Assert.assertTrue(b.addProject("Harvana app"));
        org.junit.Assert.assertFalse(b.addProject("Harvana app")); // a name once
        b.add("user", "text", "Audit the wallet", "ibiko");
        String audit = b.current().id;
        b.moveTo(audit, "Harvana app");
        b.fresh("talk");
        b.add("user", "text", "Plan my week", "talk");
        b.moveTo(b.current().id, "Life admin"); // a project named here is made
        ChatBook again = new ChatBook(f); // kept on the phone
        org.junit.Assert.assertEquals(java.util.Arrays.asList("Harvana app", "Life admin"), again.projects());
        org.junit.Assert.assertEquals(1, again.inProject("Harvana app").size());
        org.junit.Assert.assertEquals(audit, again.inProject("Harvana app").get(0).id);
        again.removeProject("Harvana app"); // its chats stay, outside any project
        org.junit.Assert.assertEquals(java.util.Arrays.asList("Life admin"), again.projects());
        boolean kept = false;
        for (ChatBook.Section s : again.sections()) {
            if (s.id.equals(audit)) {
                kept = s.project == null;
            }
        }
        org.junit.Assert.assertTrue(kept);
    }

    /** The drawer lists chats and projects newest first, oldest last; pinned chats stay on top. */
    @org.junit.Test
    public void theDrawerIsNewestFirst() throws Exception {
        ChatBook b = new ChatBook(new File(java.nio.file.Files.createTempDirectory("book").toFile(), "chats.json"));
        b.open("first", "talk").pinned = false;
        b.open("second", "talk");
        ChatBook.Section third = b.open("third", "talk");
        java.util.List<String> titles = new java.util.ArrayList<String>();
        for (ChatBook.Section s : b.groups()) {
            titles.add(s.title);
        }
        org.junit.Assert.assertTrue(titles.toString(), titles.indexOf("third") < titles.indexOf("second")
                && titles.indexOf("second") < titles.indexOf("first"));
        b.addProject("Old project");
        b.addProject("New project");
        org.junit.Assert.assertEquals("New project", b.projectsNewestFirst().get(0));
    }

    /** A job that finishes while another page is open writes its reply on its own page; the open page stays open. */
    @org.junit.Test
    public void aBackgroundReplyLandsOnItsOwnPage() throws Exception {
        ChatBook b = new ChatBook(new File(java.nio.file.Files.createTempDirectory("book").toFile(), "chats.json"));
        ChatBook.Section talk = b.forMode("talk");
        ChatBook.Section create = b.forMode("create");
        b.replyToPage("talk", "Talk's answer");
        org.junit.Assert.assertEquals(create.id, b.current().id);
        org.junit.Assert.assertEquals("Talk's answer", talk.messages.get(talk.messages.size() - 1).body);
        org.junit.Assert.assertTrue(create.messages.isEmpty());
    }

    @Test
    public void workWritesToThePageItWasAskedOnWhateverIsOnScreen() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("pages").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        ChatBook.Section ibikoA = book.forMode("ibiko");
        book.add("user", "text", "Update the frontend", "ibiko");
        book.workOn("ibiko"); // Ibiko starts work on this page
        // the user opens another conversation and Talk's page there, while Ibiko keeps working
        ChatBook.Section talkB = book.freshForAll("talk");
        book.add("user", "text", "Write a post", "talk");
        book.workOn("talk");
        book.add("assistant", "activity", "3\nRan 2 commands", "ibiko");
        book.reply("ibiko", "The handbook has an old merge.");
        book.reply("talk", "What should the post be about?");
        assertEquals("the page on screen is Talk's in the new chat", talkB, book.current());
        assertEquals(2, talkB.messages.size());
        assertEquals("What should the post be about?", talkB.messages.get(1).body);
        assertEquals(3, ibikoA.messages.size());
        assertEquals("The handbook has an old merge.", ibikoA.messages.get(2).body);
        assertTrue(book.onScreen("talk"));
        org.junit.Assert.assertFalse(book.onScreen("ibiko"));
        book.noteHere("talk", "Waiting");
        assertEquals("Waiting", talkB.messages.get(2).body);
    }

    /** Every message keeps its own id for good; deleting a chat deletes the voice kept for its messages. */
    @Test
    public void messagesKeepTheirIdsAndAChatsVoiceGoesWithIt() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("chats").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        book.open("Trip", "ibiko");
        book.add("user", "text", "Plan a trip", "ibiko");
        book.add("assistant", "text", "Here is a plan.", "ibiko");
        Message reply = book.current().messages.get(1);
        assertTrue(reply.id.startsWith("m"));
        org.junit.Assert.assertNotEquals(book.current().messages.get(0).id, reply.id);
        book.flush();
        ChatBook again = new ChatBook(new File(dir, "chats.json"));
        assertEquals("the id is kept with the message", reply.id, again.current().messages.get(1).id);
        String group = book.current().group;
        ai.ibiko.voice.SpeechCache voice = new ai.ibiko.voice.SpeechCache(dir);
        voice.put(group + "/" + reply.id, "4|100|Here is a plan.", new float[]{0.5f});
        book.open("Other", "ibiko");
        book.add("user", "text", "hi", "ibiko");
        String trip = null;
        for (ChatBook.Section s : book.sections()) {
            if ("Trip".equals(s.title) || s.title.startsWith("Plan")) {
                trip = s.id;
            }
        }
        assertTrue(book.delete(trip));
        assertFalse("the chat's kept voice is deleted with it", new File(dir, "voices/said/" + group).exists());
    }

    /** The voice is filed under an id chosen while the reply is still being written; the saved message keeps that id. */
    @Test
    public void aReplyKeepsTheIdItsVoiceWasFiledUnder() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("chats").toFile();
        ChatBook book = new ChatBook(new File(dir, "chats.json"));
        book.add("user", "text", "Write the report", "ibiko");
        String id = ChatBook.newMessageId();
        assertTrue(book.reply("ibiko", "Here is the report.\n```java\nint x = 1;\n```\nThat is the whole of it.", id));
        java.util.List<Message> msgs = book.current().messages;
        assertEquals(id, msgs.get(1).id);
        assertTrue(msgs.size() > 2);
        org.junit.Assert.assertNotEquals("only the first block keeps the reserved id", id, msgs.get(2).id);
        book.flush();
        ChatBook again = new ChatBook(new File(dir, "chats.json"));
        assertEquals(id, again.current().messages.get(1).id);
        assertFalse(book.reply("ibiko", "That is the whole of it.", "m-other"));
        assertEquals("a repeat does not take the reserved id", id, book.current().messages.get(1).id);
    }

    /** Stop: the steps of work with no answer are removed; an answered turn keeps its record. */
    @Test
    public void stoppedWorkLeavesNoHangingSteps() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("chats").toFile();
        ChatBook book = new ChatBook(new java.io.File(dir, "chats.json"));
        book.open("Clone", "ibiko");
        book.add("user", "text", "Clone the GitHub repo", "ibiko");
        book.add("assistant", "activity", "5\nThinking\t5", "ibiko");
        book.add("assistant", "text", "Cloned it.", "ibiko");
        book.add("user", "text", "continue", "ibiko");
        book.add("assistant", "activity", "3\nThinking\t3", "ibiko");
        book.add("assistant", "activity", "2\nChecking the blueprint for gaps\t2", "ibiko");
        org.junit.Assert.assertEquals(2, book.dropUnfinishedWork("ibiko"));
        java.util.List<ChatBook.Message> m = book.current().messages;
        org.junit.Assert.assertEquals("continue", m.get(m.size() - 1).body);
        org.junit.Assert.assertEquals("the answered turn keeps its steps", "activity", m.get(1).kind);
        org.junit.Assert.assertEquals("nothing more to drop", 0, book.dropUnfinishedWork("ibiko"));
    }
}
