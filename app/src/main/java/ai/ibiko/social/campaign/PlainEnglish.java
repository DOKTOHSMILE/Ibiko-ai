package ai.ibiko.social.campaign;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Posts are written in standard English. This tells when a post's words slipped into Pidgin ("dey", "wahala",
 * "no fit", "go handle the rest"), so it is written again before it goes out. One clear Pidgin word is enough; the
 * softer ones (words that are also English, like "chop") count only in pairs. Pure Java.
 */
public final class PlainEnglish {
    private PlainEnglish() {
    }

    /** What a post in Pidgin is written again as. */
    public static final String REWRITE = "in standard English (no Pidgin or slang)";

    /** The rule the writer is given. */
    public static final String RULE = " Write in clear standard English, never Pidgin or slang (no “dey”, “wahala”,"
            + " “no fit”, “abeg”); prices in naira exactly as given.";

    private static final Pattern STRONG = Pattern.compile("(?i)\\b(?:dey|una|wahala|abeg|wetin|sabi|comot|pikin|oya|abi|shey"
            + "|no fit|e no|na im|na so|tell am|call am|make we|sharp sharp|no be|e reach|gas reach|go handle|wan|o\\s*jare"
            + "|how far|i beg|e be|una go|dem)\\b");
    private static final Pattern SOFT = Pattern.compile("(?i)\\b(?:sef|chop|small small|o!|plenty plenty|na)\\b");

    /** True when the words read as Pidgin. */
    public static boolean pidgin(String text) {
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        String t = text.replaceAll("(?i)https?://\\S+|wa\\.me/\\S+", " ");
        if (STRONG.matcher(t).find()) {
            return true;
        }
        Matcher m = SOFT.matcher(t);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n >= 2;
    }
}
