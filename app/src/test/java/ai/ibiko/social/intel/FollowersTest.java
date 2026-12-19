package ai.ibiko.social.intel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import ai.ibiko.social.Platform;
import org.junit.Test;

/** The follower number as profile pages write it, and the reading before it kept for the change. */
public class FollowersTest {

    @Test
    public void readsTheNumberAsPagesWriteIt() {
        assertEquals(1234, Followers.parse("Ada's Kitchen\n1,234 followers \u00B7 56 following"));
        assertEquals(1200, Followers.parse("1.2K Followers"));
        assertEquals(12_500_000, Followers.parse("12.5M followers"));
        assertEquals(87, Followers.parse("Followers: 87"));
        assertEquals(318, Followers.parse("318 Followers, 40 Following, 12 Posts"));
    }

    @Test
    public void aPageWithoutTheNumberGivesNothing() {
        assertEquals(-1, Followers.parse("Log in to see more"));
        assertEquals(-1, Followers.parse(""));
        assertEquals(-1, Followers.parse(null));
        assertEquals(-1, Followers.parse("Followed by people you know"));
    }

    @Test
    public void theChangeIsSinceTheLastDaysReading() {
        long day = Followers.DAY;
        Followers.Reading first = Followers.next(null, Platform.FACEBOOK, 100, 0);
        assertEquals(0, first.change());
        Followers.Reading second = Followers.next(first, Platform.FACEBOOK, 112, day + 5);
        assertEquals(12, second.change());
        // read again the same day: still compared with the reading before, not with an hour ago
        Followers.Reading again = Followers.next(second, Platform.FACEBOOK, 115, day + 3600_000L);
        assertEquals(15, again.change());
        Followers.Reading back = Followers.Reading.of(Platform.FACEBOOK, again.stored());
        assertEquals(115, back.now);
        assertEquals(100, back.before);
        assertEquals(day + 3600_000L, back.at);
        assertNull(Followers.Reading.of(Platform.FACEBOOK, "junk"));
    }

    @Test
    public void numbersAreShortWhenLarge() {
        assertEquals("1,234", Followers.shown(1234));
        assertEquals("125K", Followers.shown(125_000));
        assertEquals("2.5M", Followers.shown(2_500_000));
    }

    @Test
    public void theProfilePageOfEachAccount() {
        assertEquals("https://www.instagram.com/adaskitchen/", Followers.page(Platform.INSTAGRAM, "@adaskitchen"));
        assertEquals("https://m.facebook.com/me/", Followers.page(Platform.FACEBOOK, "Ada Obi"));
        assertNull(Followers.page(Platform.X, "Ada Obi"));
    }
}
