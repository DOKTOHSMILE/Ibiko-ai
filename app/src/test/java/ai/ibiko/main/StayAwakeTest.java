package ai.ibiko.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StayAwakeTest {
    @Test
    public void tecnoInfinixAndItelShareTheirSteps() {
        assertEquals("transsion", StayAwake.family("TECNO"));
        assertEquals("transsion", StayAwake.family("INFINIX MOBILITY LIMITED"));
        assertEquals("transsion", StayAwake.family("itel"));
        assertEquals("xiaomi", StayAwake.family("Xiaomi"));
        assertEquals("pixel", StayAwake.family("Google"));
        assertEquals("oppo", StayAwake.family("realme"));
        assertEquals("huawei", StayAwake.family("HONOR"));
        assertEquals("other", StayAwake.family("Fairphone"));
        assertEquals("other", StayAwake.family(null));
    }

    @Test
    public void tecnoStepsNameAutoStartAndPowerSaving() {
        String all = String.join("\n", StayAwake.steps("transsion"));
        assertTrue(all.contains("Auto-start management"));
        assertTrue(all.contains("power saving management"));
        assertTrue(all.contains("lock"));
    }

    @Test
    public void everyFamilyHasStepsAndAName() {
        for (String f : new String[]{"transsion", "xiaomi", "samsung", "oneplus", "oppo", "vivo", "huawei", "motorola", "asus",
                "sony", "meizu", "rugged", "nokia", "pixel", "other"}) {
            assertTrue(f, StayAwake.steps(f).length >= 2);
            assertTrue(f, !StayAwake.label(f).isEmpty());
        }
    }

    @Test
    public void asksOnceOnStrictPhonesAndAgainAfterLatePosts() {
        assertTrue(StayAwake.shouldAsk(true, "transsion", 0, 0));
        assertTrue(StayAwake.shouldAsk(false, "pixel", 0, 0));
        assertFalse(StayAwake.shouldAsk(true, "pixel", 0, 0));
        assertFalse(StayAwake.shouldAsk(false, "transsion", 100, 50));
        assertTrue(StayAwake.shouldAsk(true, "transsion", 100, 200));
    }
}
