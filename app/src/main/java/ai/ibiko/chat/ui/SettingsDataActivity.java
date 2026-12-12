package ai.ibiko.chat.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import ai.ibiko.llm.LocalModel;
import ai.ibiko.llm.ModelHub;

/** Settings \u203A Data and privacy: its own screen and layout (activity_settings_data.xml), opened from the list of sections. */
public class SettingsDataActivity extends SettingsActivity {
    @Override
    protected int layoutRes() {
        return ai.ibiko.R.layout.activity_settings_data;
    }

    @Override
    protected String sectionTitle() {
        return "Data and privacy";
    }

    @Override
    protected void buildSection() {
            // ---- data and privacy
            LinearLayout data = group("Data and privacy", "Memory, learning, export and deleting chats");
            data.addView(toggle("Learn from the API models", "Their answers are kept on this device to teach Ibiko's own model.",
                    "learn_on", true, on -> hub.model.learning = on ? new ai.ibiko.learn.LearningLog(new java.io.File(getFilesDir(), "learning")) : null));
            data.addView(link("What Ibiko remembers", "Notes, facts you taught, how it reads your words: forget any of them",
                    MemoryActivity.class), Ui.wide(this, 10));
            data.addView(link("Usage and learning", "Context, tokens today, what was learned, export", UsageActivity.class), Ui.wide(this, 10));
            data.addView(action("Back up everything", "Chats, campaigns, businesses, memory, settings, API keys, social sign-ins"
                    + " and downloaded models, in one zip file sealed with a password. Keep it to restore after reinstalling.",
                    () -> askPassword(true)), Ui.wide(this, 6));
            data.addView(action("Restore from a backup", "Pick your Ibiko backup zip and enter its password.",
                    () -> askPassword(false)), Ui.wide(this, 6));
            data.addView(action("Send a backup to another Ibiko", "To your other phone, connected over the Ibiko network:"
                    + " sealed with a password, without models.", this::sendToIbiko), Ui.wide(this, 6));
            data.addView(action("Receive a backup", "From your other phone, after it sent one. Replaces this phone's data.",
                    this::receiveFromIbiko), Ui.wide(this, 6));
            data.addView(action("Export chats", "Saves all chats to Downloads/Ibiko.", this::exportChats), Ui.wide(this, 6));
            data.addView(action("Delete all chats", "Every chat and attached image on this device.",
                    () -> confirm("Delete all chats? This can't be undone.", () -> {
                        // the live book too: deleting only the file would let its next save put every chat back
                        ai.ibiko.chat.ChatBook.open(new java.io.File(getFilesDir(), "chats.json")).wipe();
                        delete(new java.io.File(getFilesDir(), "attachments"));
                        prefs.edit().putBoolean("chats_reset", true).apply();
                        toast("All chats deleted.");
                    })), Ui.wide(this, 6));
            data.addView(Ui.text(this, "Keys, chats and what Ibiko learns stay on this device. A message goes only to the AI provider you chose.",
                    13, Ui.SUB, false), Ui.wide(this, 10));

    }

    private android.widget.EditText passwordBox(String hint, android.widget.FrameLayout wrap) {
        final android.widget.EditText box = new android.widget.EditText(this);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.setHint(hint);
        int p = Ui.dp(this, 20);
        wrap.setPadding(p, p / 2, p, 0);
        wrap.addView(box);
        return box;
    }

