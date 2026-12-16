package ai.ibiko.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.text.Spanned;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** A reply's Markdown is drawn: lists, tables, bold, strikethrough and links, not their symbols. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ChatMarkdownTest {
    private final Context c = RuntimeEnvironment.getApplication();

    @Test
    public void markdownIsDrawnNotShownAsSymbols() {
        Spanned s = ChatMarkdown.render(c, "## Prices\n\n- **Rice** 50kg: ~~N80,000~~ N75,000\n- Beans\n\n1. Call us\n2. Pay");
        assertNotNull(s);
        String text = s.toString();
        assertFalse(text.contains("**") || text.contains("~~") || text.contains("##"));
        assertTrue(text.contains("Rice") && text.contains("N75,000") && text.contains("Pay"));
        assertEquals(1, s.getSpans(0, s.length(), io.noties.markwon.core.spans.StrongEmphasisSpan.class).length);
        assertEquals(1, s.getSpans(0, s.length(), io.noties.markwon.core.spans.HeadingSpan.class).length);
        assertEquals(2, s.getSpans(0, s.length(), io.noties.markwon.core.spans.BulletListItemSpan.class).length);
        assertEquals(2, s.getSpans(0, s.length(), io.noties.markwon.core.spans.OrderedListItemSpan.class).length);
    }

    @Test
    public void tablesAndLinksAreDrawn() {
        Spanned s = ChatMarkdown.render(c, "| Item | Price |\n|---|---|\n| Rice | N75,000 |\n\nSee [the guide](https://example.com/g).");
        assertNotNull(s);
        assertTrue(s.getSpans(0, s.length(), io.noties.markwon.ext.tables.TableRowSpan.class).length >= 2);
        assertEquals(1, s.getSpans(0, s.length(), android.text.style.URLSpan.class).length);
        assertFalse(s.toString().contains("|---|"));
    }

    @Test
    public void veryLongOrEmptyRepliesAreLeftToTheChatsOwnMarks() {
        assertNull(ChatMarkdown.render(c, ""));
        assertNull(ChatMarkdown.render(c, null));
        StringBuilder b = new StringBuilder();
        while (b.length() <= ChatMarkdown.LONGEST) {
            b.append("word ");
        }
        assertNull(ChatMarkdown.render(c, b.toString()));
    }
}
