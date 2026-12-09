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
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

import ai.ibiko.brain.MiniJson;
import ai.ibiko.llm.ProviderStore;

/**
 * A backup that survives uninstalling: the API keys and settings (sealed with a password the owner chooses, since the
 * phone's own key store is wiped with the app) and the downloaded models, written to a folder the owner picks
 * ("Ibiko backup" inside it). Restoring reads the same folder back after a reinstall.
 */
public final class Backup {
    /** The settings kept: the app's own, the AI providers (keys included) and the connectors (tokens included). */
    static final String[] PREFS = {"ibiko", "ibiko_providers", "ibiko_connectors"};
    static final String FOLDER = "Ibiko backup", SETTINGS = "ibiko-settings.backup", MODELS = "models";
    private static final int ROUNDS = 120_000;

    private Backup() {
    }

    // ---- the sealed settings file: pure Java

    /** The settings, sealed with {@code password} (PBKDF2 + AES-GCM), as the file's text. */
    public static String pack(Map<String, Object> settings, String password) throws Exception {
        byte[] salt = new byte[16], iv = new byte[12];
        SecureRandom r = new SecureRandom();
        r.nextBytes(salt);
        r.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
        byte[] data = c.doFinal(MiniJson.write(settings).getBytes(StandardCharsets.UTF_8));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ibikoBackup", 1.0);
        out.put("salt", Base64.getEncoder().encodeToString(salt));
        out.put("iv", Base64.getEncoder().encodeToString(iv));
        out.put("data", Base64.getEncoder().encodeToString(data));
        return MiniJson.write(out);
    }

    /** The settings from a file's text; throws {@link WrongPassword} when the password doesn't open it. */
    public static Map<String, Object> unpack(String text, String password) throws Exception {
        Map<String, Object> m = MiniJson.obj(MiniJson.parse(text));
        if (MiniJson.num(m.get("ibikoBackup"), 0) < 1) {
            throw new IOException("That isn't an Ibiko backup.");
        }
        byte[] salt = Base64.getDecoder().decode(MiniJson.str(m.get("salt"), ""));
        byte[] iv = Base64.getDecoder().decode(MiniJson.str(m.get("iv"), ""));
        byte[] data = Base64.getDecoder().decode(MiniJson.str(m.get("data"), ""));
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
        try {
            return MiniJson.obj(MiniJson.parse(new String(c.doFinal(data), StandardCharsets.UTF_8)));
        } catch (javax.crypto.AEADBadTagException e) {
            throw new WrongPassword();
        }
    }

    public static final class WrongPassword extends Exception {
        WrongPassword() {
            super("Wrong password for this backup.");
        }
    }

    private static SecretKeySpec key(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256);
        byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        return new SecretKeySpec(k, "AES");
    }

    // ---- the settings on the phone

    /** Every kept setting, typed; values sealed with the phone's key store are opened (the backup seals them again). */
    static Map<String, Object> collect(Context ctx) {
        Map<String, Object> all = new LinkedHashMap<String, Object>();
        for (String name : PREFS) {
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
                } else if (v instanceof Set) {
                    t.put("t", "set");
                    t.put("v", new ArrayList<Object>((Set<?>) v));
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
        for (String name : PREFS) {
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

    /** Writes the backup into {@code tree}/Ibiko backup: the sealed settings, then each model not already there. */
    public static String save(Context ctx, Uri tree, String password, Progress p) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        Uri root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Uri folder = dir(cr, tree, root, FOLDER);
        Map<String, Object> settings = collect(ctx);
        Uri file = replace(cr, tree, folder, SETTINGS, "application/octet-stream");
        try (OutputStream out = cr.openOutputStream(file, "wt")) {
            out.write(pack(settings, password).getBytes(StandardCharsets.UTF_8));
        }
        int keys = 0;
        for (Object one : settings.values()) {
            for (Object t : MiniJson.obj(one).values()) {
                if ("sealed".equals(MiniJson.str(MiniJson.obj(t).get("t"), ""))) {
                    keys++;
                }
            }
        }
        File models = new File(ctx.getFilesDir(), MODELS);
        int copied = 0;
        long bytes = 0;
        File[] files = models.listFiles();
        if (files != null && files.length > 0) {
            Uri to = dir(cr, tree, folder, MODELS);
            Map<String, Long> there = children(cr, tree, to);
            for (File f : files) {
                if (!f.isFile() || f.getName().endsWith(".part") || f.getName().endsWith(".tmp")) {
                    continue;
                }
                Long size = there.get(f.getName());
                if (size != null && size == f.length()) {
                    continue; // already backed up
                }
                p.say("Copying " + f.getName() + " (" + mb(f.length()) + ")…");
                Uri dest = replace(cr, tree, to, f.getName(), "application/octet-stream");
                try (InputStream in = new FileInputStream(f); OutputStream out = cr.openOutputStream(dest, "wt")) {
                    copy(in, out);
                }
                copied++;
                bytes += f.length();
            }
        }
        return "Backed up " + keys + (keys == 1 ? " key" : " keys") + " and your settings"
                + (copied > 0 ? ", and " + copied + (copied == 1 ? " model" : " models") + " (" + mb(bytes) + ")" : "")
                + " to “" + FOLDER + "”. After reinstalling, restore from the same folder with the same password.";
    }

    /** Reads a backup back from {@code tree} (the folder holding "Ibiko backup", or that folder itself). */
    public static String restore(Context ctx, Uri tree, String password, Progress p) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        Uri root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Uri folder = find(cr, tree, root, FOLDER);
        if (folder == null) {
            folder = root; // they picked "Ibiko backup" itself
        }
        Uri file = find(cr, tree, folder, SETTINGS);
        if (file == null) {
            return "No Ibiko backup in that folder. Pick the folder you backed up to.";
        }
        String text;
        try (InputStream in = cr.openInputStream(file)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            copy(in, b);
            text = new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
        int restored = apply(ctx, unpack(text, password));
        int copied = 0;
        Uri models = find(cr, tree, folder, MODELS);
        if (models != null) {
            File into = new File(ctx.getFilesDir(), MODELS);
            into.mkdirs();
            Map<String, Long> there = children(cr, tree, models);
            for (Map.Entry<String, Long> e : there.entrySet()) {
                File dest = new File(into, e.getKey());
                if (dest.isFile() && dest.length() == e.getValue()) {
                    continue;
                }
                p.say("Restoring " + e.getKey() + " (" + mb(e.getValue()) + ")…");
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
        return "Restored " + restored + " settings and keys" + (copied > 0 ? " and " + copied + (copied == 1 ? " model" : " models") : "")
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
