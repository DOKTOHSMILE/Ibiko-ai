package ai.ibiko.chat;

import android.content.Context;
import android.text.Spanned;
import android.widget.TextView;
import io.noties.markwon.AbstractMarkwonPlugin;
import io.noties.markwon.Markwon;
import io.noties.markwon.core.MarkwonTheme;
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin;
import io.noties.markwon.ext.tables.TablePlugin;
import io.noties.markwon.ext.tasklist.TaskListPlugin;

/**
 * A reply's Markdown drawn by Markwon (Apache 2.0): headings, bold, italic, strikethrough, code, quotes, links,
 * numbered and bulleted lists (nested), task lists and tables. Null when it can't, and the chat's own marks
 * ({@link ReplyMarks}) are used instead.
 */
public final class ChatMarkdown {
    /** Longer replies than this are shown as they are, with only their addresses coloured ({@link ReplyMarks}). */
    public static final int LONGEST = 16000;
    private static Markwon markwon;

    private ChatMarkdown() {
    }

    static synchronized Markwon of(Context c) {
        if (markwon == null) {
            Context app = c.getApplicationContext();
            markwon = Markwon.builder(app)
                    .usePlugin(new AbstractMarkwonPlugin() {
                        @Override
                        public void configureTheme(MarkwonTheme.Builder t) {
                            t.linkColor(0xFF8AB4F8).blockQuoteColor(0xFF5F6670).codeTextColor(0xFFD7BA7D)
                                    .codeBackgroundColor(0x22FFFFFF).codeBlockTextColor(0xFFD7BA7D)
                                    .codeBlockBackgroundColor(0x22FFFFFF).headingBreakHeight(0)
                                    .headingTextSizeMultipliers(new float[] {1.3f, 1.2f, 1.12f, 1.06f, 1f, 1f});
                        }
                    })
                    .usePlugin(StrikethroughPlugin.create())
                    .usePlugin(TablePlugin.create(app))
                    .usePlugin(TaskListPlugin.create(app))
                    .build();
        }
        return markwon;
    }

    /** The reply drawn, its LaTeX maths made readable first ({@link MathText}); null when it is too long or unreadable. */
    public static Spanned render(Context c, String text) {
        if (text == null || text.isEmpty() || text.length() > LONGEST) {
            return null;
        }
        try {
            return of(c).toMarkdown(MathText.readable(text));
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    /** Shows {@code text} in {@code view}, letting tables lay themselves out to the view's width. */
    public static void show(TextView view, CharSequence text) {
        if (text instanceof Spanned) {
            try {
                of(view.getContext()).setParsedMarkdown(view, (Spanned) text);
                return;
            } catch (RuntimeException e) {
                // shown plainly below
            }
        }
        view.setText(text);
    }
}
