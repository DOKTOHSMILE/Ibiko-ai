package ai.ibiko;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The widget's two lines. */
public class NeedsWidgetTest {
    @Test
    public void counts() {
        assertEquals("No posts waiting", NeedsWidget.posts(0));
        assertEquals("1 post to approve", NeedsWidget.posts(1));
        assertEquals("2 new leads", NeedsWidget.leads(2));
        assertEquals("No new leads", NeedsWidget.leads(0));
    }
}
