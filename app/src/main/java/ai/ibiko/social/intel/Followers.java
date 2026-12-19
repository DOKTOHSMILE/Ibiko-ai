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
 * How many people follow each connected account: the number the account's own profile page shows ("1,234 followers",
 * "1.2K Followers"), read with the user's sign-in at most once a day, and the reading before it, so the change shows.
 * Nothing is guessed: a page that shows no follower number leaves the last reading as it was.
 */
public final class Followers {
    private Followers() {
    }

    private static final String PREFS = "ibiko_followers";
    static final long DAY = 24L * 3600_000L;

    /** "1,234 followers", "1.2K Followers", "Followers: 1,234", "12.5M followers"; the first one found. */
    private static final Pattern BEFORE = Pattern.compile("(?i)(?<![\\w.,])(\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?)\\s*([km])?\\s+followers\\b");
    private static final Pattern AFTER = Pattern.compile("(?i)\\bfollowers\\s*[:\u00B7]?\\s*(\\d{1,3}(?:,\\d{3})+|\\d+(?:\\.\\d+)?)\\s*([km])?(?![\\w])");

    /** The follower number in a page's text, or -1 when it shows none. */
    public static long parse(String text) {
        if (text == null || text.isEmpty()) {
            return -1;
        }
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

    /** One network's readings: the latest, the one before it (-1 when none), and when the latest was taken. */
    public static final class Reading {
        public final Platform network;
        public final long now, before, at;

        Reading(Platform network, long now, long before, long at) {
            this.network = network;
            this.now = now;
            this.before = before;
            this.at = at;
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

    /** The latest reading of each network that has one, Facebook first. */
    public static List<Reading> all(Context c) {
        List<Reading> out = new ArrayList<Reading>();
        SharedPreferences p = prefs(c);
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
    static String page(Platform p, String label) {
        String h = label == null ? "" : label.trim();
        if (h.matches("@?[A-Za-z0-9._]{2,40}")) {
            return AccountProvider.profileUrl(p, h.replaceFirst("^@", ""));
        }
        if (p == Platform.FACEBOOK) {
            return "https://m.facebook.com/me/"; // named by a person's name: the network's own "my profile" page
        }
        return p == Platform.REDDIT ? "https://www.reddit.com/user/me/" : null;
    }

    /** Reads every signed-in account's profile page (on a worker thread: it uses the network) and keeps what it shows. */
    public static int read(Context c) {
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(c);
        p.edit().putLong("tried", now).apply();
        List<Platform> done = new ArrayList<Platform>();
        int found = 0;
        for (SocialAccounts.Account a : SocialWeb.accounts(c).all()) {
            if (!a.signedIn || a.platform == Platform.TELEGRAM || done.contains(a.platform)) {
                continue;
            }
            String url = page(a.platform, a.label);
            if (url == null) {
                continue;
            }
            done.add(a.platform);
            long n = parse(SocialWeb.open(c, url, 8000));
            if (n < 0) {
                continue;
            }
            Reading r = next(Reading.of(a.platform, p.getString(a.platform.name(), null)), a.platform, n, now);
            p.edit().putString(a.platform.name(), r.stored()).apply();
            found++;
        }
        return found;
    }

    /** "1,234" or "12.5K". */
    public static String shown(long n) {
        if (n >= 100_000) {
            return String.format(Locale.US, n >= 1_000_000 ? "%.1fM" : "%.0fK", n >= 1_000_000 ? n / 1e6 : n / 1e3);
        }
        return String.format(Locale.US, "%,d", n);
    }
}
