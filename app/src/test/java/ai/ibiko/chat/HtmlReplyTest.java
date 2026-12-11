package ai.ibiko.chat;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A reply that is a whole HTML page or a picture is a reply, not a tool call. */
public class HtmlReplyTest {
    @Test
    public void pagesAreNotTools() {
        assertEquals(-1, ReplyText.toolStart("<html><body>Hi</body></html>"));
        assertEquals(-1, ReplyText.toolStart("<svg viewBox='0 0 1 1'></svg>"));
        assertEquals(-1, ReplyText.toolStart("<!DOCTYPE html><html></html>"));
        assertEquals(0, ReplyText.toolStart("<read_file path='a'>"));
    }
}
