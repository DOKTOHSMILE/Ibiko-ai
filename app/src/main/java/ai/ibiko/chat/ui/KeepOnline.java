package ai.ibiko.chat.ui;

import android.app.Activity;
import android.widget.LinearLayout;

/** The "Keep Ibiko online" card: shown only when Data Saver or battery saving would cut Ibiko off while minimised. */
final class KeepOnline {
    private KeepOnline() {
    }

    /** Adds the card to {@code into} when something would cut Ibiko off; nothing otherwise. */
    static void card(final Activity a, LinearLayout into) {
        final String why = ai.ibiko.main.NetKeep.blocked(a);
        if (why.isEmpty()) {
            return;
        }
        LinearLayout card = Cards.actionCard(a, "Keep Ibiko online", ai.ibiko.main.NetKeep.why(why),
                "data".equals(why) ? "Allow background data" : "Let Ibiko run in the background",
                v -> ai.ibiko.main.NetKeep.fix(a, why));
        card.setTag("keep_online");
        into.addView(card, Ui.wide(a, 12));
    }
}
