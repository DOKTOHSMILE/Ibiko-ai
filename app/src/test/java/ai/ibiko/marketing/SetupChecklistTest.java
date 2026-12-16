package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import org.junit.Test;

public class SetupChecklistTest {
    @Test
    public void theNextStepIsTheFirstNotDone() {
        List<SetupChecklist.Item> l = SetupChecklist.of(true, false, true, false, false);
        assertEquals(2, SetupChecklist.done(l));
        assertEquals("product", SetupChecklist.next(l).key);
        assertNull(SetupChecklist.next(SetupChecklist.of(true, true, true, true, true)));
    }

    @Test
    public void theChosenLanguageLeadsTheVoice() {
        assertEquals("Standard English. Warm and funny", ai.ibiko.chat.ui.BusinessSetupActivity.voiceLine("Standard English", "Pidgin. Warm and funny")); // an old Pidgin voice is replaced
        assertEquals("Standard English", ai.ibiko.chat.ui.BusinessSetupActivity.voiceLine("Standard English", ""));
    }
}
