package ai.ibiko.social.campaign;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import java.util.Collections;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Campaign work uses the app's own provider order; a provider that fails rests, as it does for the chat. */
@RunWith(RobolectricTestRunner.class)
public class SharedBrainTest {
    @Test
    public void noProvidersMeansNoAnswerFromTheOrder() {
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(CampaignStudio.usable(c).isEmpty());
        assertNull(CampaignStudio.ordered(c, Collections.<ai.ibiko.llm.Providers>emptyList(), "s", "p", 10, 0));
    }
}
