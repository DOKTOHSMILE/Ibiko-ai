package ai.ibiko.brain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.Arrays;
import org.junit.Test;

public class PostTextTest {
    @Test
    public void aPictureIsReadOffTheCode() {
        String[] p = PostText.picture("post on facebook with an image of the Nigerian flag: Democracy in Nigeria. Since 1999.");
        assertEquals("post on facebook: Democracy in Nigeria. Since 1999.", p[0]);
        assertEquals("the Nigerian flag", p[1]);
        assertEquals("", PostText.picture("post on facebook: no picture here")[1]);
    }

    @Test
    public void theParagraphsWrittenInTheChatAreKept() {
        String chat = "Here's a draft you can post:\n---\nDemocracy in Nigeria: the good and the unfinished.\n"
                + "Since 1999 Nigeria has held seven general elections.\n\nWhat do you think?\n---\nWant changes?";
        String flat = "Democracy in Nigeria: the good and the unfinished. Since 1999 Nigeria has held seven general elections. What do you think?";
        assertEquals("Democracy in Nigeria: the good and the unfinished.\nSince 1999 Nigeria has held seven general elections.\n\nWhat do you think?",
                PostText.paragraphs(flat, Arrays.asList("Posting it now.", chat)));
        assertEquals(flat, PostText.paragraphs(flat, Arrays.asList("something else entirely")));
    }

    @Test
    public void theSamePostIsOnePostWhateverItsSpacing() {
        assertEquals(PostText.key("facebook", "Hello  there\nfriends"), PostText.key("facebook", "hello there friends"));
        assertNotEquals(PostText.key("facebook", "Hello"), PostText.key("x", "Hello"));
    }
}
