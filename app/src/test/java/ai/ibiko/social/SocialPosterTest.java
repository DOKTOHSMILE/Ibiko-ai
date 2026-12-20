package ai.ibiko.social;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Posting from the pilot's account: which networks, and the page steps (type, press Post once, confirm). */
public class SocialPosterTest {
    @Test
    public void facebookAndXArePostedDirectly() {
        assertEquals(Platform.FACEBOOK, SocialPoster.direct("facebook"));
        assertEquals(Platform.X, SocialPoster.direct("x"));
        assertNull("Instagram needs a photo: the app", SocialPoster.direct("instagram"));
    }

    @Test
    public void theScriptTypesPressesOnceAndConfirms() {
        String js = SocialPoster.script("facebook", "Success is a habit");
        assertTrue(js, js.contains("what.?s on your mind"));
        assertTrue(js, js.contains("execCommand('insertText'"));
        assertTrue("Post is pressed once with a real finger (stage 2), then stage 3 watches", js.contains("d.stage=3;d.btn=btn;if(xyP)return 'press:'+xyP"));
        assertTrue("the keyboard goes down before Post is found", js.contains("return 'kbdown'"));
        assertTrue("a picture is seen by its Add more photos row too", js.contains("add more photos?"));
        assertTrue(js, js.contains("'done'") && js.contains("signedout"));
        assertTrue(js, js.endsWith("(\"facebook\",\"Success is a habit\",[],false,false)"));
    }

    @Test
    public void aPictureIsAttachedBeforePostOrNothingIsPosted() {
        String js = SocialPoster.script("x", "Cakes", null, false, true);
        assertTrue(js, js.endsWith(",false,true)"));
        assertTrue("put in the composer's own file field", js.contains("inp.files=dt.files"));
        assertTrue("Post waits for the preview", js.indexOf("'imgready'") < js.indexOf("return 'press:'"));
        assertTrue("no picture: nothing posted", js.contains("'noimage'"));
    }

    @Test
    public void theWordsCannotBreakOutOfTheScript() {
        assertEquals("\"say \\\"hi\\\"\\n\\u003c/script>\"", SocialPoster.quote("say \"hi\"\n</script>"));
    }

    @Test
    public void aVideoIsPostedAsAVideo() {
        String js = SocialPoster.script("facebook", "Watch this", new java.util.ArrayList<String>(), false, true);
        org.junit.Assert.assertTrue(js.contains("window.__dvtype") && js.contains("accept*=video") && js.contains("video[src^="));
    }

    @Test
    public void onlyProofCountsAsPosted() {
        String js = SocialPoster.script("x", "Cakes for sale today", null, false, false);
        assertTrue("the new post's link in X's toast is proof", js.contains("a[href*=") && js.contains("d.url=sl.href;return 'done'"));
        assertTrue("a closed composer is not proof", js.contains("'gone'"));
        org.junit.Assert.assertFalse("a page saying 'posted' anywhere is not proof", js.contains("|posted|"));
        org.junit.Assert.assertFalse("Post pressed is never retried (no doubles)", SocialPoster.retryable("gone"));
    }

    @Test
    public void instagramOnScreenOpensInstagramNotFacebook() {
        assertEquals("https://www.instagram.com/", SocialPoster.composeUrl(Platform.INSTAGRAM, "A plot in Sapele"));
        String[] pages = SocialPoster.entryPages(Platform.INSTAGRAM, "A plot in Sapele");
        assertTrue(pages[0].startsWith("https://www.instagram.com/"));
        for (String u : pages) {
            org.junit.Assert.assertFalse(u, u.contains("facebook.com"));
        }
        String js = SocialPoster.script("instagram", "A plot in Sapele", null, false, true);
        assertTrue(js, js.contains("select from computer"));
        assertTrue(js, js.contains("net=='instagram'?/^(share)$/i"));
        assertTrue(js, js.endsWith("(\"instagram\",\"A plot in Sapele\",[],false,true)"));
        String facebook = SocialPoster.script("facebook", "A plot");
        assertTrue(facebook, facebook.contains("/^(post|share now|publish)$/i"));
    }
}
