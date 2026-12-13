package ai.ibiko.main;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * The only way a file of Ibiko's leaves the app: a copy in the cache's share folder, handed out by the FileProvider,
 * which can name nothing else (res/xml/file_paths.xml). The chats, models, keys and the Linux root can never be
 * named, whatever a share asks for.
 */
public final class Shareable {
    public static final String AUTHORITY = "ai.ibiko.files";
    /** The cache folder the provider can name for outgoing shares. */
    static final String DIR = "share";
    /** Copies older than this are cleared out. */
    static final long KEEP_MS = 24L * 60 * 60 * 1000;

    private Shareable() {
    }

    /** A content address for a copy of {@code f}, or null when it isn't a plain file or can't be copied. */
    public static Uri uri(Context c, File f) {
        File copy = copy(c, f);
        return copy == null ? null : androidx.core.content.FileProvider.getUriForFile(c, AUTHORITY, copy);
    }

    /**
     * A content address for an artifact kept in the work log: its file (newer entries), or a link from before the
     * provider was narrowed (content://ai.ibiko.files/files/... or /cache/...). Null when the file is gone.
     */
    public static Uri forAddress(Context c, String address) {
        Uri u = Uri.parse(address == null ? "" : address);
        if (passesAsIs(u)) {
            return u;
        }
        File f = fileOf(c, u);
        return f == null ? null : uri(c, f);
    }

    /** A web link, or a copy already in this app's share folder. Not intent:, javascript:, or another app's content address. */
    static boolean passesAsIs(Uri u) {
        String scheme = u.getScheme();
        if (scheme == null) {
            return false;
        }
        if ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) {
            return true;
        }
        if ("intent".equalsIgnoreCase(scheme) || "javascript".equalsIgnoreCase(scheme) || "file".equalsIgnoreCase(scheme)) {
            return false;
        }
        if (!"content".equals(scheme) || !AUTHORITY.equals(u.getAuthority())) {
            return false;
        }
        String p = u.getPath();
        return p != null && !p.startsWith("/files/") && !p.startsWith("/cache/");
    }

    /** The app's own file an artifact address names, or null when it is gone or outside the app's folders. */
    static File fileOf(Context c, Uri u) {
        File f = null;
        if ("file".equals(u.getScheme()) && u.getPath() != null) {
            f = new File(u.getPath());
        } else if ("content".equals(u.getScheme()) && AUTHORITY.equals(u.getAuthority()) && u.getPath() != null) {
            String p = u.getPath();
            if (p.startsWith("/files/")) {
                f = new File(c.getFilesDir(), p.substring(7));
            } else if (p.startsWith("/cache/")) {
                f = new File(c.getCacheDir(), p.substring(7));
            }
        }
        if (f == null || !f.isFile() || sealed(c, f) || !inside(f, c.getFilesDir()) && !inside(f, c.getCacheDir())) {
            return null;
        }
        return f;
    }

    /** The Linux root and key files are never named, even from inside the app's folders. */
    private static boolean sealed(Context c, File f) {
        try {
            String path = f.getCanonicalPath();
            String files = c.getFilesDir().getCanonicalPath();
            String linux = files + File.separator + "linux";
            if (path.equals(linux) || path.startsWith(linux + File.separator)) {
                return true;
            }
            String name = f.getName().toLowerCase(Locale.US);
            return name.endsWith(".key") || name.contains("id_rsa") || "ibiko-git-token".equals(name);
        } catch (IOException e) {
            return true;
        }
    }

    private static boolean inside(File f, File dir) {
        try {
            return f.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    /** The copy that would be shared (already in the share folder when it was made there). */
    static File copy(Context c, File f) {
        if (f == null || !f.isFile() || Files.isSymbolicLink(f.toPath())) {
            return null;
        }
        File root = new File(c.getCacheDir(), DIR);
        try {
            if (sealed(c, f)) {
                return null;
            }
            if (f.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) {
                return f;
            }
            clean(root);
            File dir = new File(root, Long.toString(System.nanoTime()));
            if (!dir.mkdirs()) {
                return null;
            }
            File to = new File(dir, f.getName());
            Files.copy(f.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return to;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void clean(File root) {
        File[] old = root.listFiles();
        if (old == null) {
            return;
        }
        long now = System.currentTimeMillis();
        for (File d : old) {
            if (now - d.lastModified() > KEEP_MS) {
                delete(d);
            }
        }
    }

    private static void delete(File f) {
        File[] in = f.isDirectory() && !Files.isSymbolicLink(f.toPath()) ? f.listFiles() : null;
        if (in != null) {
            for (File x : in) {
                delete(x);
            }
        }
        f.delete();
    }
}
