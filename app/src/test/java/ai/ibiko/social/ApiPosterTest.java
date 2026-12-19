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
        ApiPoster.Sent detail = ApiPoster.xSaid("400", "{\"errors\":[{\"detail\":\"One or more parameters was invalid.\"}]}");
        assertFalse(detail.ok);
        assertTrue(detail.why, detail.why.contains("parameters was invalid"));
    }

    @Test
    public void xUploadsThroughTheCurrentEndpoints() {
        assertEquals("https://api.x.com/2/media/upload/initialize", ApiPoster.xInitUrl());
        assertEquals("https://api.x.com/2/media/upload/1880/append", ApiPoster.xAppendUrl("1880"));
        assertEquals("https://api.x.com/2/media/upload/1880/finalize", ApiPoster.xFinalizeUrl("1880"));
        assertTrue(ApiPoster.xStatusUrl("1880").contains("command=STATUS") && ApiPoster.xStatusUrl("1880").contains("media_id=1880"));
        assertFalse(ApiPoster.xInitUrl().contains("upload.twitter.com"));
        String body = ApiPoster.xInitBody("video/mp4", 1048576, "tweet_video");
        assertTrue(body, body.contains("\"media_type\":\"video/mp4\"") && body.contains("\"total_bytes\":1048576")
                && body.contains("\"media_category\":\"tweet_video\""));
        assertEquals("tweet_video", ApiPoster.xCategory("clip.mp4"));
        assertEquals("tweet_gif", ApiPoster.xCategory("loop.GIF"));
        assertEquals("tweet_image", ApiPoster.xCategory("poster.jpg"));
        assertEquals("1880028106020515840", ApiPoster.mediaId("{\"data\":{\"id\":\"1880028106020515840\",\"media_key\":\"13_1880028106020515840\"}}"));
        assertEquals("", ApiPoster.mediaId("{\"data\":{\"id\":\"not-a-number\"}}"));
        assertEquals("", ApiPoster.xProcess("{\"data\":{\"id\":\"1880\",\"expires_after_secs\":86400}}"));
        assertEquals(null, ApiPoster.xProcess("{\"data\":{\"processing_info\":{\"state\":\"pending\",\"check_after_secs\":5}}}"));
        assertEquals(5, ApiPoster.xWait("{\"data\":{\"processing_info\":{\"state\":\"pending\",\"check_after_secs\":5}}}"));
        String refused = ApiPoster.xProcess("{\"data\":{\"processing_info\":{\"state\":\"failed\",\"error\":{\"message\":\"Unsupported video\"}}}}");
        assertTrue(refused, refused.contains("Unsupported video"));
        assertTrue(ApiPoster.xTooBig("tweet_image", 6L * 1024 * 1024).contains("5 MB"));
        assertEquals("", ApiPoster.xTooBig("tweet_image", 1000));
        assertEquals("", ApiPoster.xTooBig("tweet_video", 20L * 1024 * 1024));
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
