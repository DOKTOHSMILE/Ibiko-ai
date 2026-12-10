package ai.ibiko.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StayAwakeTest {
    @Test
    public void tecnoInfinixAndItelShareTheirSteps() {
        assertEquals("transsion", StayAwake.family("TECNO"));
        assertEquals("transsion", StayAwake.family("INFINIX MOBILITY LIMITED"));
        assertEquals("transsion", StayAwake.family("itel"));
        assertEquals("xiaomi", StayAwake.family("Xiaomi"));
        assertEquals("other", StayAwake.family("Google"));
        assertEquals("other", StayAwake.family(null));
    }

    @Test
    public void tecnoStepsNameAutoStartAndPowerSaving() {
        String all = String.join("\n", StayAwake.steps("transsion"));
        assertTrue(all.contains("Auto-start management"));
        assertTrue(all.contains("power saving management"));
        assertTrue(all.contains("lock"));
    }
}
