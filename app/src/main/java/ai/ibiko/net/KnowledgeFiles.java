package ai.ibiko.net;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Properties;

/**
 * Knowledge that can be upgraded without a new app: every knowledge file the app ships (the encyclopedia, the fact
 * tables, the lexicon, the neural files, the packs) can be replaced on the phone by a newer copy, kept in
 * {@code files/knowledge-updates/} under the same path. A replaced file is read first; the one in the app is the
 * fallback. An update may be the plain file (no text code needed: {@link ai.ibiko.ibiko1.TextCode} reads a plain file
 * before its coded form) or the coded one. Every copy is checked against its SHA-256 before it is used, written beside
 * the old one and moved over it, so a broken download never replaces a good file. Pure Java over a folder.
 */
public final class KnowledgeFiles {
    /** The largest file taken (the biggest encyclopedia shard is far smaller). */
    public static final long MOST = 64L * 1024 * 1024;

    private final File dir;
    private final File versions;

    public KnowledgeFiles(File filesDir) {
        this.dir = new File(filesDir, "knowledge-updates");
        this.versions = new File(dir, "versions.properties");
    }

    /** The app's files with the replaced ones over them: a replaced copy first, the app's own otherwise. */
    public static java.util.function.Function<String, InputStream> over(File filesDir,
            java.util.function.Function<String, InputStream> app) {
        final KnowledgeFiles updates = new KnowledgeFiles(filesDir);
        return path -> {
            InputStream newer = updates.open(path);
            return newer != null ? newer : app.apply(path);
        };
    }

    /** A path that is a knowledge file, plainly: "knowledge/…", no way out of the folder. */
    public static boolean allowed(String path) {
        return path != null && path.startsWith("knowledge/") && !path.contains("..") && !path.contains("\\")
                && !path.contains("//") && path.matches("[A-Za-z0-9_./-]+") && path.length() < 200;
    }

    /** The replaced copy of {@code path}, or null when none was installed (the app's own is used). */
    public InputStream open(String path) {
        if (!allowed(path)) {
            return null;
        }
        File f = new File(dir, path);
        try {
            return f.isFile() ? new FileInputStream(f) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** The version installed for {@code path}; 0 when it is the app's own. */
    public synchronized int version(String path) {
        Properties p = load();
        try {
            return Integer.parseInt(p.getProperty(path, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Installs {@code bytes} as {@code path} at {@code version}: only when the SHA-256 matches, the path is a knowledge
     * file, and the version is newer than the one installed. True when it was installed.
     */
    public synchronized boolean install(String path, int version, String sha256, byte[] bytes) {
        Properties have = load();
        if (versionsUnreadable) {
            return false; // don't treat a broken versions file as "nothing installed" and overwrite it
        }
        int current = 0;
        try {
            current = Integer.parseInt(have.getProperty(path, "0"));
        } catch (NumberFormatException e) {
            current = 0;
        }
        if (!allowed(path) || bytes == null || bytes.length == 0 || bytes.length > MOST || version <= current
                || sha256 == null || !sha256.equalsIgnoreCase(sha256(bytes))) {
            return false;
        }
        File target = new File(dir, path);
        File parent = target.getParentFile();
        if (parent == null || !parent.isDirectory() && !parent.mkdirs()) {
            return false;
        }
        File tmp = new File(parent, target.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(bytes);
            out.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
        if (!replace(tmp, target)) {
            tmp.delete();
            return false;
        }
        // the other form of the same file goes: a plain update must not be shadowed by an older coded one, and back
        String other = path.endsWith(".ibk") ? path.substring(0, path.length() - 4) : path + ".ibk";
        new File(dir, other).delete();
        have.setProperty(path, String.valueOf(version));
        have.remove(other);
        if (!save(have)) {
            return false;
        }
        return true;
    }

    /** Goes back to the app's own copy of {@code path}. */
    public synchronized void remove(String path) {
        if (!allowed(path)) {
            return;
        }
        Properties p = load();
        if (versionsUnreadable) {
            return;
        }
        new File(dir, path).delete();
        p.remove(path);
        save(p);
    }

    /** How many files are replaced now. */
    public synchronized int count() {
        return load().size();
    }

    private boolean versionsUnreadable;

    private Properties load() {
        versionsUnreadable = false;
        Properties p = new Properties();
        if (versions.isFile()) {
            try (InputStream in = new FileInputStream(versions)) {
                p.load(in);
            } catch (IOException ignored) {
                versionsUnreadable = true; // leave the file: an empty map must not be written over it
            }
        }
        return p;
    }

    /** Replaces {@code target} only after {@code tmp} is fully written. A failed move leaves {@code target} as it was. */
    private static boolean replace(File tmp, File target) {
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException atomic) {
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return true;
            } catch (IOException e) {
                return false;
            }
        }
    }

    private boolean save(Properties p) {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return false;
        }
        File tmp = new File(dir, "versions.properties.part");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            p.store(out, "knowledge files replaced on this phone: path=version");
            out.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
        if (!replace(tmp, versions)) {
            tmp.delete();
            return false;
        }
        return true;
    }

    public static String sha256(byte[] b) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder sb = new StringBuilder();
            for (byte x : d) {
                sb.append(String.format("%02x", x));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] readAll(InputStream in, long most) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);
        byte[] buf = new byte[1 << 16];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > most) {
                throw new IOException("too large");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
