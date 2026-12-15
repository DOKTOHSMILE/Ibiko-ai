package ai.ibiko.chat.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ai.ibiko.IconSize;

/**
 * The one look for choosing between options, everywhere in the app: each option is a row with a radio ring, its
 * name and (after " · ") a short line under it; the chosen one is filled in and outlined in the accent colour.
 * An option starting with "+ " is an action (add a business, add a model): a plus icon, no ring.
 */
public final class Choice {
    public interface Pick {
        void on(int which);
    }

    private Choice() {
    }

    /** One option's row: 56dp or more, the whole row is the tap target. */
    public static LinearLayout row(Context c, String option, boolean on) {
        boolean action = option.startsWith("+ ");
        String[] parts = (action ? option.substring(2) : option).split(" · ", 2);
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(c, 56));
        r.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 10));
        r.setBackground(Ui.round(c, on ? Ui.CARD_ON : Ui.CARD, on ? Ui.BORDER_ON : Ui.LINE, 14));
        r.setClickable(true);
        r.setFocusable(true);
        ImageView icon = Ui.icon(c, action ? ai.ibiko.R.drawable.ic_plus : on ? ai.ibiko.R.drawable.ic_radio_on
                : ai.ibiko.R.drawable.ic_radio_off, on || action ? Ui.ACCENT : Ui.SUB, IconSize.STANDARD);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        icon.setClickable(false);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24));
        il.rightMargin = Ui.dp(c, 14);
        r.addView(icon, il);
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(Ui.text(c, parts[0], 15, action ? Ui.ACCENT : Ui.TEXT, on || action));
        if (parts.length > 1) {
            words.addView(Ui.text(c, parts[1], 13, Ui.SUB, false));
        }
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        r.setContentDescription(parts[0] + (parts.length > 1 ? ". " + parts[1] : "") + (action ? "" : on ? ". Selected" : ". Not selected"));
        Ui.press(r);
        return r;
    }

    /** A list of rows (for a screen), each 6dp apart. */
    public static LinearLayout list(Context c, String[] options, int at, final Pick pick) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < options.length; i++) {
            final int which = i;
            LinearLayout r = row(c, options[i], i == at);
            r.setTag("choice_" + i);
            r.setOnClickListener(v -> pick.on(which));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = i == 0 ? 0 : Ui.dp(c, 6);
            box.addView(r, lp);
        }
        return box;
    }

    /** The options in a dialog: a tap picks one and closes it. */
    public static androidx.appcompat.app.AlertDialog show(Context a, String title, String[] options, int at, final Pick pick) {
        ScrollView scroll = new ScrollView(a);
        final androidx.appcompat.app.AlertDialog[] dialog = new androidx.appcompat.app.AlertDialog[1];
        LinearLayout box = list(a, options, at, which -> {
            if (dialog[0] != null) {
                dialog[0].dismiss();
            }
            pick.on(which);
        });
        int p = Ui.dp(a, 20);
        box.setPadding(p, Ui.dp(a, 8), p, Ui.dp(a, 4));
        scroll.addView(box);
        dialog[0] = new androidx.appcompat.app.AlertDialog.Builder(a).setTitle(title).setView(scroll)
                .setNegativeButton("Cancel", null).show();
        return dialog[0];
    }
}
