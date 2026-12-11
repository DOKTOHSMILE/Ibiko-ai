package ai.ibiko.backup;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;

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
 * A backup that survives uninstalling: one zip file the owner saves where they like. Inside, everything the app keeps
 * (chats, campaigns, businesses, memory, learning, settings, API keys, social sign-ins), compressed and sealed with a
 * password the owner chooses ({@link Sealed}; the phone's own key store is wiped with the app, so keys are opened and
 * sealed by the password instead), then the downloaded models, compressed. Restoring reads the same file back.
 */
public final class Backup {
    /** The settings kept: the app's own, the AI providers (keys included) and the connectors (tokens included). */
    static final String[] PREFS = {"ibiko", "ibiko_providers", "ibiko_connectors"};
    static final String MODELS = "models";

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

    /** Folders under the app's files not in the sealed data: the models (their own zip entries), and what Ibiko makes again. */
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
                // written beside it first, then put in place in one step: a failed or killed restore leaves the
                // file as it was, never cut short
                File part = new File(dest.getPath() + ".restoring");
                try (OutputStream out = new FileOutputStream(part)) {
                    copy(zip, out);
                }
                replace(part, dest);
                n++;
            }
        }
        return n;
    }

    /** The sealed data's entry in the backup zip, written first so restoring checks the password before anything else. */
    static final String DATA = "ibiko-data.ibk";

    /** The backup's file name for today. */
    public static String fileName() {
        return "Ibiko-backup-" + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date()) + ".zip";
    }

    /**
     * Writes the whole backup as one zip into {@code out}: first the data (chats, campaigns, businesses, memory, what
     * Ibiko learned, settings, API keys, social sign-ins), compressed and sealed with the password; then the downloaded
     * models, compressed as far as they go. Returns what was written, in words.
     */
    public static String write(Context ctx, OutputStream out, String password, Progress p) throws Exception {
        return write(ctx, out, password, p, true);
    }

    /** As {@link #write(Context, OutputStream, String, Progress)}; without models when {@code withModels} is false. */
    public static String write(Context ctx, OutputStream out, String password, Progress p, boolean withModels) throws Exception {
        java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(out, 1 << 16));
        zip.putNextEntry(new java.util.zip.ZipEntry(DATA));
        int files;
        OutputStream sealed = Sealed.writer(new java.io.FilterOutputStream(zip) {
            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                zip.write(b, off, len);
            }

            @Override
            public void close() {
                // the zip stays open for the models
            }
        }, password);
        files = archive(ctx, sealed, p);
        sealed.close();
        zip.closeEntry();
        int models = 0;
        long bytes = 0;
        File[] list = withModels ? new File(ctx.getFilesDir(), MODELS).listFiles() : null;
        if (list != null) {
            zip.setLevel(java.util.zip.Deflater.BEST_SPEED); // models hardly compress: the fast setting saves as much
            for (File f : list) {
                if (!f.isFile() || f.getName().endsWith(".part") || f.getName().endsWith(".tmp") || f.getName().endsWith(".restoring")) {
                    continue;
                }
                p.say("Adding " + f.getName() + " (" + mb(f.length()) + ")\u2026");
                zip.putNextEntry(new java.util.zip.ZipEntry(MODELS + "/" + f.getName()));
                try (InputStream in = new FileInputStream(f)) {
                    copy(in, zip);
                }
                zip.closeEntry();
                models++;
                bytes += f.length();
            }
        }
        zip.close();
        return files + " files, settings and keys" + (models > 0 ? ", and " + models + (models == 1 ? " model" : " models")
                + " (" + mb(bytes) + " before compressing)" : "");
    }

    /** Backs up into the file the owner chose. */
    public static String save(Context ctx, Uri file, String password, Progress p) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        String what;
        try (OutputStream out = cr.openOutputStream(file, "wt")) {
            if (out == null) {
                throw new IOException("Couldn't write the backup there.");
            }
            what = write(ctx, out, password, p);
        }
        long size = -1;
        try (Cursor c = cr.query(file, new String[]{android.provider.OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) {
                size = c.getLong(0);
            }
        } catch (RuntimeException ignored) {
            // the size is only said
        }
        return "Backed up " + what + (size > 0 ? ", in one " + mb(size) + " zip" : "")
                + ". After reinstalling, choose Restore and pick this file, with the same password.";
    }

    /**
     * Puts a backup zip back. The sealed data comes first and is checked with the password before anything is touched;
     * models are written beside the old ones and put in place only when whole.
     */
    public static String read(Context ctx, InputStream from, String password, Progress p) throws Exception {
        java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.BufferedInputStream(from, 1 << 16));
        java.util.zip.ZipEntry e;
        int restored = -1, models = 0;
        File into = new File(ctx.getFilesDir(), MODELS);
        while ((e = zip.getNextEntry()) != null) {
            if (DATA.equals(e.getName())) {
                final File tmp = File.createTempFile("restore", ".ibk", ctx.getCacheDir());
                try {
                    try (OutputStream o = new FileOutputStream(tmp)) {
                        copy(zip, o);
                    }
                    p.say("Checking the password\u2026");
                    Sealed.check(() -> new FileInputStream(tmp), tmp.length(), password);
                    try (InputStream in = Sealed.reader(() -> new FileInputStream(tmp), tmp.length(), password)) {
                        restored = unarchive(ctx, in, p);
                    }
                } finally {
                    tmp.delete();
                }
            } else if (e.getName().startsWith(MODELS + "/") && !e.isDirectory()) {
                if (restored < 0) {
                    throw new IOException("That backup is out of order: its data must come first.");
                }
                String name = e.getName().substring(MODELS.length() + 1);
                if (name.isEmpty() || name.contains("/") || name.contains("..")) {
                    continue;
                }
                into.mkdirs();
                p.say("Restoring " + name + "\u2026");
                File part = new File(into, name + ".restoring"), dest = new File(into, name);
                try (OutputStream o = new FileOutputStream(part)) {
                    copy(zip, o);
                }
                replace(part, dest); // the model already on the phone stays until the new one is complete
                models++;
            }
        }
        if (restored < 0) {
            return "That file isn't an Ibiko backup.";
        }
        return "Restored " + restored + " files, settings and keys" + (models > 0 ? " and " + models + (models == 1 ? " model" : " models") : "")
                + ". Restart Ibiko to use them.";
    }

    /** Restores from the file the owner picked. */
    public static String restore(Context ctx, Uri file, String password, Progress p) throws Exception {
        try (InputStream in = ctx.getContentResolver().openInputStream(file)) {
            if (in == null) {
                throw new IOException("Couldn't open that file.");
            }
            return read(ctx, in, password, p);
        }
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


    /** Puts {@code part} in place of {@code dest} in one step; on failure {@code dest} is untouched and part is removed. */
    static void replace(File part, File dest) throws IOException {
        try {
            try {
                java.nio.file.Files.move(part.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException notAtomic) {
                java.nio.file.Files.move(part.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            part.delete();
            throw new IOException("Couldn't put " + dest.getName() + " in place.", e);
        }
    }
}
