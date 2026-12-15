package ai.ibiko.marketing;

import android.content.Context;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * WhatsApp chats into the Inbox, when the owner turns it on: a message from someone new becomes a customer card (their
 * name or number and the message), and later messages go on their card, in the business now in use. Off, WhatsApp
 * messages that aren't a campaign's are ignored and nothing of them is kept. Groups are never read.
 */
public final class WhatsAppInbox {
    static final String PREFS = "whatsapp_inbox", ON = "on";

    private WhatsAppInbox() {
    }

    public static boolean on(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ON, false);
    }

    public static void set(Context c, boolean on) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ON, on).apply();
    }

    /** Keeps one message on its sender's card, when the switch is on. */
    public static void record(Context c, String who, String message, long at) {
        if (!on(c)) {
            return;
        }
        CustomerStore store = CustomerStore.of(c);
        Customer card = take(store.all(), who, message, at);
        if (card == null) {
            return;
        }
        try {
            store.put(card);
        } catch (IOException ignored) {
            // the next message tries again
        }
    }

    /**
     * The card a message goes on, with the message added: the sender's (matched by number, else by name), or a new one.
     * Null when there is nothing to keep: no sender, a call or a repeat of the last message.
     */
    static Customer take(List<Customer> all, String who, String message, long at) {
        String name = who == null ? "" : who.replaceAll("\\s*\\(\\d+ messages?\\)\\s*$", "").trim();
        String words = message == null ? "" : message.trim();
        if (name.isEmpty() || words.isEmpty() || words.matches("(?i)(missed )?(voice|video) call.*")) {
            return null;
        }
        String digits = name.replaceAll("[\\s+()-]", "");
        boolean number = digits.matches("\\d{7,15}");
        Customer card = null;
        for (Customer x : all) {
            String phone = x.phone.replaceAll("\\D", "");
            if (number ? !phone.isEmpty() && last(phone, 10).equals(last(digits, 10))
                    : x.name.trim().equalsIgnoreCase(name)) {
                card = x;
                break;
            }
        }
        if (card == null) {
            card = new Customer();
            card.id = Inbox.newId(at, number ? digits : "");
            card.at = at;
            card.source = "WhatsApp";
            if (number) {
                card.phone = name;
            } else {
                card.name = name;
            }
        } else if (!card.chat.isEmpty() && card.chat.get(card.chat.size() - 1).equals("them: " + words)) {
            return null; // the same notification shown again
        }
        card.heard(words, at);
        return card;
    }

    private static String last(String digits, int n) {
        return (digits.length() > n ? digits.substring(digits.length() - n) : digits).toLowerCase(Locale.ROOT);
    }
}
