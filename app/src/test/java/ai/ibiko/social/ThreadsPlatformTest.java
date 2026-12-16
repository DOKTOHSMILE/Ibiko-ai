package ai.ibiko.social;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ThreadsPlatformTest {

    @Test
    public void threadsIsANetwork() {
        assertEquals(Platform.THREADS, Platform.named("Threads"));
        assertTrue(Platform.THREADS.owns("https://www.threads.com/@shop/post/abc"));
        assertTrue(Platform.THREADS.owns("https://www.threads.net/@shop"));
        assertFalse(Platform.THREADS.owns("https://www.instagram.com/shop"));
        assertTrue(Platform.THREADS.signedIn("csrftoken=1; sessionid=abc"));
        assertEquals("https://www.threads.com/search?q=sapele%20land&serp_type=recent", Platform.THREADS.searchUrl("sapele land"));
    }

    @Test
    public void pictureAddressIsReadFromFacebook() {
        assertEquals("https://x.fbcdn.net/big.jpg",
                ApiPoster.imageUrl("{\"images\":[{\"source\":\"https://x.fbcdn.net/big.jpg\",\"width\":1080}]}"));
        assertEquals("", ApiPoster.imageUrl("{}"));
        assertTrue(ApiPoster.video(null) == false);
    }
}
