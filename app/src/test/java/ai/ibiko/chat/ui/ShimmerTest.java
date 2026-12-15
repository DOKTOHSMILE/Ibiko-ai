package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

/** The loading animation while campaign pictures are made: a shimmering card, the step now, and the keep-open notice. */
@RunWith(RobolectricTestRunner.class)
public class ShimmerTest {
    @Test
    public void theWorkingCardShowsTheStepTheNoticeAndShimmeringTiles() {
        Activity a = Robolectric.buildActivity(Activity.class).create().start().resume().visible().get();
        Ui.init(a);
        LinearLayout card = Shimmer.working(a, "Planning your campaign…");
        a.setContentView(card);
        TextView line = card.findViewWithTag("working_line");
        assertEquals("Planning your campaign…", line.getText().toString());
        TextView notice = card.findViewWithTag("working_notice");
        assertNotNull(notice);
        assertTrue(notice.getText().toString().startsWith("Please keep Ibiko open"));
        Shimmer.step(card, "Designing your pictures…");
        assertEquals("Designing your pictures…", line.getText().toString());
        int tiles = 0;
        for (int i = 0; i < card.getChildCount(); i++) {
            if (card.getChildAt(i) instanceof LinearLayout) {
                LinearLayout row = (LinearLayout) card.getChildAt(i);
                for (int k = 0; k < row.getChildCount(); k++) {
                    if (row.getChildAt(k) instanceof Shimmer) {
                        tiles++;
                    }
                }
            }
        }
        assertEquals(3, tiles);
    }

    @Test
    public void aPicturePlaceholderSaysWhatItWaitsFor() {
        Activity a = Robolectric.buildActivity(Activity.class).create().start().resume().visible().get();
        Ui.init(a);
        FrameLayout f = Shimmer.card(a, "Drawing the picture…", 160);
        a.setContentView(f);
        assertEquals("Drawing the picture…", f.getContentDescription().toString());
        assertTrue(f.getChildAt(0) instanceof Shimmer);
    }
}
