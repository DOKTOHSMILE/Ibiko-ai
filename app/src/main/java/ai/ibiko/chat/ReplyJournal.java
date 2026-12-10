package ai.ibiko.chat;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The reply being written, kept on disk as it comes in, so nothing is lost if the phone stops Ibiko while it is away
 * (minimised, memory short): written at most every {@link #EVERY_MS}, removed once the reply is in the chat, and put
 * back in its chat the next time Ibiko opens ({@link #recover}). One reply at a time; plain JSON in the app's files.
 */
public final class ReplyJournal {
    private ReplyJournal() {
    }

    static final String FILE = "reply_journal.json";
    static final long EVERY_MS = 1000;
    /** A kept reply older than this is not brought back: it belongs to another day's conversation. */
    static final long KEEP_MS = 24 * 3_600_000L;
    /** Said under a reply brought back unfinished. */
    public static final String CUT = "(Ibiko was stopped before it finished this reply.)";
    /** The choice under a reply brought back unfinished: a tap carries on where it stopped. */
    public static final String GO_ON = "Continue";

    private static long lastWrite;
    private static String lastText = "";

    /** A reply kept on disk: the chat page, who was writing, the words so far, when. */
    public static final class Entry {
        public String page = "", persona = "", text = "";
        public long at;
    }

    /** The reply so far; kept now if a second has passed since the last write (or {@code force}). */
    public static synchronized void note(File dir, String page, String persona, String text, long now, boolean force) {
        if (dir == null || text == null || text.trim().isEmpty() || text.equals(lastText)) {
            return;
        }
        if (!force && now - lastWrite < EVERY_MS) {
            return;
        }
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("page", page == null ? "" : page);
        m.put("persona", persona == null ? "" : persona);
        m.put("text", text);
        m.put("at", (double) now);
        File f = new File(dir, FILE), tmp = new File(dir, FILE + ".tmp");
        try {
            java.nio.file.Files.write(tmp.toPath(), ai.ibiko.brain.MiniJson.write(m).getBytes(StandardCharsets.UTF_8));
            if (!tmp.renameTo(f)) {
                java.nio.file.Files.write(f.toPath(), ai.ibiko.brain.MiniJson.write(m).getBytes(StandardCharsets.UTF_8));
            }
            lastWrite = now;
            lastText = text;
        } catch (java.io.IOException | RuntimeException ignored) {
            // the reply still shows; only its spare copy is missing
        }
    }

    /** The reply reached the chat: its spare copy goes. */
    public static synchronized void clear(File dir) {
        lastText = "";
        lastWrite = 0;
        if (dir != null) {
            new File(dir, FILE).delete();
        }
    }

    /** The reply kept from a run that ended before it reached the chat, or null. */
    public static synchronized Entry pending(File dir, long now) {
        File f = dir == null ? null : new File(dir, FILE);
        if (f == null || !f.isFile()) {
            return null;
        }
        try {
            Map<String, Object> m = ai.ibiko.brain.MiniJson.obj(ai.ibiko.brain.MiniJson.parse(
                    new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
            Entry e = new Entry();
            e.page = ai.ibiko.brain.MiniJson.str(m.get("page"), "");
            e.persona = ai.ibiko.brain.MiniJson.str(m.get("persona"), "");
            e.text = ai.ibiko.brain.MiniJson.str(m.get("text"), "");
            e.at = (long) ai.ibiko.brain.MiniJson.num(m.get("at"), 0);
            if (e.text.trim().isEmpty() || now - e.at > KEEP_MS) {
                f.delete();
                return null;
            }
            return e;
        } catch (java.io.IOException | RuntimeException bad) {
            f.delete();
            return null;
        }
    }

    /**
     * What of a kept reply is not in the chat yet: the part after what was already saved there (a reply can be saved in
     * pieces while it streams), or "" when it is all there.
     */
    public static String missing(String kept, String lastSaid) {
        String k = kept == null ? "" : kept.trim(), s = lastSaid == null ? "" : lastSaid.trim();
        if (k.isEmpty()) {
            return "";
        }
        if (!s.isEmpty() && (s.equals(k) || s.startsWith(k))) {
            return "";
        }
        if (!s.isEmpty() && k.startsWith(s)) {
            return k.substring(s.length()).trim();
        }
        return k;
    }

    /**
     * A kept reply as it goes back into the chat. One that got as far as its choices (a decision question with its
     * buttons line) was finished, so it comes back whole and its buttons answer it; one cut short says so and offers
     * a Continue button, so a tap carries the conversation on.
     */
    public static String restored(String rest) {
        String r = rest == null ? "" : rest.trim();
        if (!ReplyButtons.split(r).buttons.isEmpty()) {
            return r;
        }
        return r + "\n\n" + CUT + "\n[buttons: " + GO_ON + "]";
    }
}
