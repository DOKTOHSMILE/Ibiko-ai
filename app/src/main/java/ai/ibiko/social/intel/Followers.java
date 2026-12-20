package ai.ibiko.social.intel;

import android.content.Context;
import android.content.SharedPreferences;
import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How many people follow each connected account: the number that account's own profile page shows ("1,234 followers",
 * "1.2K Followers", or the same with the number on the line above the word). Read with that account's sign-in, at most
 * once a day, and kept next to the reading before it so the change shows. One reading per signed-in account, not one
 * per network: two pages on Facebook are two numbers, and the total is their sum. Nothing is guessed. A page with no
 * follower number leaves that account's last reading as it was. Telegram has no follower count, so it is skipped.
 */
public final class Followers {
    private Followers() {
    }

    private static final String PREFS = "ibiko_followers";
    static final long DAY = 24L * 3600_000L;

    /** "1,234 followers", "1.2K Followers", "Followers: 1,234", "12.5M followers", "2K subscribers"; the first one found.
     * "following" is not this: that is how many the account follows. */
    private static final Pattern BEFORE = Pattern.compile("(?i)(?<![\\w.,])(\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?)\\s*([km])?\\s+(?:followers?|subscribers?)\\b");
    private static final Pattern AFTER = Pattern.compile("(?i)\\b(?:followers?|subscribers?)\\s*[:\u00B7]?\\s*(\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?)\\s*([km])?(?![\\w])");

    /** The follower number in a page's text, or -1 when it shows none. */
    public static long parse(String text) {
        if (text == null || text.isEmpty()) {
            return -1;
        }
        text = text.replace('\u00A0', ' ').replace('\u202F', ' ');
        Matcher m = BEFORE.matcher(text);
        if (m.find()) {
            return number(m.group(1), m.group(2));
        }
        m = AFTER.matcher(text);
        return m.find() ? number(m.group(1), m.group(2)) : -1;
    }

    static long number(String digits, String suffix) {
        double v = Double.parseDouble(digits.replace(",", ""));
        if (suffix != null && !suffix.isEmpty()) {
            v *= Character.toLowerCase(suffix.charAt(0)) == 'k' ? 1_000 : 1_000_000;
        }
        return Math.round(v);
    }

    /** One account's readings: the latest, the one before it (-1 when none), and when the latest was taken. */
    public static final class Reading {
        public final Platform network;
        public final long now, before, at;
        /** The account this reading belongs to, and the name the user gave it. Empty for a number with no account. */
        public final String account, label;

        Reading(Platform network, long now, long before, long at) {
            this(network, now, before, at, "", "");
        }

        Reading(Platform network, long now, long before, long at, String account, String label) {
            this.network = network;
            this.now = now;
            this.before = before;
            this.at = at;
            this.account = account == null ? "" : account;
            this.label = label == null ? "" : label;
        }

        /** Gained (or lost) since the reading before; 0 when there is only one. */
        public long change() {
            return before < 0 ? 0 : now - before;
        }

        String stored() {
            return now + "|" + at + "|" + before;
        }

