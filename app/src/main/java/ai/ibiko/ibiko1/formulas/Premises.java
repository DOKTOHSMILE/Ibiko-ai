package ai.ibiko.ibiko1.formulas;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deep thinking's re-reading of the question for what it takes for granted: statements about the days that can't all
 * be true ("If today is Monday, and tomorrow is Sunday, what day was 3 days ago?"). Said plainly, then answered both
 * ways, instead of picking one and getting it wrong. Pure Java.
 */
public final class Premises {
    private Premises() {
    }

    static final String[] DAYS = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};
    private static final String DAY = "(monday|tuesday|wednesday|thursday|friday|saturday|sunday)";
    private static final Pattern SAID = Pattern.compile("\\b(the day after tomorrow|the day before yesterday|today|tomorrow|yesterday)"
            + "\\s+(?:is|was|will be|would be|were)\\s+(?:a\\s+)?" + DAY + "\\b");
    private static final Pattern ASKED = Pattern.compile("\\b(\\d+|one|two|three|four|five|six|seven|eight|nine|ten)\\s+days?\\s+"
            + "(ago|before|from now|later|after|time)\\b|\\bwhat day (?:is|was|will be) (today|tomorrow|yesterday)\\b");
    private static final String[] NUMBERS = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};

    /** The plain answer when the question's statements about the days contradict each other, else null. */
    public static String clash(String question) {
        if (question == null) {
            return null;
        }
        String q = question.toLowerCase(Locale.ROOT);
        Map<String, int[]> said = new LinkedHashMap<String, int[]>(); // "tomorrow is sunday" → {offset, day}
        Matcher m = SAID.matcher(q);
        while (m.find()) {
            said.put(m.group(1) + " is " + m.group(2), new int[]{offset(m.group(1)), day(m.group(2))});
        }
        if (said.size() < 2) {
            return null;
        }
        // each statement read as the true one: what today would be
        List<String> claims = new ArrayList<String>(said.keySet());
        List<Integer> todays = new ArrayList<Integer>();
        for (int[] s : said.values()) {
            todays.add(Math.floorMod(s[1] - s[0], 7));
        }
        boolean agree = true;
        for (int t : todays) {
            agree &= t == todays.get(0);
        }
        if (agree) {
            return null;
        }
        String a = claims.get(0), b = claims.get(1);
        int ta = todays.get(0), tb = todays.get(1);
        StringBuilder out = new StringBuilder("Those can't both be true: if " + cap(a) + ", then " + consequence(said.get(b)[0], ta)
                + ", not " + DAYS[said.get(b)[1]] + ".");
        Matcher asked = ASKED.matcher(q);
        if (asked.find()) {
            int shift;
            if (asked.group(3) != null) {
                shift = offset(asked.group(3));
            } else {
                int n = number(asked.group(1));
                shift = asked.group(2).matches("ago|before") ? -n : n;
            }
            String what = shiftWords(shift);
            out.append("\n\nGoing by \"").append(a).append("\", ").append(what).append(' ').append(verb(shift)).append(' ')
                    .append(DAYS[Math.floorMod(ta + shift, 7)]).append('.');
            out.append("\nGoing by \"").append(b).append("\" (so today is ").append(DAYS[tb]).append("), ").append(what).append(' ')
                    .append(verb(shift)).append(' ').append(DAYS[Math.floorMod(tb + shift, 7)]).append('.');
            out.append("\n\nWhich one did you mean?");
        }
        return out.toString();
    }

    private static int offset(String when) {
        switch (when) {
            case "tomorrow":
                return 1;
            case "yesterday":
                return -1;
            case "the day after tomorrow":
                return 2;
            case "the day before yesterday":
                return -2;
            default:
                return 0;
        }
    }

    private static int day(String d) {
        for (int i = 0; i < DAYS.length; i++) {
            if (DAYS[i].equalsIgnoreCase(d)) {
                return i;
            }
        }
        return 0;
    }

    private static int number(String n) {
        for (int i = 0; i < NUMBERS.length; i++) {
            if (NUMBERS[i].equals(n)) {
                return i;
            }
        }
        try {
            return Integer.parseInt(n);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** "tomorrow is Tuesday": what the other statement's day must be when today is {@code today}. */
    private static String consequence(int offset, int today) {
        String when = offset == 1 ? "tomorrow is" : offset == -1 ? "yesterday was" : offset == 2 ? "the day after tomorrow is"
                : offset == -2 ? "the day before yesterday was" : "today is";
        return when + " " + DAYS[Math.floorMod(today + offset, 7)];
    }

    private static String shiftWords(int shift) {
        if (shift == 0) {
            return "today";
        }
        if (shift == 1) {
            return "tomorrow";
        }
        if (shift == -1) {
            return "yesterday";
        }
        return Math.abs(shift) + " days " + (shift < 0 ? "ago" : "from now");
    }

    private static String verb(int shift) {
        return shift < 0 ? "was" : shift == 0 ? "is" : "will be";
    }

    private static String cap(String s) {
        String t = s.replaceAll("\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b", "§$1");
        StringBuilder b = new StringBuilder();
        Matcher m = Pattern.compile("§(\\w+)").matcher(t);
        int last = 0;
        while (m.find()) {
            b.append(t, last, m.start()).append(Character.toUpperCase(m.group(1).charAt(0))).append(m.group(1).substring(1));
            last = m.end();
        }
        return b.append(t.substring(last)).toString();
    }
}
