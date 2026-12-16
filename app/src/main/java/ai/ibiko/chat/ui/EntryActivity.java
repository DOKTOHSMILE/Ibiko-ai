package ai.ibiko.chat.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.lang.ref.WeakReference;

/**
 * Typing into a text box on one of the tabs happens here, on a page of its own: the tab keeps its bottom bar where it
 * is, with no keyboard pushing it up. Done puts the words back in the box on the tab; Back leaves it as it was.
 */
public class EntryActivity extends AppCompatActivity {
    static final String HINT = "hint", VALUE = "value", TYPE = "type", MULTI = "multi";

    /** The box on the tab waiting for the words (one at a time: there is only one keyboard). */
    private static WeakReference<EditText> waiting = new WeakReference<EditText>(null);

    private EditText box;

    /** Opens the page to type into a tab's box. */
    static void open(Context c, EditText from) {
        waiting = new WeakReference<EditText>(from);
        boolean multi = (from.getInputType() & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        Intent i = new Intent(c, EntryActivity.class)
                .putExtra(HINT, from.getHint() == null ? "" : from.getHint().toString())
                .putExtra(VALUE, from.getText().toString())
                .putExtra(TYPE, from.getInputType())
                .putExtra(MULTI, multi);
        if (!(c instanceof android.app.Activity) && !(c instanceof TabPage)) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        c.startActivity(i);
    }

    /** Makes a box on a tab open this page when tapped, instead of raising the keyboard over the tabs. */
    static void bind(final EditText e) {
        e.setShowSoftInputOnFocus(false);
        e.setFocusable(false);
        e.setFocusableInTouchMode(false);
        e.setCursorVisible(false);
        e.setLongClickable(false);
        e.setOnClickListener(v -> open(v.getContext(), e));
        e.setOnFocusChangeListener((v, has) -> { // a later setInputType makes it focusable again
            if (has) {
                v.clearFocus();
                open(v.getContext(), e);
            }
        });
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        Intent in = getIntent();
        String hint = in.getStringExtra(HINT);
        boolean multi = in.getBooleanExtra(MULTI, false);

        // the frame (title, Done, the box) is res/layout/screen_entry.xml
        Screen s = Screen.of(this, ai.ibiko.R.layout.screen_entry);
        LinearLayout root = s.column();
        Ui.look(s.title, 17, Ui.TEXT, true).setText(hint == null || hint.isEmpty() ? "Type" : hint);
        TextView done = s.button(ai.ibiko.R.id.entry_done, true);
        done.setOnClickListener(v -> done());
        box = Ui.fieldLook(s.find(ai.ibiko.R.id.entry_box), hint == null ? "" : hint, saved != null ? saved.getString(VALUE, "")
                : in.getStringExtra(VALUE) == null ? "" : in.getStringExtra(VALUE), false, multi);
        int type = in.getIntExtra(TYPE, 0);
        if (type != 0) {
            box.setInputType(type);
        }
        if (multi) {
            box.setMinLines(5);
            box.setMaxLines(12);
        }
        box.setImeOptions(multi ? android.view.inputmethod.EditorInfo.IME_ACTION_NONE
                : android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        box.setOnEditorActionListener((v, action, ev) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                done();
                return true;
            }
            return false;
        });

        setContentView(root);
        Ui.fitInsets(root);
        box.requestFocus();
        box.setSelection(box.getText().length());
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(VALUE, box.getText().toString());
    }

    /** Puts the words in the tab's box and goes back to it. */
    void done() {
        EditText to = waiting.get();
        if (to != null) {
            to.setText(box.getText().toString());
        }
        waiting = new WeakReference<EditText>(null);
        finish();
    }

    /** The box this page will fill (for tests). */
    static EditText waitingFor() {
        return waiting.get();
    }
}
