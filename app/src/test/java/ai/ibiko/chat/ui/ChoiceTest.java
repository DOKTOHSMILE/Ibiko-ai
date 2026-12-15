package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.widget.LinearLayout;

import org.robolectric.RuntimeEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Options look the same everywhere: a ring per row, the chosen one says so, a tap picks it. */
@RunWith(RobolectricTestRunner.class)
public class ChoiceTest {
    @Test
    public void theChosenRowIsMarkedAndATapPicksOne() {
        Context c = RuntimeEnvironment.getApplication();
        Ui.init(c);
        final int[] picked = {-1};
        LinearLayout list = Choice.list(c, new String[] {"Pictures · a designed picture", "Videos", "+ Add a business"}, 1,
                w -> picked[0] = w);
        assertEquals(3, list.getChildCount());
        assertTrue(list.getChildAt(1).getContentDescription().toString().endsWith("Selected"));
        assertTrue(list.getChildAt(0).getContentDescription().toString().endsWith("Not selected"));
        assertTrue(list.getChildAt(0).getContentDescription().toString().startsWith("Pictures. a designed picture"));
        assertEquals("Add a business", list.getChildAt(2).getContentDescription().toString());
        assertTrue(list.getChildAt(0).getMinimumHeight() >= Ui.dp(c, 48));
        list.findViewWithTag("choice_2").performClick();
        assertEquals(2, picked[0]);
    }
}
