package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** The check after posting: found on the page, not there, or not known when the page wasn't really read. */
public class PostCheckTest {
    private static final String POST = "Fresh 12.5kg gas cylinders delivered across Lagos today! #gas https://wa.me/2348031234567";

    private static String page(String body) {
        StringBuilder s = new StringBuilder("Valineto3 Enterprises\nPosts\n");
        while (s.length() < 300) {
            s.append("Menu Home Friends Watch Marketplace Notifications\n");
        }
        return s.append(body).toString();
    }

    @Test
    public void theOpeningWordsWithoutLinksAndTagsAreLookedFor() {
        assertEquals("Fresh 12.5kg gas cylinders delivered across Lagos today!", PostCheck.words(POST));
        assertEquals(Boolean.TRUE, PostCheck.found(page("Valineto3 · 1m\nFresh 12.5kg gas cylinders delivered across Lagos today! #gas"),
                POST, "facebook"));
        assertEquals("a page that cut the post short", Boolean.TRUE,
                PostCheck.found(page("Fresh 12.5kg gas cylinders deliv… See more"), POST, "facebook"));
        assertEquals(Boolean.FALSE, PostCheck.found(page("Yesterday: New stock of blenders"), POST, "facebook"));
    }

    @Test
    public void aPageThatWasntReadSaysNothing() {
        assertNull(PostCheck.found(null, POST, "x"));
        assertNull(PostCheck.found("X: not read. Too many reads this hour.", POST, "x"));
        assertNull("next to nothing on the page", PostCheck.found("Log in", POST, "facebook"));
        assertNull("too few words to tell posts apart", PostCheck.found(page("Hi"), "Hi!", "facebook"));
    }

    @Test
    public void thePostsOwnLinkIsGiven() {
        String x = page("Valentine Inetanbor @valineto3\nFresh 12.5kg gas cylinders delivered across Lagos today! #gas\n"
                + "LINK https://x.com/valineto3/status/1990012345678901234/analytics\nLINK https://x.com/someone/status/1");
        PostCheck.Seen s = PostCheck.seen(x, POST, "x");
        assertEquals(Boolean.TRUE, s.found);
        assertEquals("https://x.com/valineto3/status/1990012345678901234", s.url);
        String fb = page("LINK https://m.facebook.com/story.php?story_fbid=42&id=7\nValineto3 · 1m\n"
                + "Fresh 12.5kg gas cylinders delivered across Lagos today!");
        assertEquals("https://m.facebook.com/story.php?story_fbid=42&id=7", PostCheck.seen(fb, POST, "facebook").url);
        assertNull("not found: no link", PostCheck.seen(page("Other things"), POST, "facebook").url);
    }

    @org.junit.Test
    public void anXPostLinkNamesTheProfileToCheck() {
        org.junit.Assert.assertEquals("pgs_gas", PostCheck.handle("https://x.com/pgs_gas/status/1868000000000000000"));
        org.junit.Assert.assertEquals("pgs_gas", PostCheck.handle("https://twitter.com/pgs_gas/status/18?s=20"));
        org.junit.Assert.assertEquals("not a post link", "", PostCheck.handle("https://x.com/home"));
        org.junit.Assert.assertEquals("X's own /i/ paths aren't a handle", "", PostCheck.handle("https://x.com/i/status/1"));
    }

    @Test
    public void theWholePostIsComparedWordForWord() {
        String post = "Fresh 12.5kg gas cylinders delivered across Lagos today! Call 08031234567 to order.";
        assertEquals(Boolean.TRUE, PostCheck.found(page("Valineto3 \u00B7 2m\nFresh 12.5kg gas cylinders delivered across Lagos today!\n"
                + "Call 08031234567 to order.\nLike Comment Share"), post, "facebook"));
        assertEquals("an older post that starts the same is not this one", Boolean.FALSE,
                PostCheck.found(page("Fresh 12.5kg gas cylinders delivered across Lagos today! Call 08099999999 to order."), post, "facebook"));
        assertEquals("one word changed is not this post", Boolean.FALSE,
                PostCheck.found(page("Fresh 12.5kg gas cylinders delivered across Abuja today! Call 08031234567 to order."), post, "facebook"));
        assertEquals("a page that cuts it short, all shown matching", Boolean.TRUE,
                PostCheck.found(page("Fresh 12.5kg gas cylinders delivered across Lagos to\u2026 See more"), post, "facebook"));
        assertEquals("cut too early to tell", Boolean.FALSE,
                PostCheck.found(page("Fresh 12.5kg gas\u2026 See more"), post, "facebook"));
    }