        static Reading of(Platform p, String s) {
            String[] f = s == null ? new String[0] : s.split("\\|");
            if (f.length != 3) {
                return null;
            }
            try {
                return new Reading(p, Long.parseLong(f[0]), Long.parseLong(f[2]), Long.parseLong(f[1]));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        Reading named(String account, String label) {
            return new Reading(network, now, before, at, account, label);
        }
    }

    /** The followers across these accounts, and the change across them. A loss counts in the change. */
    public static long[] totals(List<Reading> readings) {
        long now = 0, change = 0;
        if (readings != null) {
            for (Reading r : readings) {
                now += r.now;
                change += r.change();
            }
        }
        return new long[]{now, change};
    }

    /** A new reading on top of the last one: the last becomes "before" (unless it was taken the same day). */
    static Reading next(Reading last, Platform p, long count, long at) {
        if (last == null) {
            return new Reading(p, count, -1, at);
        }
        boolean sameDay = at - last.at < DAY && last.before >= 0;
        return new Reading(p, count, sameDay ? last.before : last.now, at);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The latest reading of each signed-in account that has one (not a signed-out account's old number). */
    public static List<Reading> all(Context c) {
        List<Reading> out = new ArrayList<Reading>();
        SharedPreferences p = prefs(c);
        List<SocialAccounts.Account> accounts;
        try {
            accounts = SocialWeb.accounts(c).all();
        } catch (RuntimeException e) {
            return legacy(p);
        }
        int[] signed = signedOn(accounts);
        for (SocialAccounts.Account a : accounts) {
            if (!counts(a)) {
                continue;
            }
            Reading r = Reading.of(a.platform, p.getString(a.id, null));
            if (r == null && signed[a.platform.ordinal()] == 1) {
                r = Reading.of(a.platform, p.getString(a.platform.name(), null)); // the old one-per-network reading
            }
            if (r != null) {
                out.add(r.named(a.id, a.label));
            }
        }
        return out;
    }

    /** How many signed-in accounts each network has, for the old one-number-per-network readings. */
    private static int[] signedOn(List<SocialAccounts.Account> accounts) {
        int[] n = new int[Platform.values().length];
        for (SocialAccounts.Account a : accounts) {
            if (counts(a)) {
                n[a.platform.ordinal()]++;
            }
        }
        return n;
    }

    /** A signed-in account whose profile can have a follower count. Telegram does not. */
    private static boolean counts(SocialAccounts.Account a) {
        return a != null && a.signedIn && a.platform != null && a.platform != Platform.TELEGRAM;
    }

    private static List<Reading> legacy(SharedPreferences p) {
        List<Reading> out = new ArrayList<Reading>();
        for (Platform n : Platform.values()) {
            Reading r = Reading.of(n, p.getString(n.name(), null));
            if (r != null) {
                out.add(r);
            }
        }
        return out;
    }

    /** True when a day has passed since the last try (a try that found nothing counts, so a page isn't read again and again). */
    public static boolean due(Context c, long now) {
        return now - prefs(c).getLong("tried", 0) >= DAY;
    }

    /** The profile page of an account, or null when Ibiko can't tell which page it is. */
    public static String page(Platform p, String label) {
        String h = label == null ? "" : label.trim();
        if (h.matches("@?[A-Za-z0-9._]{2,40}")) {
            return AccountProvider.profileUrl(p, h.replaceFirst("^@", ""));
        }
        if (p == Platform.FACEBOOK) {
            return "https://m.facebook.com/me/"; // named by a person's name: the network's own "my profile" page
        }
        return p == Platform.REDDIT ? "https://www.reddit.com/user/me/" : null;
    }

    /** X's own tabs, which are not a person's handle. */
    private static final Pattern X_RESERVED = Pattern.compile(
            "(?i)^(home|explore|search|settings|i|messages|notifications|compose|intent)$");

    /**
     * The signed-in profile link a header read wrote as {@code PROFILE <href>}. X only: the home timeline also shows
     * other people's follower counts, so the tab link is opened and that profile is what gets counted. Null when the
     * link is missing or is a reserved tab (home, explore, …).
     */
    public static String profileLink(Platform p, String header) {
        if (p != Platform.X || header == null || header.isEmpty()) {
            return null;
        }
        Matcher m = Pattern.compile("(?m)^PROFILE\\s+(https?://\\S+)").matcher(header);
        String href = null;
        while (m.find()) {
            href = m.group(1);
        }
        if (href == null) {
            return null;
        }
        String bare = href.split("[?#]")[0];
        Matcher h = Pattern.compile("(?i)^https?://(?:www\\.)?(?:mobile\\.)?(?:x|twitter)\\.com/([A-Za-z0-9_]{1,15})/?$").matcher(bare);
        if (!h.find()) {
            return null;
        }
        String handle = h.group(1);
        if (X_RESERVED.matcher(handle).matches()) {
            return null;
        }
        return "https://x.com/" + handle;
    }

    /** A profile Ibiko can open: a known page, or X, whose handle is read from the signed-in profile tab. */
    public static boolean countable(Platform p, String label) {
        return page(p, label) != null || p == Platform.X;
    }

    /** The page to count: the known profile, or (for X) the profile link found on the signed-in home tab. */
    static String urlFor(Platform p, String label, String homeHeader) {
        String url = page(p, label);
        return url != null ? url : profileLink(p, homeHeader);
    }

    /** Reads every signed-in account's profile page (on a worker thread: it uses the network) and keeps what it shows. */
    public static int read(Context c) {
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(c);
        p.edit().putLong("tried", now).apply();
        List<SocialAccounts.Account> accounts = SocialWeb.accounts(c).all();
        int[] signed = signedOn(accounts);
        int found = 0;
        for (SocialAccounts.Account a : accounts) {
            if (!counts(a) || !SocialWeb.accounts(c).on(a.platform, true)) {
                continue;
            }
            String url = page(a.platform, a.label);
            if (url == null && a.platform != Platform.X) {
                continue; // a display name on a network with no "my profile" page and no profile tab to read
            }
            long n = readOne(c, a, url);
            if (n < 0) {
                continue; // this account had no number; the next account on the same network is still read
            }
            String previous = p.getString(a.id, null);
            if (previous == null && signed[a.platform.ordinal()] == 1) {
                previous = p.getString(a.platform.name(), null);
            }
            Reading r = next(Reading.of(a.platform, previous), a.platform, n, now);
            p.edit().putString(a.id, r.stored()).apply();
            found++;
        }
        return found;
    }

    /** The profile, with that account's own sign-in, then the account that was in use goes back. */
    private static long readOne(Context c, SocialAccounts.Account a, String url) {
        synchronized (SocialWeb.SWITCH) {
            SocialAccounts.Account before = SocialWeb.accounts(c).inUse(a.platform);
            boolean switched = before == null || !before.id.equals(a.id);
            if (switched && !SocialWeb.switchTo(c, a.id)) {
                return -1;
            }
            try {
                String target = url != null ? url : profileLink(a.platform, SocialWeb.header(c, a.platform.home));
                if (target == null) {
                    return -1; // the signed-in profile tab was not on the page
                }
                // the header, not the post list: a post read throws away "133 Followers" once two posts are drawn
                return parse(SocialWeb.header(c, target));
            } finally {
                if (switched && before != null) {
                    SocialWeb.switchTo(c, before.id);
                }
            }
        }
    }

    /** "1,234" or "12.5K". */
    public static String shown(long n) {
        if (n >= 100_000) {
            return String.format(Locale.US, n >= 1_000_000 ? "%.1fM" : "%.0fK", n >= 1_000_000 ? n / 1e6 : n / 1e3);
        }
        return String.format(Locale.US, "%,d", n);
    }
}
