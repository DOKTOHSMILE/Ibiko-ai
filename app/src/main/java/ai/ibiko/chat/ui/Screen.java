package ai.ibiko.chat.ui;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A screen's frame from its XML layout (res/layout/screen_*.xml): the top bar with Back and the title, the scroll and
 * the body. The layout holds the structure, sizes and words; this gives it the app's colours (light or dark), which
 * are chosen when the app starts. The cards that change with the data are added to {@link #body} in code.
 */
final class Screen {
    final View root;
    /** The top bar, or null on a screen without one. */
    final LinearLayout head;
    /** The title in the top bar, or null. */
    final TextView title;
    /** The column the screen fills in code, or null on a screen without one. */
    final LinearLayout body;

    private Screen(View root) {
        this.root = root;
        this.head = root.findViewById(ai.ibiko.R.id.page_head);
        this.title = root.findViewById(ai.ibiko.R.id.page_title);
        this.body = root.findViewById(ai.ibiko.R.id.page_body);
    }

    /** Inflates the layout and styles its shared parts; Back closes the screen. */
    static Screen of(Activity a, int layout) {
        View root = LayoutInflater.from(a).inflate(layout, null, false);
        root.setBackgroundColor(Ui.BG);
        Screen s = new Screen(root);
        if (s.title != null) {
            Ui.look(s.title, 19, Ui.TEXT, true);
        }
        ImageView back = root.findViewById(ai.ibiko.R.id.page_back);
        if (back != null) {
            Ui.iconLook(back, Ui.ACCENT);
            back.setOnClickListener(v -> a.finish());
        }
        return s;
    }

    /** The screen's root as the LinearLayout every frame is. */
    LinearLayout column() {
        return (LinearLayout) root;
    }

    @SuppressWarnings("unchecked")
    <T extends View> T find(int id) {
        return (T) root.findViewById(id);
    }

    /** A button in the layout, in the app's look. */
    TextView button(int id, boolean primary) {
        return Ui.buttonLook(find(id), primary);
    }

    /** A line of words in the layout, in the app's look. */
    TextView text(int id, float sp, int color, boolean bold) {
        return Ui.look(find(id), sp, color, bold);
    }
}
