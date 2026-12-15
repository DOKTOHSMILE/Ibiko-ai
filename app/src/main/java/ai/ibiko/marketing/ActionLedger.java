package ai.ibiko.marketing;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ai.ibiko.brain.MiniJson;

/**
 * Every step the marketing agent took or asked to take: when, which tool, with what, who allowed it, what it cost and
 * what happened. One JSON object a line, only ever added to, so the owner can always see what was done in their name.
 */
public final class ActionLedger {
    private final File file;

    public ActionLedger(File file) {
        this.file = file;
    }

    /** One line of the ledger. */
    public static final class Entry {
        public long at;
        public String tool = "", args = "", allowed = "", outcome = "", said = "";
        public long cost;

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("at", at);
            m.put("tool", tool);
            m.put("args", args);
            m.put("allowed", allowed);
            m.put("outcome", outcome);
            m.put("said", said);
            m.put("cost", cost);
            return m;
        }

        static Entry of(Object o) {
            Map<String, Object> m = MiniJson.obj(o);
            Entry e = new Entry();
            e.at = (long) MiniJson.num(m.get("at"), 0);
            e.tool = MiniJson.str(m.get("tool"), "");
            e.args = MiniJson.str(m.get("args"), "");
            e.allowed = MiniJson.str(m.get("allowed"), "");
            e.outcome = MiniJson.str(m.get("outcome"), "");
            e.said = MiniJson.str(m.get("said"), "");
            e.cost = (long) MiniJson.num(m.get("cost"), 0);
            return e;
        }
    }

    public synchronized void add(Entry e) {
        File dir = file.getParentFile();
        if (dir != null) {
            dir.mkdirs();
        }
        try (FileWriter w = new FileWriter(file, StandardCharsets.UTF_8, true)) {
            w.write(MiniJson.write(e.json()).replace('\n', ' ') + "\n");
        } catch (IOException ignored) {
            // the step already happened; a ledger that can't be written mustn't undo it
        }
    }

    /** Every entry, oldest first. */
    public synchronized List<Entry> all() {
        List<Entry> out = new ArrayList<Entry>();
        if (!file.isFile()) {
            return out;
        }
        try {
            for (String l : new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\n")) {
                if (!l.trim().isEmpty()) {
                    try {
                        out.add(Entry.of(MiniJson.parse(l)));
                    } catch (RuntimeException skip) {
                        // a torn last line: the rest still reads
                    }
                }
            }
        } catch (IOException ignored) {
            // nothing to show
        }
        return out;
    }

    /** Naira spent on one campaign (steps whose arguments name it), by steps that ran. */
    public synchronized long spentOn(String campaign) {
        long n = 0;
        java.util.regex.Pattern named = java.util.regex.Pattern.compile("(^|[{,\\s])campaign=" + java.util.regex.Pattern.quote(campaign) + "([,}]|$)");
        for (Entry e : all()) {
            if ("done".equals(e.outcome) && named.matcher(e.args).find()) {
                n += e.cost;
            }
        }
        return n;
    }

    /** Naira spent since then, by steps that ran. */
    public synchronized long spent(long since) {
        long n = 0;
        for (Entry e : all()) {
            if (e.at >= since && "done".equals(e.outcome)) {
                n += e.cost;
            }
        }
        return n;
    }
}
