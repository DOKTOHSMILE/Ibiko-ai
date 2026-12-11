package ai.ibiko.social.campaign;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * When a post was written, read from the words a network shows beside it ("3y", "2 days ago", "3 yr. ago", "Mar 5,
 * 2023", "2023-03-05"). Pure Java.
 */
public final class PostAge {
    static final long DAY = 24 * 3_600_000L;

    private static final String UNIT = "(y|yrs?|years?|mo|mos|mon|months?|w|wks?|weeks?|d|days?|h|hrs?|hours?|m|mins?|minutes?|s|secs?|seconds?)";
    /** "3 years ago", "3 yr. ago", "3y ago". */
    private static final Pattern AGO = Pattern.compile("(?i)\\b(\\d{1,3}|an?|one)\\s*" + UNIT + "\\.?\\s+ago\\b");
    /** "3y" or "2d" alone on a line, or set off by a dot ("Ada · 3y · Lagos"). */
    private static final Pattern SHORT = Pattern.compile("(?i)(?:^|[·•|]\\s*)(\\d{1,3})\\s?(y|yr|mo|w|d|h|m)\\.?\\s*(?:$|[·•|])");
    private static final String MONTHS = "(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?";
    /** "March 5, 2023", "Mar 5 2023", "March 5" (this year). */
    private static final Pattern MONTH_DAY = Pattern.compile("(?i)\\b" + MONTHS + "\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s+(\\d{4}))?\\b");
    /** "5 March 2023", "5 Mar" (this year). */
    private static final Pattern DAY_MONTH = Pattern.compile("(?i)\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+" + MONTHS + "(?:,?\\s+(\\d{4}))?\\b");
    private static final Pattern ISO = Pattern.compile("\\b(20\\d{2})-(\\d{2})-(\\d{2})\\b");

    private PostAge() {
    }

    /** When the post was written, as a time, or 0 when the words don't say. */
    public static long posted(String words, long now) {
        if (words == null || words.isEmpty()) {
            return 0;
        }
        if (words.matches("(?is).*\\b(just now|yesterday)\\b.*")) {
            return words.toLowerCase(Locale.ROOT).contains("yesterday") ? now - DAY : now;
        }
        Matcher m = AGO.matcher(words);
        if (m.find()) {
            String n = m.group(1).toLowerCase(Locale.ROOT);
            return now - ms(n.matches("\\d+") ? Integer.parseInt(n) : 1, m.group(2));
        }
        for (String line : words.split("\n")) {
            m = SHORT.matcher(line.trim());
            if (m.find()) {
                return now - ms(Integer.parseInt(m.group(1)), m.group(2));
            }
        }
        m = ISO.matcher(words);
        if (m.find()) {
            return at(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)), now);
        }
        m = MONTH_DAY.matcher(words);
        if (m.find()) {
            return dated(m.group(1), m.group(2), m.group(3), now);
        }
        m = DAY_MONTH.matcher(words);
        if (m.find()) {
            return dated(m.group(2), m.group(1), m.group(3), now);
        }
        return 0;
    }

    private static long ms(int n, String unit) {
        String u = unit.toLowerCase(Locale.ROOT);
        if (u.startsWith("y")) {
            return n * 365L * DAY;
        }
        if (u.startsWith("mo")) {
            return n * 30L * DAY;
        }
        if (u.startsWith("w")) {
            return n * 7L * DAY;
        }
        if (u.startsWith("d")) {
            return n * DAY;
        }
        if (u.startsWith("h")) {
            return n * 3_600_000L;
        }
        if (u.startsWith("s")) {
            return n * 1000L;
        }
        return n * 60_000L; // minutes
    }

    private static long dated(String month, String day, String year, long now) {
        int mo = "janfebmaraprmayjunjulaugsepoctnovdec".indexOf(month.substring(0, 3).toLowerCase(Locale.ROOT)) / 3;
        int d = Integer.parseInt(day);
        if (mo < 0 || d < 1 || d > 31) {
            return 0;
        }
        if (year != null) {
            return at(Integer.parseInt(year), mo, d, now);
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        long t = at(c.get(Calendar.YEAR), mo, d, now);
        return t > now + DAY ? at(c.get(Calendar.YEAR) - 1, mo, d, now) : t; // no year shown: the last such day
    }

    private static long at(int year, int month, int day, long now) {
        if (year < 2004 || month < 0 || month > 11 || day < 1 || day > 31) {
            return 0;
        }
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month, day, 12, 0);
        long t = c.getTimeInMillis();
        return t > now + DAY ? 0 : t;
    }

    /** "today", "3 days ago", "2 months ago", "3 years ago". */
    public static String shown(long posted, long now) {
        long d = Math.max(0, (now - posted) / DAY);
        if (d < 1) {
            return "today";
        }
        if (d < 60) {
            return d == 1 ? "1 day ago" : d + " days ago";
        }
        if (d < 730) {
            return d / 30 + " months ago";
        }
        return d / 365 + " years ago";
    }

    /** Within the campaign's range: unknown dates pass, unless the post came from a web search, which shows none. */
    public static boolean inRange(long posted, boolean web, int days, long now) {
        if (days <= 0) {
            return true;
        }
        if (posted <= 0) {
            return !web;
        }
        return now - posted <= days * DAY;
    }
}
