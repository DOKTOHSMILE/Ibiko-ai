package ai.ibiko.chat.ui;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The non-marketing tools (coding, the shell, the network, the models, learning): nothing is deleted, they sit under
 * Settings in Advanced and stay off the main screens. "Show advanced tools in the menu" puts them back in the chat menu.
 */
public final class Advanced {
    private Advanced() {
    }

    /** The prefs file Settings' toggles write. */
    public static final String PREFS = "ibiko";
    /** Whether the advanced tools are in the chat menu. */
    public static final String SHOW = "show_advanced_tools";
    /** The "What's new" card on Home, shown until it is closed. */
    public static final String SEEN = "whats_new_r2_seen";

    /** The Settings sections that are folded under Advanced. */
    static final java.util.List<String> SECTIONS = java.util.Arrays.asList("Chat", "Ibiko v1 and learning",
            "Work and actions", "Models", "Web and services", "Coding", "Ibiko network");

    static boolean isAdvanced(String section) {
        return SECTIONS.contains(section);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Whether the chat menu shows the advanced tools (off by default). */
    public static boolean inMenu(Context c) {
        return prefs(c).getBoolean(SHOW, false);
    }

    /** Whether Home still shows the "What's new" card. */
    static boolean whatsNew(Context c) {
        return !prefs(c).getBoolean(SEEN, false);
    }

    static void closeWhatsNew(Context c) {
        prefs(c).edit().putBoolean(SEEN, true).apply();
    }

    static final String WHATS_NEW = "Ibiko is now your marketing manager. Home shows your goal, what needs you and"
            + " your week. Coding, the Ibiko network and model settings are in Settings › Advanced. The ⋮ menu on Home"
            + " opens everything else.";
}
