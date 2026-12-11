package ai.ibiko.social.campaign;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PictureSanitizerTest {
    @Test
    public void handlersWithoutASpaceAreTakenOut() {
        String h = CampaignPlanner.picture("<html><body><svg/onload=alert(1)><img src=x\"onerror='x()'><div>ok</div></body></html>");
        assertFalse(h, h.toLowerCase().contains("onload"));
        assertFalse(h, h.toLowerCase().contains("onerror"));
        assertTrue(h.contains("<div>ok</div>"));
    }
}