    /** Seals a backup for a connected Ibiko in reach; the password is typed here, never in a chat. */
    protected void sendToIbiko() {
        final java.util.List<ai.ibiko.mesh.NodeDirectory.Node> to = ai.ibiko.mesh.MeshService.connectedInReach();
        if (to.isEmpty()) {
            new androidx.appcompat.app.AlertDialog.Builder(this).setMessage("No connected Ibiko is in reach. Turn the Ibiko"
                    + " network on on both phones and connect them (ask Ibiko to \"connect to\" the other one).")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] names = new String[to.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = to.get(i).label();
        }
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Send a backup to")
                .setItems(names, (d, which) -> {
                    final ai.ibiko.mesh.NodeDirectory.Node n = to.get(which);
                    android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);
                    final android.widget.EditText box = passwordBox("A password (6+ characters)", wrap);
                    new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Backup for " + n.label())
                            .setMessage("This password seals the backup (your chats and API keys are in it). Enter the same"
                                    + " password on " + n.label() + " to restore it there.")
                            .setView(wrap)
                            .setPositiveButton("Send", (d2, w) -> {
                                String pw = box.getText().toString();
                                if (pw.length() < 6) {
                                    toast("Use at least 6 characters.");
                                    return;
                                }
                                work("Sealing the backup\u2026", tell ->
                                        ai.ibiko.mesh.MeshService.sendBackup(getApplicationContext(), n.id, n.label(), pw, tell));
                            })
                            .setNegativeButton("Cancel", null).show();
                }).setNegativeButton("Cancel", null).show();
    }

    /** Restores the backup a connected Ibiko sealed for this one, after the pilot confirms and enters its password. */
    protected void receiveFromIbiko() {
        final ai.ibiko.mesh.BackupOffers.Offer o = ai.ibiko.mesh.BackupOffers.shared.waiting(System.currentTimeMillis());
        if (o == null) {
            new androidx.appcompat.app.AlertDialog.Builder(this).setMessage("No backup is waiting. On your other phone, open"
                    + " Settings \u203A Data \u203A Send a backup to another Ibiko, and choose this one.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);
        final android.widget.EditText box = passwordBox("The backup's password", wrap);
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Restore " + o.from + "'s backup?")
                .setMessage("It replaces this phone's chats, settings and API keys with " + o.from + "'s ("
                        + Math.max(1, o.bytes / (1024 * 1024)) + " MB, over Wi-Fi Direct). This can't be undone.")
                .setView(wrap)
                .setPositiveButton("Restore", (d, w) -> {
                    String pw = box.getText().toString();
                    if (pw.isEmpty()) {
                        toast("Enter the password.");
                        return;
                    }
                    work("Receiving the backup\u2026", tell ->
                            ai.ibiko.mesh.MeshService.receiveBackup(getApplicationContext(), o, pw, tell));
                })
                .setNegativeButton("Cancel", null).show();
    }

    private interface Job {
        String run(ai.ibiko.backup.Backup.Progress tell) throws Exception;
    }

    /** Runs a backup job off the screen's thread, showing its progress, then what came of it. */
    private void work(String first, Job job) {
        final TextView said = Ui.text(this, first, 15, Ui.TEXT, false);
        int p = Ui.dp(this, 20);
        said.setPadding(p, p, p, p);
        final androidx.appcompat.app.AlertDialog working = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setView(said).setCancelable(false).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            String out;
            try {
                out = job.run(what -> runOnUiThread(() -> said.setText(what)));
            } catch (ai.ibiko.backup.Sealed.WrongPassword e) {
                out = e.getMessage();
            } catch (Exception e) {
                out = "That didn't finish: " + e.getMessage();
            }
            final String msg = out;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    android.widget.Toast.makeText(app, msg, android.widget.Toast.LENGTH_LONG).show();
                    if (msg.startsWith("Restored ")) {
                        restart(); // the screen was left mid-restore: still restart, or memory saves over the files
                    }
                    return;
                }
                working.dismiss();
                if (msg.startsWith("Restored ")) {
                    // restart at once: what's still in memory (campaigns, results, leads) would otherwise be saved over
                    // the restored files the next time any of it changes
                    new androidx.appcompat.app.AlertDialog.Builder(this).setMessage(msg.replace(" Restart Ibiko to use them.", "")
                            + " Ibiko restarts now to use them.").setCancelable(false)
                            .setPositiveButton("Restart", (d, w) -> restart()).show();
                    return;
                }
                new androidx.appcompat.app.AlertDialog.Builder(this).setMessage(msg).setPositiveButton("OK", null).show();
            });
        }, "ibiko-backup").start();
    }

    private static final int BACKUP = 71, RESTORE = 72;
    private String password = "";

    /** The backup's password first (it seals the keys), then the folder. */
    private void askPassword(final boolean backup) {
        final android.widget.EditText box = new android.widget.EditText(this);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.setHint(backup ? "A password (6+ characters)" : "The backup's password");
        int p = Ui.dp(this, 20);
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);
        wrap.setPadding(p, p / 2, p, 0);
        wrap.addView(box);
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(backup ? "Back up everything" : "Restore from a backup")
                .setMessage(backup ? "This password seals the backup (your chats and API keys are in it). You need it to restore; Ibiko can't recover it."
                        : "Then pick the backup zip.")
                .setView(wrap)
                .setPositiveButton(backup ? "Save backup" : "Choose file", (d, w) -> {
                    password = box.getText().toString();
                    if (backup && password.length() < 6) {
                        toast("Use at least 6 characters.");
                        return;
                    }
                    if (password.isEmpty()) {
                        toast("Enter the password.");
                        return;
                    }
                    try {
                        Intent pick = backup
                                ? new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                        .setType("application/zip").putExtra(Intent.EXTRA_TITLE, ai.ibiko.backup.Backup.fileName())
                                : new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                                        .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/octet-stream"});
                        startActivityForResult(pick, backup ? BACKUP : RESTORE);
                    } catch (android.content.ActivityNotFoundException e) {
                        toast("No file picker on this phone.");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if ((request != BACKUP && request != RESTORE) || result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final android.net.Uri file = data.getData();
        final boolean backup = request == BACKUP;
        final String pw = password;
        password = "";
        final TextView said = Ui.text(this, backup ? "Backing up\u2026" : "Restoring\u2026", 15, Ui.TEXT, false);
        int p = Ui.dp(this, 20);
        said.setPadding(p, p, p, p);
        final androidx.appcompat.app.AlertDialog working = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setView(said).setCancelable(false).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            String out;
            try {
                ai.ibiko.backup.Backup.Progress tell = what -> runOnUiThread(() -> said.setText(what));
                out = backup ? ai.ibiko.backup.Backup.save(app, file, pw, tell) : ai.ibiko.backup.Backup.restore(app, file, pw, tell);
            } catch (ai.ibiko.backup.Sealed.WrongPassword e) {
                out = e.getMessage();
            } catch (Exception e) {
                out = (backup ? "The backup didn't finish: " : "The restore didn't finish: ") + e.getMessage();
            }
            final String msg = out;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    android.widget.Toast.makeText(app, msg, android.widget.Toast.LENGTH_LONG).show();
                    if (msg.startsWith("Restored ")) {
                        restart(); // the screen was left mid-restore: still restart, or memory saves over the files
                    }
                    return;
                }
                working.dismiss();
                if (msg.startsWith("Restored ")) {
                    // restart at once: what's still in memory (campaigns, results, leads) would otherwise be saved over
                    // the restored files the next time any of it changes
                    new androidx.appcompat.app.AlertDialog.Builder(this).setMessage(msg.replace(" Restart Ibiko to use them.", "")
                            + " Ibiko restarts now to use them.").setCancelable(false)
                            .setPositiveButton("Restart", (d, w) -> restart()).show();
                    return;
                }
                new androidx.appcompat.app.AlertDialog.Builder(this).setMessage(msg).setPositiveButton("OK", null).show();
            });
        }, "ibiko-backup").start();
    }

    /** Starts Ibiko afresh, so nothing held in memory from before the restore is written over it. */
    private void restart() {
        Intent start = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (start != null) {
            getApplicationContext().startActivity(start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        }
        finishAffinity();
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
