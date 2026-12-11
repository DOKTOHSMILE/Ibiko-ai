package ai.ibiko;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import androidx.appcompat.app.AppCompatActivity;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import ai.ibiko.act.Actions;
import ai.ibiko.brain.BrainAnswer;
import ai.ibiko.brain.LearningJournal;
import ai.ibiko.brain.OfflineBrain;
import ai.ibiko.brain.Onboarding;
import ai.ibiko.brain.PendingAction;
import ai.ibiko.stage.StageMode;
import ai.ibiko.stage.StageListener;
import ai.ibiko.stage.StageView;
import ai.ibiko.net.Connectivity;
import ai.ibiko.net.KnowledgeStore;
import ai.ibiko.net.SyncWorker;
import ai.ibiko.turn.LocalTurn;
import ai.ibiko.turn.TurnLine;
import ai.ibiko.turn.TurnRoute;
import ai.ibiko.voice.AmbientPad;
import ai.ibiko.voice.ListenBridge;
import ai.ibiko.voice.ListenCallback;
import ai.ibiko.voice.TalkBridge;

/** The composer's row of chips, dictation, and a fresh chat. Moved out of MainActivity. */
final class ComposerRow {
    private final MainActivity a;

    ComposerRow(MainActivity a) {
        this.a = a;
    }

    void toggleDictation() {
        android.widget.EditText field = a.findViewById(R.id.et_message);
        if (field == null || a.listen == null) {
            a.startListening(false);
            return;
        }
        if (a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.micAskedByHold = false;
            a.requestPermissions(new String[] { android.Manifest.permission.RECORD_AUDIO }, a.MIC);
            return;
        }
        if (a.dictation == null) {
            a.dictation = new ai.ibiko.voice.Dictation(field, a.findViewById(R.id.btn_voice), a.listen, a.getColor(R.color.accent), a::note);
        }
        if (a.talk != null && !a.dictation.active()) {
            a.talk.stop();
        }
        a.dictation.toggle();
    }

    void startNewChatSafely() {
        if (a.chats == null) {
            return;
        }
        // a new chat starts clean, on Talk: nothing still working, nothing carried over from the chat before
        if (a.generating || a.thinkPace != null) {
            a.stopGeneration();
        }
        if (a.chatPane != null) {
            a.chatPane.activityDrop();
        }
        // a clean start for all three: Create's and Ibiko's older chats stay in the list, but switching to them now opens
        // a new chat, not the old one
        ai.ibiko.chat.ChatBook.Section section = a.chats.freshForAll(StageView.TALK);
        if (a.chatPane != null) {
            a.chatPane.show();
        }
        a.examiner.clearTopic();
        a.selectPersona(section.persona);
        a.setThink(0, false); // a new chat starts on Ordinary, whatever the last chat was using
        a.closeDrawer();
        a.repaintThink(); // a new chat starts with its own tools
    }

    void bindQuickRow() {
        android.view.View tools = a.findViewById(R.id.chip_tools), shell = a.findViewById(R.id.chip_code),
                media = a.findViewById(R.id.chip_media), slash = a.findViewById(R.id.chip_slash);
        if (slash != null) {
            // a "/" in the box: the list of prompts Ibiko can run opens (ChatChrome), narrowed as more is typed
            slash.setOnClickListener(v -> {
                android.widget.EditText field = a.findViewById(R.id.et_message);
                if (field == null) {
                    return;
                }
                CharSequence now = field.getText();
                if (now == null || now.length() == 0 || now.charAt(0) != '/') {
                    // what was typed is kept aside: a prompt picked from the list goes in front of it, and clearing the
                    // "/" brings it back (a "/" in front of the words found no prompt, and was sent with them)
                    String had = now == null ? "" : now.toString().trim();
                    field.setTag(ai.ibiko.R.id.et_message, had.isEmpty() ? null : had);
                    field.setText("/");
                }
                field.requestFocus();
                field.setSelection(field.length());
                android.view.inputmethod.InputMethodManager im = a.getSystemService(android.view.inputmethod.InputMethodManager.class);
                if (im != null) {
                    im.showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
        if (tools != null) {
            tools.setOnClickListener(v -> a.toolsMenu.showToolsSheet());
        }
        if (media != null) {
            media.setOnClickListener(a::showAttachMenu);
        }
        if (shell != null) {
            // workspace, projects, social accounts, connectors and settings are in the ☰ menu: only the shell is here
            shell.setOnClickListener(v -> a.startActivity(new android.content.Intent(a, ai.ibiko.chat.ui.TerminalActivity.class)));
        }
    }
}
