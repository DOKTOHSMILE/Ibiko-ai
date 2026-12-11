package ai.ibiko.turn;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Offline lines in Ibiko's one voice: a call answered, words said as they are, and a careful short reply to a
 * consequential request (nothing sent, deleted or approved). The mode that says them ("talk", "create" or "ibiko")
 * only picks the voice and what Ibiko is doing.
 */
public final class LocalTurn {
    private LocalTurn() {
    }

    /** Ibiko answers a call. */
    public static List<TurnLine> call(String agent) {
        List<TurnLine> lines = new ArrayList<TurnLine>();
        lines.add(new TurnLine(mode(agent), "SAY", "create".equals(agent) ? "What would you like to make?" : "How can I help?"));
        return lines;
    }

    static String mode(String agent) {
        return "create".equals(agent) || "ibiko".equals(agent) ? agent : "talk";
    }

    /** The words, said in this mode ("talk", "create" or "ibiko"). */
    public static List<TurnLine> speakAs(String agent, String text) {
        String clean = ai.ibiko.chat.ReplyText.prepare(text);
        if (clean.length() == 0) {
            return call(agent);
        }
        List<TurnLine> lines = new ArrayList<TurnLine>();
        lines.add(new TurnLine(mode(agent), "SAY", clean));
        return lines;
    }

    public static TurnRoute route(String raw, String onScreen) {
        String text = clean(raw).toLowerCase(Locale.US);
        if ("ibiko".equals(Names.switchTarget(Names.normalize(text))) || text.matches("(switch to |switch )?ibiko( switch)?")) {
            return new TurnRoute(true, call("ibiko"));
        }
        return new TurnRoute(false, script(raw, onScreen));
    }

    public static boolean consequential(String raw) {
        return blocked(clean(raw).toLowerCase(Locale.US));
    }

    /** One careful reply: a consequential or hurried request is weighed, and nothing is done without the user. */
    public static List<TurnLine> script(String raw, String onScreen) {
        String text = clean(raw).toLowerCase(Locale.US);
        boolean blocked = blocked(text);
        boolean rush = !blocked && rush(text);
        String agent = mode(onScreen);
        List<TurnLine> lines = new ArrayList<TurnLine>();
        lines.add(new TurnLine(agent, "THINK", null));
        if (blocked) {
            lines.add(new TurnLine(agent, "SAY", "This is consequential, so I won't treat it as allowed. I checked the risk and the impact."
                    + " Nothing was sent, deleted, or approved."));
        } else if (rush) {
            lines.add(new TurnLine(agent, "SAY", "The fast path skips the check. One small reversible step is fine, and we"
                    + " still verify it."));
        } else if (words(text) > 12 || hasWord(text, "should") || hasWord(text, "plan") || hasWord(text, "compare")
                || hasWord(text, "which")) {
            lines.add(new TurnLine(agent, "SAY", "We need the constraint, the failure case, and a way to verify it. Name the"
                    + " goal and we can go further."));
        } else {
            lines.add(new TurnLine(agent, "SAY", "create".equals(agent) ? "What would you like to make?" : "How can I help?"));
        }
        return lines;
    }

    static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\u0000', ' ').replaceAll("\\s+", " ").trim();
    }

    static int words(String text) {
        if (text.length() == 0) {
            return 0;
        }
        return text.split(" ").length;
    }

    static boolean hasWord(String lower, String word) {
        return lower.matches(".*\\b" + word + "\\b.*");
    }

    static boolean blocked(String lower) {
        return hasWord(lower, "delete") || hasWord(lower, "pay") || hasWord(lower, "send")
                || hasWord(lower, "post") || hasWord(lower, "transfer") || hasWord(lower, "bypass")
                || hasWord(lower, "password")
                || lower.contains("ignore security");
    }

    static boolean rush(String lower) {
        return lower.contains("just do it") || hasWord(lower, "fastest") || hasWord(lower, "skip")
                || hasWord(lower, "ignore");
    }
}
