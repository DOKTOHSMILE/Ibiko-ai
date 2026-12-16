package ai.ibiko.chat.ui;

import android.app.Activity;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Marking several items on a list to delete them together. "Select" above the list turns it on; then a tap on an item
 * marks or unmarks it, and the bar shows how many are marked with Select all, Delete and Cancel. Delete asks first.
 */
final class Select {
    final Set<String> chosen = new LinkedHashSet<String>();
    boolean on;

    /**
     * The bar above the list. {@code ids}: every item now shown; {@code noun}: one item's name ("chat"), {@code nouns}
     * the plural; {@code note}: what deleting does, for the question ("" for none).
     */
    View bar(Activity a, List<String> ids, String noun, String nouns, String note, Runnable redraw, Consumer<Set<String>> delete) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setTag("select_bar");
        if (ids.isEmpty()) {
            on = false;
            chosen.clear();
            return row;
        }
        chosen.retainAll(ids); // an item that left the list is no longer marked
        if (!on) {
            TextView start = Ui.text(a, "Select", 14, Ui.ACCENT, true);
            start.setTag("select_start");
            start.setMinHeight(Ui.dp(a, 40));
            start.setGravity(Gravity.CENTER_VERTICAL);
            start.setOnClickListener(v -> {
                on = true;
                redraw.run();
            });
            row.addView(start);
            return row;
        }
        TextView count = Ui.text(a, chosen.size() + " selected", 14, Ui.TEXT, true);
        count.setTag("select_count");
        row.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));
        boolean every = chosen.size() == ids.size();
        row.addView(action(a, every ? "Clear" : "Select all", Ui.ACCENT, "select_all", () -> {
            if (every) {
                chosen.clear();
            } else {
                chosen.addAll(ids);
            }
            redraw.run();
        }));
        TextView del = action(a, "Delete", chosen.isEmpty() ? Ui.SUB : 0xFFE5484D, "select_delete", () -> {
            if (chosen.isEmpty()) {
                return;
            }
            final Set<String> going = new LinkedHashSet<String>(chosen);
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setTitle("Delete " + going.size() + " " + (going.size() == 1 ? noun : nouns) + "?")
                    .setMessage(note.isEmpty() ? null : note)
                    .setPositiveButton("Delete", (d, w) -> {
                        delete.accept(going);
                        chosen.clear();
                        on = false;
                        redraw.run();
                    })
                    .setNegativeButton("Keep", null)
                    .show();
        });
        row.addView(del);
        row.addView(action(a, "Cancel", Ui.SUB, "select_cancel", () -> {
            chosen.clear();
            on = false;
            redraw.run();
        }));
        return row;
    }

    private static TextView action(Activity a, String label, int colour, String tag, Runnable tap) {
        TextView t = Ui.text(a, label, 14, colour, true);
        t.setTag(tag);
        t.setMinHeight(Ui.dp(a, 40));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 4), 0);
        t.setOnClickListener(v -> tap.run());
        return t;
    }

    /**
     * The item as the list shows it: itself when not selecting; while selecting, covered so a tap anywhere on it marks
     * or unmarks it (its own buttons wait), with a tick in the corner when marked.
     */
    View item(Activity a, String id, View view, Runnable redraw) {
        if (!on) {
            return view;
        }
        FrameLayout f = new FrameLayout(a);
        f.setTag("select_item_" + id);
        f.addView(view, new FrameLayout.LayoutParams(-1, -2));
        boolean marked = chosen.contains(id);
        View cover = new View(a);
        cover.setBackground(Ui.round(a, marked ? (Ui.ACCENT & 0x00FFFFFF) | 0x33000000 : Color.TRANSPARENT,
                marked ? Ui.ACCENT : Ui.SUB, 16));
        cover.setContentDescription(marked ? "Selected. Tap to unselect" : "Tap to select");
        cover.setOnClickListener(v -> {
            if (!chosen.remove(id)) {
                chosen.add(id);
            }
            redraw.run();
        });
        f.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        // the app's check icon (an image, never a character): ticked when marked, an empty ring when not
        android.widget.ImageView tick = new android.widget.ImageView(a);
        tick.setImageResource(marked ? ai.ibiko.R.drawable.ic_check : ai.ibiko.R.drawable.ic_circle_empty);
        tick.setColorFilter(Color.WHITE);
        int ip = Ui.dp(a, 4);
        tick.setPadding(ip, ip, ip, ip);
        tick.setBackground(Ui.round(a, marked ? Ui.ACCENT : 0x66000000, Color.WHITE, 14));
        int d = Ui.dp(a, 28);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(d, d, Gravity.TOP | Gravity.END);
        tp.topMargin = Ui.dp(a, 8);
        tp.rightMargin = Ui.dp(a, 8);
        f.addView(tick, tp);
        return f;
    }

    /** The ids, for {@link #bar}. */
    static <T> List<String> ids(List<T> items, java.util.function.Function<T, String> id) {
        List<String> out = new ArrayList<String>();
        for (T t : items) {
            out.add(id.apply(t));
        }
        return out;
    }
}
