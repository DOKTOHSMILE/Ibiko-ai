package ai.ibiko.marketing;

import java.util.Locale;

/**
 * The mood of a customer's last message, for the Inbox chip: Unhappy (a complaint: answer first), Keen (ready to buy),
 * Curious (asking) or none. Reads plain English and common Nigerian Pidgin. Pure Java.
 */
public final class Mood {
    private Mood() {
    }

    public static final String UNHAPPY = "Unhappy", KEEN = "Keen", CURIOUS = "Curious";

    private static final String[] UNHAPPY_WORDS = {"not happy", "disappointed", "angry", "refund", "fake", "scam", "rubbish",
            "useless", "bad service", "never arrived", "not arrive", "not deliver", "still waiting", "too late", "wahala",
            "nonsense", "broken", "spoilt", "spoiled", "complain", "return it", "give me my money", "money back", "cheat",
            "i no like", "not what i ordered", "wrong item"};
    private static final String[] KEEN_WORDS = {"i want", "i'll take", "i will take", "i go take", "send account",
            "account number", "how do i pay", "how i go pay", "i have paid", "i don pay", "i've paid", "order", "buy",
            "deliver to", "send it", "reserve", "book me", "keep one for me", "i need it"};
    private static final String[] CURIOUS_WORDS = {"how much", "price", "available", "colour", "color", "size", "do you have",
            "where are you", "location", "how far", "wetin be", "last price", "discount", "delivery fee"};

    /** The customer's last message from them ("them: …"), lower case, or "". */
    static String last(Customer c) {
        for (int i = c.chat.size() - 1; i >= 0; i--) {
            String line = c.chat.get(i);
            if (line.startsWith("them: ")) {
                return line.substring(6).toLowerCase(Locale.ROOT);
            }
        }
        return "";
    }

    /** Unhappy, Keen, Curious or "" from their last message; a complaint wins over everything else. */
    public static String of(Customer c) {
        String s = last(c);
        if (s.isEmpty()) {
            return "";
        }
        if (any(s, UNHAPPY_WORDS)) {
            return UNHAPPY;
        }
        if (any(s, KEEN_WORDS)) {
            return KEEN;
        }
        return any(s, CURIOUS_WORDS) || s.contains("?") ? CURIOUS : "";
    }

    private static boolean any(String s, String[] words) {
        for (String w : words) {
            if (s.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
