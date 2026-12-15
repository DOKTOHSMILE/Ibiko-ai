package ai.ibiko.chat.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The marketing screens' shared pieces (the plan's design system): stat tile, goal bar, status chip, action card,
 * post card and empty state. Built in code from {@link Ui}'s colours, so light and dark follow the theme.
 */
final class Cards {
    private Cards() {
    }

    static final int RED = 0xFFE0605E;

    /** What a chip says about something: fine, needs a look, wrong, or just information. */
    enum Tone { OK, WARN, BAD, INFO }

    static int color(Tone t) {
        switch (t) {
            case OK: return Ui.GREEN;
            case WARN: return Ui.AMBER;
            case BAD: return RED;
            default: return Ui.BLUE;
        }
    }

    /** A card's frame: rounded, bordered, padded. */
    static LinearLayout box(Context c) {
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(c, 14);
        b.setPadding(p, p, p, p);
        b.setBackground(Ui.round(c, Ui.CARD, Ui.BORDER, 16));
        return b;
    }

    /** A small label over a card ("GOAL", "TODAY"). */
    static TextView label(Context c, String s) {
        TextView t = Ui.text(c, s.toUpperCase(java.util.Locale.ROOT), 11, Ui.SUB, true);
        t.setLetterSpacing(0.08f);
        return t;
    }

    /** A short coloured word on a tinted pill: "Posted", "Waiting", "Failed". */
    static TextView chip(Context c, String s, Tone tone) {
        int col = color(tone);
        TextView t = Ui.text(c, s, 12, col, true);
        int h = Ui.dp(c, 10), v = Ui.dp(c, 3);
        t.setPadding(h, v, h, v);
        t.setBackground(Ui.round(c, (col & 0x00FFFFFF) | 0x26000000, 0, 12));
        return t;
    }

    /** One number with its label, e.g. "Posted" over "12", "this week" under. */
    static LinearLayout statTile(Context c, String label, String value, String sub) {
        LinearLayout b = box(c);
        // one line each, shrunk to fit: tiles side by side keep the same size whatever their words
        b.addView(Ui.oneLine(label(c, label)));
        b.addView(Ui.oneLine(Ui.text(c, value, 22, Ui.TEXT, true)));
        b.addView(Ui.oneLine(Ui.text(c, sub == null ? "" : sub, 12, Ui.SUB, false)));
        return b;
    }

    /** Tiles side by side, sharing the width. */
    static LinearLayout row(Context c, View... tiles) {
        LinearLayout r = new LinearLayout(c);
        for (int i = 0; i < tiles.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i > 0) {
                lp.leftMargin = Ui.dp(c, 8);
            }
            r.addView(tiles[i], lp);
        }
        return r;
    }

    /** How far a goal is: done of target, filled to that share (a target of 0 shows an empty track). */
    static int percent(double done, double target) {
        if (target <= 0 || done <= 0) {
            return 0;
        }
        return (int) Math.min(100, Math.round(done * 100.0 / target));
    }

    /** The goal with its bar: "12 of 30 customers", filled 40%. */
    static LinearLayout goalBar(Context c, String title, double done, double target, String unit, String sub) {
        LinearLayout b = box(c);
        b.addView(label(c, "Goal"));
        b.addView(Ui.text(c, title, 15, Ui.TEXT, true));
        int pct = percent(done, target);
        if (target > 0) {
            b.addView(Ui.text(c, fmt(done) + " of " + fmt(target) + " " + unit + " (" + pct + "%)", 13, Ui.SUB, false));
            FrameLayout track = new FrameLayout(c);
            track.setBackground(Ui.round(c, Ui.TRACK, 0, 6));
            LinearLayout fill = new LinearLayout(c);
            View bar = new View(c);
            bar.setBackground(Ui.round(c, Ui.ACCENT, 0, 6));
            fill.addView(bar, new LinearLayout.LayoutParams(0, -1, pct));
            fill.addView(new View(c), new LinearLayout.LayoutParams(0, -1, 100 - pct));
            track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(c, 10));
            lp.topMargin = Ui.dp(c, 8);
            b.addView(track, lp);
        }
        if (sub != null && !sub.isEmpty()) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = Ui.dp(c, 8);
            b.addView(Ui.text(c, sub, 13, Ui.TEXT, false), lp);
        }
        return b;
    }

    /** Something waiting for the owner: what it is, why, and the one button that deals with it. */
    static LinearLayout actionCard(Context c, String label, String body, String button, View.OnClickListener tap) {
        LinearLayout b = box(c);
        b.addView(label(c, label));
        TextView t = Ui.text(c, body, 15, Ui.TEXT, false);
        t.setLineSpacing(0, 1.15f);
        b.addView(t);
        if (button != null && tap != null) {
            TextView go = Ui.button(c, button, true);
            go.setOnClickListener(tap);
            b.addView(go, Ui.wide(c, 10));
        }
        return b;
    }

    /** One post: when and where, its words cut to three lines, and its state as a chip. */
    static LinearLayout postCard(Context c, String when, String network, String words, String state, Tone tone) {
        LinearLayout b = box(c);
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(c, when + (network.isEmpty() ? "" : " · " + network), 13, Ui.SUB, false),
                new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(chip(c, state, tone));
        b.addView(top);
        TextView w = Ui.text(c, words, 14, Ui.TEXT, false);
        w.setMaxLines(3);
        w.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.addView(w, Ui.wide(c, 6));
        return b;
    }

    /** Nothing here yet: what this place is for, and how to fill it. */
    static LinearLayout emptyState(Context c, String title, String body, String button, View.OnClickListener tap) {
        LinearLayout b = box(c);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView h = Ui.text(c, title, 16, Ui.TEXT, true);
        h.setGravity(Gravity.CENTER);
        b.addView(h);
        TextView t = Ui.text(c, body, 14, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        b.addView(t, Ui.wide(c, 6));
        if (button != null && tap != null) {
            TextView go = Ui.button(c, button, true);
            go.setOnClickListener(tap);
            b.addView(go, Ui.wide(c, 12));
        }
        return b;
    }

    static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.US, "%.1f", v);
    }
}