    @Test
    public void linksAndMentionsMayShowDifferently() {
        String post = "New stock of blenders is in! Order on https://wa.me/2348031234567 or ask @ada_kitchen for prices today.";
        assertEquals(Boolean.TRUE, PostCheck.found(page("New stock of blenders is in! Order on wa.me/2348031234567 or ask Ada Kitchen"
                + " for prices today."), post, "facebook"));
        assertEquals(Boolean.TRUE, PostCheck.found(page("New stock of blenders is in! Order on https://t.co/Ab12Cd or ask @ada_kitchen"
                + " for prices today."), post, "x"));
        assertEquals("the words after the link must match too", Boolean.FALSE,
                PostCheck.found(page("New stock of blenders is in! Order on wa.me/2348031234567 or ask Ada for discounts."), post, "facebook"));
    }

    @Test
    public void theLinkIsTheMatchedPostsNotAnOlderOnesWithTheSameOpening() {
        String post = "Fresh 12.5kg gas cylinders delivered across Lagos today! Call 08031234567 to order.";
        String fb = page("LINK https://m.facebook.com/story.php?story_fbid=1&id=7\nFresh 12.5kg gas cylinders delivered across"
                + " Lagos today! Call 08099999999 to order.\nLINK https://m.facebook.com/story.php?story_fbid=2&id=7\n"
                + "Fresh 12.5kg gas cylinders delivered across Lagos today! Call 08031234567 to order.");
        assertEquals("https://m.facebook.com/story.php?story_fbid=2&id=7", PostCheck.seen(fb, post, "facebook").url);
    }

    @Test
    public void theProfileAPostLinkNames() {
        assertEquals("https://m.facebook.com/profile.php?id=7",
                PostCheck.facebookProfile("https://m.facebook.com/story.php?story_fbid=42&id=7"));
        assertEquals("https://m.facebook.com/valineto3", PostCheck.facebookProfile("https://www.facebook.com/valineto3/posts/pfbid02abc"));
        assertNull(PostCheck.facebookProfile("https://www.facebook.com/groups/123/posts/4"));
        assertNull(PostCheck.facebookProfile("https://x.com/a/status/1"));
        assertEquals("no account known: the network's own profile page", PostCheck.FACEBOOK_ME,
                PostCheck.profile(null, ai.ibiko.social.Platform.FACEBOOK, null));
        assertNull("X with no handle known: searched instead", PostCheck.profile(null, ai.ibiko.social.Platform.X, null));
    }

    @Test
    public void aLongPostCutAtTheEndOfItsBoxIsStillFound() {
        StringBuilder post = new StringBuilder("Fresh 12.5kg gas cylinders delivered across Lagos today!");
        for (int i = 0; i < 40; i++) {
            post.append(" Line ").append(i).append(" of our full price list for refills and new cylinders.");
        }
        String shown = post.substring(0, 700);
        String fb = page(shown + "\nLINK https://m.facebook.com/story.php?story_fbid=9&id=7\n"
                + "Yesterday: New stock of blenders at the shop, come and see them today\nLINK https://m.facebook.com/story.php?story_fbid=8&id=7");
        PostCheck.Seen s = PostCheck.seen(fb, post.toString(), "facebook");
        assertEquals(Boolean.TRUE, s.found);
        assertEquals("https://m.facebook.com/story.php?story_fbid=9&id=7", s.url);
        assertEquals("a different post in the box after is still not this one", Boolean.FALSE, PostCheck.found(
                page("Fresh 12.5kg gas cylinders delivered across Abuja today!\nLINK https://m.facebook.com/story.php?story_fbid=1&id=7"),
                post.toString(), "facebook"));
    }
}
