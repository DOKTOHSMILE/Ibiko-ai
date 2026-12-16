package ai.ibiko.social;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Facebook's pages load as text only (no pictures fetched) for speed; other networks load as they are. */
public class TextOnlyFacebookTest {
    @Test
    public void facebookLoadsWithoutPictures() {
        assertTrue(SocialWeb.textOnly(Platform.FACEBOOK));
        assertFalse(SocialWeb.textOnly(Platform.X));
    }
}
