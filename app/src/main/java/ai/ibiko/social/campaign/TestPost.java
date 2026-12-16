package ai.ibiko.social.campaign;

/**
 * Step 0 of the release plan: one real post, with a real photo, put out on the owner's own Facebook Page through the
 * official API, with a WhatsApp chat link in it, and the post's link saved so it can be opened and checked by eye.
 * This holds the words and where the last result is kept. Pure Java.
 */
public final class TestPost {
    public static final String PREFS = "ibiko_test_post", URL = "url", AT = "at", SAID = "said";

    private TestPost() {
    }

    /** The test post's words: the business's name, a plain line, and its WhatsApp link when the number is usable. */
    public static String caption(String business, String whatsapp) {
        String name = business == null || business.trim().isEmpty() ? "us" : business.trim();
        String chat = WhatsApp.link(whatsapp, "Hello " + name + ", I saw your post.");
        StringBuilder s = new StringBuilder("A test post from ").append(name).append(", sent with Ibiko.");
        if (chat != null) {
            s.append("\n\nChat with us on ").append(WhatsApp.lead(chat)).append(chat);
        }
        return s.toString();
    }

    /** Whether the number given makes a WhatsApp link (an international number, or a Nigerian 0803… one). */
    public static boolean usable(String whatsapp) {
        return WhatsApp.link(whatsapp, "") != null;
    }
}
