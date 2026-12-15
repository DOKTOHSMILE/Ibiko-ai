package ai.ibiko.brain;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The app's JSON files, parsed once and kept until the file changes. Screens read the same stores many times per
 * redraw (campaigns, products, sales, customers …); reading and parsing the file each time made the app lag. A file
 * counts as unchanged while its modification time (to the nanosecond where the disk keeps it), size and identity
 * (inode: every save writes a new file and moves it in place) are the same. Each read gets its own copy of the
 * parsed tree, so a reader that changes what it got never changes what the next reader sees.
 */
public final class JsonCache {
    private JsonCache() {
    }

    /** How a file's bytes are read (a store may read through its own safe reader). */
    public interface Bytes {
        byte[] read(File f) throws IOException;
    }

    private static final class Cached {
        final long modified, size;
        final Object key, parsed;

        Cached(long modified, long size, Object key, Object parsed) {
            this.modified = modified;
            this.size = size;
            this.key = key;
            this.parsed = parsed;
        }
    }

    private static final int MOST = 48;
    private static final Map<String, Cached> CACHE = new LinkedHashMap<String, Cached>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
            return size() > MOST;
        }
    };

    /** The file parsed: read only when it changed. Throws IOException when it can't be read, RuntimeException when unparseable. */
    public static Object parse(File f) throws IOException {
        return parse(f, x -> Files.readAllBytes(x.toPath()));
    }

    public static Object parse(File f, Bytes read) throws IOException {
        String path = f.getAbsolutePath();
        BasicFileAttributes a = Files.readAttributes(f.toPath(), BasicFileAttributes.class);
        long modified = a.lastModifiedTime().to(TimeUnit.NANOSECONDS);
        Object key = a.fileKey();
        synchronized (CACHE) {
            Cached e = CACHE.get(path);
            if (e != null && e.modified == modified && e.size == a.size() && (key == null ? e.key == null : key.equals(e.key))) {
                return copy(e.parsed);
            }
        }
        Object parsed = MiniJson.parse(new String(read.read(f), StandardCharsets.UTF_8));
        synchronized (CACHE) {
            CACHE.put(path, new Cached(modified, a.size(), key, parsed));
        }
        return copy(parsed);
    }

    /** Forgets a file (after the app writes it, so the next read can never see the old one). */
    public static void forget(File f) {
        synchronized (CACHE) {
            CACHE.remove(f.getAbsolutePath());
        }
    }

    /** A deep copy of a parsed tree: maps and lists copied, strings, numbers and booleans shared (they can't change). */
    @SuppressWarnings("unchecked")
    static Object copy(Object v) {
        if (v instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) v;
            Map<String, Object> out = new LinkedHashMap<String, Object>(Math.max(4, m.size() * 2));
            for (Map.Entry<String, Object> e : m.entrySet()) {
                out.put(e.getKey(), copy(e.getValue()));
            }
            return out;
        }
        if (v instanceof List) {
            List<Object> l = (List<Object>) v;
            List<Object> out = new ArrayList<Object>(l.size());
            for (Object o : l) {
                out.add(copy(o));
            }
            return out;
        }
        return v;
    }
}
