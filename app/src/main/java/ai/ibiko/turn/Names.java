package ai.ibiko.turn;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Ibiko's name as speech recognition hears it ("Ebiko", "Ibeko", "I B ko"), fixed before anything reads what was
 * heard. Pure Java.
 */
public final class Names {
    private Names() {
    }

    private static final Pattern IBIKO = Pattern.compile("\\b(ibiko|ibeko|ebiko|ebeko|ibico|ibeco|ibeeko|ebeeko|i\\.?\\s?b\\.?\\s?ko|eboko|ibuko|abiko)\\b",
            Pattern.CASE_INSENSITIVE);

    public static String normalize(String heard) {
        return heard == null ? null : IBIKO.matcher(heard).replaceAll("Ibiko");
    }

    private static final Pattern SWITCH = Pattern.compile(
            "^(?:(?:can you |could you |please |let me |i want to |i'd like to |i would like to )?"
                    + "(?:switch(?: back| over)? to|change to|go to|talk to|speak to|speak with|chat with|"
                    + "bring(?: in| out| me)?|call|get|show me|i want|give me)\\s+)(ibiko)\\b(.*)$");

    /** "ibiko" when a request only asks for Ibiko ("switch to Ibiko"), else null. */
    public static String switchTarget(String said) {
        if (said == null) {
            return null;
        }
        String t = said.toLowerCase(Locale.US).replaceAll("[.!?,]+", " ").replaceAll("\\s+", " ").trim();
        java.util.regex.Matcher m = SWITCH.matcher(t);
        if (!m.matches()) {
            return null;
        }
        String rest = m.group(2).trim();
        if (rest.split(" ").length > 4 || rest.matches("^(about|and|to|that|if|what|how|why|when) .*")) {
            return null;
        }
        return m.group(1);
    }

    /** TRUE for a yes ("yes", "yeah", "that's right"), FALSE for a no, null for anything else. */
    public static Boolean yesNo(String said) {
        String t = said == null ? "" : said.toLowerCase(Locale.US).replaceAll("[.!?,]", " ").replaceAll("\\s+", " ").trim();
        if (t.matches("^(yes|yeah|yea|yep|yup|ya|correct|right|exactly|sure|i did|that's right|that is right|"
                + "that's it|uh huh)( .*)?$|^(ok|okay)$")) {
            return Boolean.TRUE;
        }
        if (t.matches("^(no|nope|nah|not really|i didn't|i did not|wrong|neither)( .*)?$")) {
            return Boolean.FALSE;
        }
        return null;
    }
}
