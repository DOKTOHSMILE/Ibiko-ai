package ai.ibiko.mesh;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Which Ibikos have told this one a fact, counted once per installation (by node id): the same Ibiko sending a fact
 * again does not make it surer, and two different Ibikos agreeing does. Agreement is shown to the pilot; it never
 * confirms a fact by itself, the pilot still does. Kept in one small file, the most recent {@link #MOST}. Pure Java.
 */
public final class Sightings {
    static final int MOST = 2000;
    private final File file;
    private final LinkedHashMap<String, Set<String>> seen = new LinkedHashMap<String, Set<String>>(16, 0.75f, true);

    public Sightings(File file) {
        this.file = file;
        load();
    }

    static String key(String question, String answer) {
        return norm(question) + "\u0001" + norm(answer);
    }

    private static String norm(String s) {
        return (s == null ? "" : s).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** Counts this Ibiko as saying the fact; returns how many different Ibikos have said it. */
    public synchronized int saw(String question, String answer, String nodeId) {
        String k = key(question, answer);
        Set<String> who = seen.get(k);
        if (who == null) {
            who = new LinkedHashSet<String>();
            seen.put(k, who);
        }
        if (nodeId != null && who.size() < 64 && who.add(nodeId)) {
            while (seen.size() > MOST) {
                seen.remove(seen.keySet().iterator().next());
            }
            save();
        }
        return who.size();
    }

    public synchronized int count(String question, String answer) {
        Set<String> who = seen.get(key(question, answer));
        return who == null ? 0 : who.size();
    }

    private void load() {
        if (file == null || !file.isFile()) {
            return;
        }
        try {
            for (String line : new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\n")) {
                String[] p = line.split("\t");
                if (p.length >= 2) {
                    Set<String> who = new LinkedHashSet<String>();
                    for (int i = 1; i < p.length; i++) {
                        who.add(p[i]);
                    }
                    seen.put(p[0], who);
                }
            }
        } catch (IOException ignored) {
            // starts empty
        }
    }

    private void save() {
        if (file == null) {
            return;
        }
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Set<String>> e : seen.entrySet()) {
            b.append(e.getKey());
            for (String id : e.getValue()) {
                b.append('\t').append(id);
            }
            b.append('\n');
        }
        try {
            File dir = file.getParentFile();
            if (dir != null) {
                dir.mkdirs();
            }
            File part = new File(file.getPath() + ".part");
            Files.write(part.toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // kept in memory
        }
    }
}
