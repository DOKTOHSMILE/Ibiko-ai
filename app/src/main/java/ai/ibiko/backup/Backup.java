package ai.ibiko.backup;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ai.ibiko.brain.MiniJson;
import ai.ibiko.llm.ProviderStore;

/**
 * A backup that survives uninstalling, written to a folder the owner picks ("Ibiko backup" inside it): everything the
 * app keeps (chats, campaigns, businesses, memory, learning, settings, API keys, social sign-ins) in one compressed
 * zip sealed with a password the owner chooses ({@link Sealed}; the phone's own key store is wiped with the app, so
 * keys are opened and sealed by the password instead), and the downloaded models beside it. Restoring reads it back.
 */
public final class Backup {
    /** The settings kept: the app's own, the AI providers (keys included) and the connectors (tokens included). */
    static final String[] PREFS = {"ibiko", "ibiko_providers", "ibiko_connectors"};
    static final String FOLDER = "Ibiko backup", MODELS = "models";

    private Backup() {
    }

    // ---- the settings on the phone

    /** Every kept setting, typed; values sealed with the phone's key store are opened (the backup seals them again). */
    static Map<String, Object> collect(Context ctx) {
        return collect(ctx, java.util.Arrays.asList(PREFS));
    }

    static Map<String, Object> collect(Context ctx, List<String> names) {
        Map<String, Object> all = new LinkedHashMap<String, Object>();
        for (String name : names) {
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            for (Map.Entry<String, ?> e : ctx.getSharedPreferences(name, Context.MODE_PRIVATE).getAll().entrySet()) {
                Object v = e.getValue();
                Map<String, Object> t = new LinkedHashMap<String, Object>();
                if (v instanceof String) {
                    String s = (String) v;
                    String opened = sealed(s) ? ProviderStore.open(s) : "";
                    if (!opened.isEmpty()) {
                        t.put("t", "sealed");
                        t.put("v", opened);
                    } else {
                        t.put("t", "s");
                        t.put("v", s);
                    }
                } else if (v instanceof Boolean) {
                    t.put("t", "b");
                    t.put("v", v);
                } else if (v instanceof Integer) {
                    t.put("t", "i");
                    t.put("v", ((Integer) v).doubleValue());
                } else if (v instanceof Long) {
                    t.put("t", "l");
                    t.put("v", String.valueOf(v)); // as text: a double loses a long's last digits
                } else if (v instanceof Float) {
                    t.put("t", "f");
                    t.put("v", ((Float) v).doubleValue());
                } else if (v instanceof java.util.Set) {
                    t.put("t", "set");
                    t.put("v", new ArrayList<Object>((java.util.Set<?>) v));
                } else {
                    continue;
                }
                one.put(e.getKey(), t);
            }
            all.put(name, one);
        }
        return all;
    }

    /** A value the phone's key store sealed: two base64 parts, "iv:data". */
    static boolean sealed(String s) {
        return s.matches("[A-Za-z0-9+/=]{12,}:[A-Za-z0-9+/=]{16,}");
    }

    /** Puts the backed-up settings back (sealing keys with this install's key store); the number of settings restored. */
    static int apply(Context ctx, Map<String, Object> all) {
        int n = 0;
        for (String name : all.keySet()) {
            if (name.startsWith("_") || name.contains("/") || name.contains("..")) {
                continue;
            }
            Map<String, Object> one = MiniJson.obj(all.get(name));
            if (one.isEmpty()) {
                continue;
            }
            SharedPreferences.Editor ed = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit();
            for (Map.Entry<String, Object> e : one.entrySet()) {
                Map<String, Object> t = MiniJson.obj(e.getValue());
                Object v = t.get("v");
                switch (MiniJson.str(t.get("t"), "")) {
                    case "sealed": ed.putString(e.getKey(), ProviderStore.seal(MiniJson.str(v, ""))); break;
                    case "s": ed.putString(e.getKey(), MiniJson.str(v, "")); break;
                    case "b": ed.putBoolean(e.getKey(), Boolean.TRUE.equals(v)); break;
                    case "i": ed.putInt(e.getKey(), (int) MiniJson.num(v, 0)); break;
                    case "l":
                        try {
                            ed.putLong(e.getKey(), Long.parseLong(MiniJson.str(v, "0")));
                        } catch (NumberFormatException bad) {
                            continue;
                        }
                        break;
                    case "f": ed.putFloat(e.getKey(), (float) MiniJson.num(v, 0)); break;
                    case "set": ed.putStringSet(e.getKey(), new HashSet<String>(MiniJson.strings(v))); break;
                    default: continue;
                }
                n++;
            }
            ed.commit();
        }
        return n;
    }

