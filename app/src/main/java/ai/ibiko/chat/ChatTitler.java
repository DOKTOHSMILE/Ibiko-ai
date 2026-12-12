package ai.ibiko.chat;

import java.util.Locale;

/**
 * A short title for a chat that has none worth the name ("New chat", "Chat", or its first message cut off at 48
 * letters): made from what the chat is about once it has its first answer. The model is asked for a few words; when
 * no model answers, the first question is trimmed to its point. Pure Java, so it is tested without a phone.
 */
public final class ChatTitler {
    private ChatTitler() {
    }

    public static final String SYSTEM = "You name chats. Reply with only a title of 2 to 6 words for the conversation:"
            + " what it is about, in the person's language, no quotes, no full stop, no emoji. Never use names, phone"
            + " numbers or other personal details.";

    /** Whether this chat should get a title made for it now: not named by the person, not titled yet, answered once. */
    public static boolean wanted(ChatBook.Section s) {
        if (s == null || s.named || s.titled) {
            return false;
        }
        boolean asked = false, answered = false;
        for (ChatBook.Message m : s.messages) {
            asked |= "user".equals(m.role) && "text".equals(m.kind);
            answered |= !"user".equals(m.role) && "text".equals(m.kind);
        }
        return asked && answered;
    }

    /** What the model reads: the start of the chat, short. */
    public static String prompt(ChatBook.Section s) {
        StringBuilder b = new StringBuilder("The conversation:\n");
        int n = 0;
        for (ChatBook.Message m : s.messages) {
            if (!"text".equals(m.kind) || m.body == null || m.body.trim().isEmpty()) {
                continue;
            }
            String t = m.body.trim().replaceAll("\\s+", " ");
            b.append("user".equals(m.role) ? "Person: " : "Assistant: ").append(t.length() > 400 ? t.substring(0, 400) + "…" : t)
                    .append('\n');
            if (++n >= 4) {
                break;
            }
        }
        return b.append("\nTitle:").toString();
    }

    /** The model's reply as a title: one line, no quotes or label, at most 6 words; "" when it isn't one. */
    public static String clean(String reply) {
        if (reply == null) {
            return "";
        }
        String t = reply.trim().split("\n")[0].replaceFirst("(?i)^title\\s*:\\s*", "").replaceAll("^[\"'“”*#\\s]+|[\"'“”*.!\\s]+$", "").trim();
        String[] words = t.split("\\s+");
        if (t.isEmpty() || words.length > 8 || t.length() > 60) {
            return words.length > 8 ? String.join(" ", java.util.Arrays.copyOf(words, 6)) : "";
        }
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** Without a model: the first question, its asking words taken off, cut to 6 words. */
    public static String fallback(ChatBook.Section s) {
        String first = "";
        for (ChatBook.Message m : s.messages) {
            if ("user".equals(m.role) && "text".equals(m.kind) && m.body != null && !m.body.trim().isEmpty()) {
                first = m.body.trim();
                break;
            }
        }
        String t = first.replaceFirst("^/+", "").split("[\\n.?!]", 2)[0].trim();
        t = t.replaceFirst("(?i)^(hi|hello|hey)[,!\\s]+", "")
                .replaceFirst("(?i)^(please\\s+)?(can|could|would|will) you( please)?\\s+", "")
                .replaceFirst("(?i)^(i want( you)? to|i need( you)? to|i'd like( you)? to|help me( to)?|please)\\s+", "");
        String[] words = t.split("\\s+");
        if (t.isEmpty()) {
            return "";
        }
        if (words.length > 6) {
            t = String.join(" ", java.util.Arrays.copyOf(words, 6));
        }
        t = t.replaceAll("[,:;\\-]+$", "");
        if (t.isEmpty()) {
            return ""; // a first message of only punctuation ("---") names nothing
        }
        return t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
    }
}
