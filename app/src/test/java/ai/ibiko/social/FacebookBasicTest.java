package ai.ibiko.social;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FacebookBasicTest {
    @Test
    public void theHtmlOnlySiteIsKnownByItsPlainPostForm() {
        assertTrue(FacebookBasic.basic("<form method=\"post\" action=\"/composer/mbasic/?av=1\"><textarea name=\"xc_message\"></textarea>"));
        assertTrue(FacebookBasic.basic("<div id=\"m_news_feed_stream\">"));
        assertTrue(FacebookBasic.basic("<input type=\"submit\" name=\"view_post\" value=\"Post\">"));
    }

    @Test
    public void theScriptedAppAndErrorsAreNot() {
        assertFalse(FacebookBasic.basic("<title>Facebook - log in or sign up</title><div>Loading...</div><script src=x>"));
        assertFalse(FacebookBasic.basic("Facebook is not available on this browser"));
        assertFalse(FacebookBasic.basic(""));
        assertFalse(FacebookBasic.basic(null));
    }

    @Test
    public void simpleBrowsersAreTriedSmallTecnoPhonesFirst() {
        assertTrue(FacebookBasic.BROWSERS[0].startsWith("TECNO"));
        for (String ua : FacebookBasic.BROWSERS) {
            assertFalse(ua.contains("Chrome/")); // a full browser gets the app that needs scripts
        }
    }
}