    // ---- the folder the owner picked (Storage Access Framework)

    /** Told how far a backup or restore has got. */
    public interface Progress {
        void say(String what);
    }

    /** Everything kept, in one compressed, password-sealed file; the models beside it (they hardly compress). */
    static final String ARCHIVE = "ibiko-backup.ibk";

    /** Folders under the app's files not backed up: the models (copied beside the archive), and what Ibiko makes again. */
    static final java.util.Set<String> SKIP = new HashSet<String>(java.util.Arrays.asList(MODELS, "linux", "cache", "pause"));

    /** Every settings file the app keeps (shared_prefs), not the system's own. */
    static List<String> prefs(Context ctx) {
        List<String> out = new ArrayList<String>();
        java.util.Collections.addAll(out, PREFS);
        File[] xs = new File(ctx.getApplicationInfo().dataDir, "shared_prefs").listFiles();
        if (xs != null) {
            for (File x : xs) {
                String n = x.getName().replaceFirst("\\.xml$", "");
                if (x.getName().endsWith(".xml") && !out.contains(n) && !n.startsWith("WebView") && !n.startsWith("androidx.")
                        && !n.startsWith("com.google.")) {
                    out.add(n);
                }
            }
        }
        return out;
    }

    /** The signed-in social accounts' cookies, so they come back signed in (best effort: a site may ask again). */
    static Map<String, Object> cookies() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            for (ai.ibiko.social.Platform p : ai.ibiko.social.Platform.values()) {
                for (String site : p.sites) {
                    String line = cm.getCookie(site);
                    if (line != null && !line.trim().isEmpty()) {
                        out.put(site, line);
                    }
                }
            }
        } catch (RuntimeException noWebView) {
            // no WebView here: nothing to keep
        }
        return out;
    }

    static void cookies(Map<String, Object> saved) {
        if (saved.isEmpty()) {
            return;
        }
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            for (Map.Entry<String, Object> e : saved.entrySet()) {
                for (String one : MiniJson.str(e.getValue(), "").split(";\\s*")) {
                    if (one.contains("=")) {
                        cm.setCookie(e.getKey(), one.trim() + "; Max-Age=31536000; Secure");
                    }
                }
            }
            cm.flush();
        } catch (RuntimeException noWebView) {
            // signing in again works
        }
    }

    /** Writes the whole backup as a zip (best compression) into {@code out}: settings, cookies and every kept file. */
    static int archive(Context ctx, OutputStream out, Progress p) throws IOException {
        int files = 0;
        java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(out, 1 << 16));
        zip.setLevel(java.util.zip.Deflater.BEST_COMPRESSION);
        Map<String, Object> settings = collect(ctx, prefs(ctx));
        settings.put("_cookies", cookies());
        zip.putNextEntry(new java.util.zip.ZipEntry("settings.json"));
        zip.write(MiniJson.write(settings).getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
        File base = ctx.getFilesDir();
        java.util.ArrayDeque<File> todo = new java.util.ArrayDeque<File>();
        File[] top = base.listFiles();
        if (top != null) {
            for (File f : top) {
                if (!SKIP.contains(f.getName())) {
                    todo.add(f);
                }
            }
        }
        while (!todo.isEmpty()) {
            File f = todo.poll();
            if (java.nio.file.Files.isSymbolicLink(f.toPath())) {
                continue;
            }
            if (f.isDirectory()) {
                File[] kids = f.listFiles();
                if (kids != null) {
                    java.util.Collections.addAll(todo, kids);
                }
                continue;
            }
            String name = f.getName();
            if (!f.isFile() || name.endsWith(".part") || name.endsWith(".tmp") || name.endsWith(".restoring")) {
                continue;
            }
            String rel = base.toURI().relativize(f.toURI()).getPath();
            if (files % 50 == 0) {
                p.say("Packing " + rel + "\u2026");
            }
            zip.putNextEntry(new java.util.zip.ZipEntry("files/" + rel));
            try (InputStream in = new FileInputStream(f)) {
                copy(in, zip);
            }
            zip.closeEntry();
            files++;
        }
        zip.finish();
        zip.flush();
        return files;
    }

    /** Puts a backup's zip back: settings, cookies, then the files (never outside the app's own folder). */
    static int unarchive(Context ctx, InputStream in, Progress p) throws IOException {
        File base = ctx.getFilesDir().getCanonicalFile();
        int n = 0;
        java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.BufferedInputStream(in, 1 << 16));
        java.util.zip.ZipEntry e;
        while ((e = zip.getNextEntry()) != null) {
            if (e.isDirectory()) {
                continue;
            }
            if ("settings.json".equals(e.getName())) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                copy(zip, b);
                Map<String, Object> all = MiniJson.obj(MiniJson.parse(new String(b.toByteArray(), StandardCharsets.UTF_8)));
                n += apply(ctx, all);
                cookies(MiniJson.obj(all.get("_cookies")));
            } else if (e.getName().startsWith("files/")) {
                File dest = new File(base, e.getName().substring(6)).getCanonicalFile();
                if (!dest.getPath().startsWith(base.getPath() + File.separator)) {
                    continue; // a name reaching outside the app's folder: never written
                }
                dest.getParentFile().mkdirs();
                if (n % 50 == 0) {
                    p.say("Restoring " + e.getName().substring(6) + "\u2026");
                }
                try (OutputStream out = new FileOutputStream(dest)) {
                    copy(zip, out);
                }
                n++;
            }
        }
        return n;
    }

    /**
     * Writes the backup into {@code tree}/Ibiko backup: everything (chats, campaigns, businesses, memory, what Ibiko
     * learned, settings, API keys, social sign-ins) in one compressed file sealed with the password, then each
     * downloaded model not already there.
     */
    public static String save(Context ctx, Uri tree, String password, Progress p) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        Uri root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Uri folder = dir(cr, tree, root, FOLDER);
        Uri file = replace(cr, tree, folder, ARCHIVE, "application/octet-stream");
        int files;
        try (OutputStream out = Sealed.writer(cr.openOutputStream(file, "wt"), password)) {
            files = archive(ctx, out, p);
        }
        long packed = children(cr, tree, folder).getOrDefault(ARCHIVE, 0L);
        File models = new File(ctx.getFilesDir(), MODELS);
        int copied = 0;
        long bytes = 0;
        File[] list = models.listFiles();
        if (list != null && list.length > 0) {
            Uri to = dir(cr, tree, folder, MODELS);
            Map<String, Long> there = children(cr, tree, to);
            for (File f : list) {
                if (!f.isFile() || f.getName().endsWith(".part") || f.getName().endsWith(".tmp")) {
                    continue;
                }
                Long size = there.get(f.getName());
                if (size != null && size == f.length()) {
                    continue; // already backed up
                }
                p.say("Copying " + f.getName() + " (" + mb(f.length()) + ")\u2026");
                Uri dest = replace(cr, tree, to, f.getName(), "application/octet-stream");
                try (InputStream in = new FileInputStream(f); OutputStream out = cr.openOutputStream(dest, "wt")) {
                    copy(in, out);
                }
                copied++;
                bytes += f.length();
            }
        }
        return "Backed up everything (" + files + " files, keys and settings), compressed to " + mb(packed)
                + (copied > 0 ? ", and " + copied + (copied == 1 ? " model" : " models") + " (" + mb(bytes) + ")" : "")
                + ", in \u201c" + FOLDER + "\u201d. After reinstalling, restore from the same folder with the same password.";
    }

    /** Reads a backup back from {@code tree} (the folder holding "Ibiko backup", or that folder itself). */
    public static String restore(Context ctx, final Uri tree, String password, Progress p) throws Exception {
        final ContentResolver cr = ctx.getContentResolver();
        Uri root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Uri folder = find(cr, tree, root, FOLDER);
        if (folder == null) {
            folder = root; // they picked "Ibiko backup" itself
        }
        final Uri file = find(cr, tree, folder, ARCHIVE);
        if (file == null) {
            return "No Ibiko backup in that folder. Pick the folder you backed up to.";
        }
        long length = children(cr, tree, folder).getOrDefault(ARCHIVE, 0L);
        p.say("Checking the password\u2026");
        Sealed.check(() -> cr.openInputStream(file), length, password);
        int restored;
        try (InputStream in = Sealed.reader(() -> cr.openInputStream(file), length, password)) {
            restored = unarchive(ctx, in, p);
        }
        int copied = 0;
        Uri models = find(cr, tree, folder, MODELS);
        if (models != null) {
            File into = new File(ctx.getFilesDir(), MODELS);
            into.mkdirs();
            for (Map.Entry<String, Long> e : children(cr, tree, models).entrySet()) {
                File dest = new File(into, e.getKey());
                if (e.getKey().contains("/") || dest.isFile() && dest.length() == e.getValue()) {
                    continue;
                }
                p.say("Restoring " + e.getKey() + " (" + mb(e.getValue()) + ")\u2026");
                File part = new File(into, e.getKey() + ".restoring");
                try (InputStream in = cr.openInputStream(find(cr, tree, models, e.getKey()));
                     OutputStream out = new FileOutputStream(part)) {
                    copy(in, out);
                }
                if (!part.renameTo(dest)) {
                    part.delete();
                    throw new IOException("Couldn't put " + e.getKey() + " in place.");
                }
                copied++;
            }
        }
        return "Restored " + restored + " files, settings and keys" + (copied > 0 ? " and " + copied + (copied == 1 ? " model" : " models") : "")
                + ". Restart Ibiko to use them.";
    }

    private static String mb(long bytes) {
        return bytes >= 1L << 30 ? String.format(java.util.Locale.US, "%.1f GB", bytes / (double) (1L << 30))
                : Math.max(1, bytes >> 20) + " MB";
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
    }

    /** The children of a folder: name to size. */
    private static Map<String, Long> children(ContentResolver cr, Uri tree, Uri folder) {
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(folder));
        try (Cursor c = cr.query(kids, new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (!DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                    out.put(c.getString(0), c.getLong(1));
                }
            }
        }
        return out;
    }

    private static Uri find(ContentResolver cr, Uri tree, Uri folder, String name) {
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(folder));
        try (Cursor c = cr.query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (name.equals(c.getString(1))) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                }
            }
        }
        return null;
    }

    private static Uri dir(ContentResolver cr, Uri tree, Uri parent, String name) throws IOException {
        Uri d = find(cr, tree, parent, name);
        if (d == null) {
            d = DocumentsContract.createDocument(cr, parent, DocumentsContract.Document.MIME_TYPE_DIR, name);
        }
        if (d == null) {
            throw new IOException("Couldn't make the folder “" + name + "” there.");
        }
        return d;
    }

    private static Uri replace(ContentResolver cr, Uri tree, Uri parent, String name, String mime) throws IOException {
        Uri f = find(cr, tree, parent, name);
        if (f == null) {
            f = DocumentsContract.createDocument(cr, parent, mime, name);
        }
        if (f == null) {
            throw new IOException("Couldn't write " + name + " there.");
        }
        return f;
    }
}
