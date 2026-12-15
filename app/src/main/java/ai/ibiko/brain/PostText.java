package ai.ibiko.brain;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a post the brain asked for (§AC) really is: its picture, its paragraphs, and whether it was already sent.
 * Pure Java.
 */
public final class PostText {
    private PostText() {
    }

    private static final Pattern PICTURE = Pattern.compile(
            "^(?:please )?(post on \\w+) with (?:an? |the )?(?:image|picture|photo|pic) (?:of |showing )?([^:]{2,200}): (.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** "post on facebook with an image of the Nigerian flag: text" as {"post on facebook: text", "the Nigerian flag"}. */
    public static String[] picture(String what) {
        String t = what == null ? "" : what.trim();
        Matcher m = PICTURE.matcher(t);
        if (!m.matches()) {
            return new String[] {t, ""};
        }
        return new String[] {m.group(1) + ": " + m.group(3).trim(), m.group(2).trim()};
    }

    /**
     * The post as it was written in the chat, paragraphs and all: the brain's code carries it on one line, so the
     * same words are looked for in what was said and that copy is used. The flat text when none has it.
     */
    public static String paragraphs(String flat, List<String> said) {
        if (flat == null || flat.trim().isEmpty() || said == null) {
            return flat;
        }
        String want = squash(flat);
        if (want.length() < 40) {
            return flat;
        }
        for (String s : said) {
            String found = find(want, s == null ? "" : s);
            if (found != null) {
                return found;
            }
        }
        return flat;
    }

    /** The part of {@code source} whose words, spacing ignored, are {@code want}; with its own line breaks. */
    static String find(String want, String source) {
        StringBuilder sq = new StringBuilder();
        int[] at = new int[source.length()];
        for (int i = 0; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (!Character.isWhitespace(ch)) {
                at[sq.length()] = i;
                sq.append(ch);
            }
        }
        int from = sq.indexOf(want);
        if (from < 0) {
            return null;
        }
        int end = at[from + want.length() - 1] + 1;
        String out = source.substring(at[from], end).trim();
        return out.indexOf('\n') < 0 ? null : out; // nothing to restore
    }

    private static String squash(String s) {
        return s.replaceAll("\\s+", "");
    }

    /** The same post, whatever its spacing or case: two of these are one post. */
    public static String key(String network, String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        return (network == null ? "" : network) + ":" + Integer.toHexString(t.hashCode()) + ":" + t.length();
    }

    /** How long the same post isn't sent again to the same network. */
    public static final long AGAIN_MS = 24 * 3_600_000L;
}
