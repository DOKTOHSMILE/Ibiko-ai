package ai.ibiko.main;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

public class DataMeterTest {
    @Test
    public void addsGrowthToTheDayAndSurvivesARestart() {
        String m = DataMeter.update("", 5_000, "20261215"); // the first reading only sets the start
        assertEquals(0, DataMeter.sum(m, Arrays.asList("20261215")));
        m = DataMeter.update(m, 8_000, "20261215");
        m = DataMeter.update(m, 9_000, "20261216");
        m = DataMeter.update(m, 400, "20261216"); // the phone restarted: its count began again at 0
        assertEquals(3_000, DataMeter.sum(m, Arrays.asList("20261215")));
        assertEquals(1_400, DataMeter.sum(m, Arrays.asList("20261216")));
        assertEquals(4_400, DataMeter.sum(m, Arrays.asList("20261216", "20261215", "20261214")));
    }

    @Test
    public void keepsTwoWeeks() {
        String m = DataMeter.update("", 0, "20261201");
        for (int d = 1; d <= 20; d++) {
            m = DataMeter.update(m, d * 100L, String.format("202612%02d", d));
        }
        assertEquals(0, DataMeter.sum(m, Arrays.asList("20261206")));
        assertEquals(100, DataMeter.sum(m, Arrays.asList("20261207")));
    }

    @Test
    public void sizesReadPlainly() {
        assertEquals("850 KB", DataMeter.size(850 * 1024));
        assertEquals("12.4 MB", DataMeter.size((long) (12.4 * 1024 * 1024)));
        assertEquals("1.5 GB", DataMeter.size(1536L * 1024 * 1024));
    }
}
