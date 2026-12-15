package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;

/**
 * The newsletter goes only to customers who agreed to get news. Email goes out as one message with everyone in BCC,
 * so nobody sees another's address; WhatsApp goes one customer at a time. Pure Java.
 */
public final class Newsletter {
    private Newsletter() {
    }

    /** The customers who agreed, newest first. */
    public static List<Customer> audience(List<Customer> all) {
        List<Customer> out = new ArrayList<Customer>();
        for (Customer c : all) {
            if (c.optIn) {
                out.add(c);
            }
        }
        out.sort((a, b) -> Long.compare(b.lastAt, a.lastAt));
        return out;
    }

    /** The audience's email addresses (those that look like one, each once). */
    public static List<String> emails(List<Customer> audience) {
        List<String> out = new ArrayList<String>();
        for (Customer c : audience) {
            String e = c.email.trim();
            if (e.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") && !out.contains(e)) {
                out.add(e);
            }
        }
        return out;
    }

    /** A first draft: what's new, with the products in stock, and how to stop getting it. */
    public static String draft(String business, List<String> products) {
        String from = business == null || business.trim().isEmpty() ? "us" : business.trim();
        StringBuilder s = new StringBuilder("Hello! Here's what's new at " + from + " this month.\n");
        int n = 0;
        for (String p : products) {
            if (p != null && !p.trim().isEmpty() && n < 5) {
                s.append("\n• ").append(p.trim());
                n++;
            }
        }
        if (n > 0) {
            s.append('\n');
        }
        return s.append("\nReply to order. Reply STOP if you'd rather not get these.").toString();
    }

    /** Whether a message says they want no more news. */
    public static boolean stops(String message) {
        return message != null && message.trim().matches("(?is)\\s*(stop|unsubscribe)\\b.*");
    }
}
