package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Tiles side by side are the same size whatever their words: every line stays one line. */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w320dp-h640dp-xhdpi")
public class EvenTilesTest {
    @Test
    public void tilesInARowMatch() {
        Activity a = Robolectric.buildActivity(Activity.class).create().get();
        Ui.init(a);
        LinearLayout row = Cards.row(a,
                Cards.statTile(a, "Posted", "3", "this week"),
                Cards.statTile(a, "Sold", "₦1,250,000", "12 sales from three campaigns"),
                Cards.statTile(a, "Typical delay", "–", null));
        int width = Ui.dp(a, 300);
        row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, width, row.getMeasuredHeight());
        View first = row.getChildAt(0);
        for (int i = 0; i < row.getChildCount(); i++) {
            LinearLayout tile = (LinearLayout) row.getChildAt(i);
            assertEquals("same height", first.getHeight(), tile.getHeight());
            assertEquals("same width", first.getWidth(), tile.getWidth(), 1);
            assertEquals("label, number and note in every tile", 3, tile.getChildCount());
            for (int j = 0; j < tile.getChildCount(); j++) {
                assertEquals("one line", 1, ((TextView) tile.getChildAt(j)).getMaxLines());
            }
        }
    }
}
