package ai.ibiko.agent;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** A step repeated as it counts up is one row in the process list, opening to each count. */
public class StepSeriesTest {
    @Test
    public void countingStepsAreOneRow() {
        List<String> words = new ArrayList<String>();
        words.add("Planning the campaign");
        words.add("Writing 28 posts");
        for (int n : new int[]{6, 12, 16, 22, 28}) {
            words.add("Writing posts: " + n + " of 28 ready to read");
        }
        for (int n = 1; n <= 11; n++) {
            words.add("Designing pictures " + n + " of 28");
        }
        List<String> titles = new ArrayList<String>();
        List<Long> secs = new ArrayList<Long>();
        for (int i = 0; i < words.size(); i++) {
            titles.add(null);
            secs.add(1L);
        }
        List<StepGroups.Group> g = StepGroups.fold(words, titles, secs);
        assertEquals(4, g.size()); // planning, "Writing 28 posts", the writing series, the pictures series
        assertEquals(StepGroups.Kind.OTHER, g.get(1).kind);
        assertEquals("Writing posts: 28 of 28 ready to read · 5 steps", g.get(2).label);
        assertEquals(StepGroups.Kind.SERIES, g.get(3).kind);
        assertEquals(11, g.get(3).items.size());
        assertEquals("Designing pictures 11 of 28 · 11 steps", g.get(3).label);
    }
}
