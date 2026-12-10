package ai.ibiko.chat;

import java.util.ArrayList;
import java.util.List;

/**
 * The questions a reply asks the person ("Who's your ideal customer? Which platforms should I focus on?"), so several
 * at once can be answered in a form, one box each, and sent together. Pure Java, tested without a phone.
 */
public final class ReplyQuestions {
    private ReplyQuestions() {
    }

    /** At most this many boxes in the form. */
    static final int MOST = 6;

    /** The question sentences in {@code reply}, in order: each ends with "?", short enough to be one question. */
    public static List<String> of(String reply) {
        List<String> out = new ArrayList<String>();
        if (reply == null || reply.indexOf('?') < 0) {
            return out;
        }
        String words = ReplyButtons.split(reply).text.replaceAll("```[\\s\\S]*?```", " ");
        for (String line : words.split("\n")) {
            String l = line.trim().replaceFirst("^([-*•]|\\d+[.)])\\s+", "").replace("**", "");
            // each sentence of the line on its own: "Thanks! Who buys most? And where?" asks two things
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("[^.!?]*\\?").matcher(l);
            while (m.find()) {
                String q = m.group().trim().replaceFirst("^(Also|And|So|Then),?\\s+", "");
                if (q.length() >= 8 && q.length() <= 220 && !out.contains(q) && out.size() < MOST) {
                    out.add(Character.toUpperCase(q.charAt(0)) + q.substring(1));
                }
            }
        }
        return out;
    }

    /** The answers as one message: each answered question and its answer; "" when nothing was answered. */
    public static String answered(List<String> questions, List<String> answers) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < questions.size() && i < answers.size(); i++) {
            String a = answers.get(i) == null ? "" : answers.get(i).trim();
            if (a.isEmpty()) {
                continue;
            }
            if (b.length() > 0) {
                b.append('\n');
            }
            b.append(questions.get(i)).append(' ').append(a);
        }
        return b.toString();
    }
}
