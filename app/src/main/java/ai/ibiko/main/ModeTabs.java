package ai.ibiko.main;

/**
 * The three mode tabs in the chat header — Create, Talk and Ibiko — and what happens when one is chosen.
 *
 * <p>
 * Selecting a mode puts it on stage (its face, its instructions), writes the choice into the drawer prefs, re-points the drawer of earlier chats at that mode's conversations, opens the pane, and repaints the header: a hint under the title, the mark on the empty chat, the tab that is chosen showing its name as well as its icon. The 3D canvas is only shown when it has something on it, and Ibiko's mode only when Ibiko is chosen.
 *
 * <p>
 * Tapping Ibiko also says once where its commands run (Ibiko's one Linux), and any change of mode warms the model so the new instructions are read ahead instead of at the first question.
 *
 * <p>
 * The screen side lives in {@link ai.ibiko.MainActivity}: it implements {@link Host} and hands over the views, the stage, the chats, the prefs, and the few screen actions this class needs.
 */
public final class ModeTabs {

    /** What choosing a mode needs from the screen it serves. */
    public interface Host {
        /** The screen itself, as a context. */
        android.content.Context context();

        /** The drawer prefs, where the chosen mode ("face") is remembered, or null. */
        android.content.SharedPreferences prefs();

        /** Whether the stage is there to put a mode on. */
        boolean hasStage();

        /** Put this mode's face on the stage. */
        void ensureFace(String mode);

        /** Whether the stage is showing an object (the canvas is only shown when it has something on it). */
        boolean objectShown();

        /** Re-point the drawer of earlier chats at this mode's conversations. */
        void chatsForMode(String mode);

        /** Open the pane of the current chat. */
        void showChatPane();

        /** Find a view of the screen by id, or null. */
        <T extends android.view.View> T find(int id);

        /** The screen's resources, for densities. */
        android.content.res.Resources resources();

        /** A colour of the screen's theme. */
        int color(int resId);

        /** The brain now in use, named for the header. */
        String brainLabel();

        /** Show or hide the 3D canvas (Create's stage). */
        void showObjectCanvas(boolean on);

        /** Show or hide Ibiko's mode row. */
        void showIbikoMode(boolean visible);

        /** Read the new mode's instructions now, ahead of the first question. */
        void warmModel();

        /** Put lines on screen as a spoken turn. */
        void play(java.util.List<ai.ibiko.turn.TurnLine> next, Runnable done);

        /** True when this mode's page of the chat has something new the pilot hasn't seen. */
        default boolean unread(String mode) {
            return false;
        }
    }

    private final Host host;

    public ModeTabs(Host host) {
        this.host = host;
    }

    /** A tab was tapped: choose that mode. */
    public void select(String mode) {
        select(mode, false);
    }

    /** Choose this mode: its face on stage, its chats in the drawer, its name in the header, its tab lit. */
    public void select(String mode, boolean fromTap) {
        mode = "ibiko"; // one assistant: every page, chat and voice is Ibiko's, whatever an older caller asks for
        if (!host.hasStage())
            return;
        android.content.SharedPreferences prefs = host.prefs();
        if (prefs != null)
            prefs.edit().putString("face", mode).apply();
        host.ensureFace(mode);
        update(mode);
        host.showObjectCanvas("create".equals(mode) && host.objectShown()); // the 3D canvas is Create's
        host.chatsForMode(mode);
        host.showChatPane();
        android.widget.EditText field = host.find(ai.ibiko.R.id.et_message);
        if (field != null) {
            field.setHint("Ask Ibiko anything");
        }
        android.widget.TextView sub = host.find(ai.ibiko.R.id.tv_header_sub);
        if (sub != null) {
            sub.setText(host.brainLabel()); // the title already says Ibiko: the line under it names the model only
        }
        android.widget.TextView mark = host.find(ai.ibiko.R.id.empty_mark);
        if (mark != null) {
            mark.setText("I"); // Ibiko
        }
        host.showIbikoMode("ibiko".equals(mode));
        if (fromTap) {
            if ("ibiko".equals(mode)) {
                offerTermux();
            }
            host.warmModel(); // the new mode's instructions read ahead, beside the others
        }
    }

    /** The coding chat was opened: say once what the file tools here really do. */
    public void offerTermux() {
        android.content.SharedPreferences prefs = host.prefs();
        if (prefs == null) {
            return;
        }
        boolean installed = ai.ibiko.linux.AlpineRun.ready(host.context()); // Ibiko's own Linux, not another app
        String key = installed ? "ibiko_ready_said" : "ibiko_install_offered";
        if (prefs.getBoolean(key, false)) {
            return;
        }
        prefs.edit().putBoolean(key, true).apply();
        // only when the coding chat is opened, and only once; the wording matches what the tools really do here
        host.play(ai.ibiko.turn.LocalTurn.speakAs("ibiko", installed
                ? "This is the coding chat. I work in Ibiko's Linux, the same one the Shell screen shows: ask me to run a command, build or fix code here."
                : "This is the coding chat. I work in Ibiko's Linux, the same one the Shell screen shows. It installs itself the first time I run a command (about 4 MB)."),
                null);
    }

    /** Light the chosen tab and rest the other two. */
    public void update(String mode) {
        set(host.find(ai.ibiko.R.id.tabIbiko), "ibiko".equalsIgnoreCase(mode), host.unread("ibiko"));
    }

    /**
     * One page of the chat: its icon and name always (Talk, Create, Ibiko are three pages of one conversation), the open
     * one lit, and a dot in the accent colour on a page with something new.
     */
    private void set(android.widget.TextView tab, boolean selected, boolean unread) {
        if (tab == null)
            return;
        CharSequence name = tab.getContentDescription();
        String n = name == null ? "" : name.toString().replace(", new", "");
        if (unread && !selected) {
            android.text.SpannableString t = new android.text.SpannableString(n + " \u25CF");
            t.setSpan(new android.text.style.ForegroundColorSpan(host.color(ai.ibiko.R.color.accent)), n.length() + 1, t.length(), 0);
            t.setSpan(new android.text.style.RelativeSizeSpan(0.7f), n.length() + 1, t.length(), 0);
            tab.setText(t);
            tab.setContentDescription(n + ", new");
        } else {
            tab.setText(n);
            tab.setContentDescription(n);
        }
        tab.setCompoundDrawablePadding(Math.round(4 * host.resources().getDisplayMetrics().density));
        tab.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(host.color(
                selected ? ai.ibiko.R.color.text_primary : ai.ibiko.R.color.text_secondary)));
        tab.setTextColor(host
                .color(selected ? ai.ibiko.R.color.text_primary : ai.ibiko.R.color.text_secondary));
        tab.setTypeface(null,
                selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        if (selected) {
            tab.setBackgroundResource(ai.ibiko.R.drawable.bg_segment_selected);
        } else {
            tab.setBackgroundColor(0x00000000);
        }
        tab.setSelected(selected);
    }
}
