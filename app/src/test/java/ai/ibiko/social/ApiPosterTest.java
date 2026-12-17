package ai.ibiko.social;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ApiPosterTest {
    @Test
    public void facebookGivesThePostsOwnLink() {
        ApiPoster.Sent s = ApiPoster.facebookSaid("200", "{\"id\":\"555\",\"post_id\":\"111_222\"}");
        assertTrue(s.ok);
        assertEquals("https://www.facebook.com/111_222", s.url);
        assertEquals("https://www.facebook.com/111_333", ApiPoster.facebookSaid("200", "{\"id\":\"111_333\"}").url);
        ApiPoster.Sent no = ApiPoster.facebookSaid("400", "{\"error\":{\"message\":\"Invalid OAuth access token.\"}}");
        assertFalse(no.ok);
        assertTrue(no.why, no.why.contains("Invalid OAuth"));
        assertFalse(ApiPoster.facebookSaid("502", "<html>bad gateway</html>").ok);
    }

    @Test
    public void xGivesThePostsOwnLink() {
        ApiPoster.Sent s = ApiPoster.xSaid("201", "{\"data\":{\"id\":\"1800\",\"text\":\"hi\"}}");
        assertTrue(s.ok);
        assertEquals("https://x.com/i/web/status/1800", s.url);
        ApiPoster.Sent no = ApiPoster.xSaid("403", "{\"title\":\"Forbidden\",\"detail\":\"You are not permitted to perform this action.\"}");
        assertFalse(no.ok);
        assertTrue(no.why, no.why.contains("not permitted"));
    }

    @Test
    public void aPersonalTokenIsSwappedForThePagesOwn() {
        assertEquals("EAAPage", ApiPoster.pageTokenFrom("200", "{\"access_token\":\"EAAPage\",\"id\":\"103011192061106\"}"));
        assertEquals("", ApiPoster.pageTokenFrom("200", "{\"id\":\"103011192061106\"}"));
        assertEquals("", ApiPoster.pageTokenFrom("400", "{\"error\":{\"message\":\"(#100) Tried accessing nonexisting field\"}}"));
        ApiPoster.Sent no = ApiPoster.facebookSaid("403", "{\"error\":{\"message\":\"(#200) The permission(s) publish_actions are not"
                + " available. It has been deprecated.\",\"code\":200}}");
        assertFalse(no.ok);
        assertTrue(no.why, no.why.contains("personal (user) token") && no.why.contains("tick your Page"));
        assertEquals("no second, contradicting hint", "", ai.ibiko.social.campaign.Fix.hint(no.why));
    }

    @Test
    public void aVideoIsNotSentAsAPhoto() {
        assertEquals("video/mp4", ApiPoster.mimeOf("clip.mp4"));
        assertEquals("video/mp4", ApiPoster.mimeOf("CLIP.M4V"));
        assertEquals("video/quicktime", ApiPoster.mimeOf("take.mov"));
        assertEquals("video/webm", ApiPoster.mimeOf("take.webm"));
        assertEquals("video/3gpp", ApiPoster.mimeOf("take.3gp"));
        assertEquals("image/png", ApiPoster.mimeOf("shot.png"));
        assertEquals("image/jpeg", ApiPoster.mimeOf("shot.jpg"));
        assertEquals("https://www.facebook.com/watch/?v=998877", ApiPoster.watchUrl("https://www.facebook.com/998877"));
        assertEquals("998877", ApiPoster.graphId("https://www.facebook.com/998877"));
        assertEquals("998877", ApiPoster.graphId("https://www.facebook.com/watch/?v=998877"));
    }
}
