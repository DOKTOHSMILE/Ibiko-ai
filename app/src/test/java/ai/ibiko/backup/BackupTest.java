package ai.ibiko.backup;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Everything survives an uninstall: compressed, sealed with the owner's password, put back exactly. */
@RunWith(RobolectricTestRunner.class)
public class BackupTest {
    private static byte[] seal(byte[] plain, String pw) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (OutputStream out = Sealed.writer(b, pw)) {
            out.write(plain);
        }
        return b.toByteArray();
    }

    private static byte[] open(byte[] sealed, String pw) throws Exception {
        Sealed.check(() -> new ByteArrayInputStream(sealed), sealed.length, pw);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (InputStream in = Sealed.reader(() -> new ByteArrayInputStream(sealed), sealed.length, pw)) {
            byte[] buf = new byte[777];
            int n;
            while ((n = in.read(buf)) > 0) {
                b.write(buf, 0, n);
            }
        }
        return b.toByteArray();
    }

    @Test
    public void sealedFilesOpenOnlyWithThePasswordAndUntouched() throws Exception {
        byte[] plain = new byte[300_000];
        new java.util.Random(1).nextBytes(plain);
        byte[] sealed = seal(plain, "secret-pass");
        assertArrayEquals(plain, open(sealed, "secret-pass"));
        try {
            open(sealed, "wrong-pass");
            fail();
        } catch (Sealed.WrongPassword expected) {
            // nothing is restored
        }
        sealed[100] ^= 1;
        try {
            open(sealed, "secret-pass");
            fail();
        } catch (Sealed.WrongPassword expected) {
            // a damaged file is refused too
        }
    }

    @Test
    public void everythingComesBackCompressed() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        SharedPreferences p = app.getSharedPreferences("ibiko_providers", Context.MODE_PRIVATE);
        p.edit().putString("OPENAI.model", "gpt-x").putBoolean("OPENAI.ok", true).putInt("n", 7)
                .putLong("at", 1765300000123L).putFloat("f", 0.5f)
                .putStringSet("tags", new HashSet<String>(Arrays.asList("a", "b"))).commit();
        app.getSharedPreferences("campaigns", Context.MODE_PRIVATE).edit().putString("x", "y").commit();
        File chats = new File(app.getFilesDir(), "chats.json");
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 2000; i++) {
            big.append("{\"role\":\"user\",\"text\":\"hello there\"},");
        }
        Files.write(chats.toPath(), big.toString().getBytes(StandardCharsets.UTF_8));
        File brand = new File(app.getFilesDir(), "brands/b1.json");
        brand.getParentFile().mkdirs();
        Files.write(brand.toPath(), "{\"name\":\"Ada\"}".getBytes(StandardCharsets.UTF_8));
        File model = new File(app.getFilesDir(), "models/m.gguf");
        model.getParentFile().mkdirs();
        Files.write(model.toPath(), new byte[1000]);

        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        int files = Backup.archive(app, zip, what -> { });
        assertTrue(files >= 2);
        assertTrue("compressed", zip.size() < big.length() / 10);
        assertFalse(new String(zip.toByteArray(), StandardCharsets.ISO_8859_1).contains("m.gguf")); // models go beside it

        p.edit().clear().commit();
        app.getSharedPreferences("campaigns", Context.MODE_PRIVATE).edit().clear().commit();
        chats.delete();
        brand.delete();
        Backup.unarchive(app, new ByteArrayInputStream(zip.toByteArray()), what -> { });
        assertEquals(big.toString(), new String(Files.readAllBytes(chats.toPath()), StandardCharsets.UTF_8));
        assertTrue(brand.isFile());
        assertEquals("gpt-x", p.getString("OPENAI.model", ""));
        assertTrue(p.getBoolean("OPENAI.ok", false));
        assertEquals(7, p.getInt("n", 0));
        assertEquals(1765300000123L, p.getLong("at", 0));
        assertEquals(0.5f, p.getFloat("f", 0), 0.0001);
        assertEquals(new HashSet<String>(Arrays.asList("a", "b")), p.getStringSet("tags", null));
        assertEquals("y", app.getSharedPreferences("campaigns", Context.MODE_PRIVATE).getString("x", ""));
    }

    @Test
    public void aZipCannotWriteOutsideTheAppsFolder() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(b)) {
            z.putNextEntry(new java.util.zip.ZipEntry("files/../../evil.txt"));
            z.write(1);
            z.closeEntry();
        }
        Backup.unarchive(app, new ByteArrayInputStream(b.toByteArray()), what -> { });
        assertFalse(new File(app.getFilesDir().getParentFile().getParentFile(), "evil.txt").exists());
    }

    @Test
    public void onlyKeyStoreSealedValuesAreOpened() {
        assertTrue(Backup.sealed("AAAAAAAAAAAAAAAA:BBBBBBBBBBBBBBBBBBBBBB=="));
        assertFalse(Backup.sealed("https://api.example.com"));
        assertFalse(Backup.sealed("gpt-x"));
    }

    @Test
    public void oneZipHoldsTheSealedDataAndTheModels() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File chats = new File(app.getFilesDir(), "chats.json");
        Files.write(chats.toPath(), "[{\"text\":\"hi\"}]".getBytes(StandardCharsets.UTF_8));
        File model = new File(app.getFilesDir(), "models/m.gguf");
        model.getParentFile().mkdirs();
        byte[] weights = new byte[50_000];
        Files.write(model.toPath(), weights);
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        Backup.write(app, zip, "secret-pass", what -> { });
        java.util.List<String> names = new java.util.ArrayList<String>();
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new ByteArrayInputStream(zip.toByteArray()))) {
            java.util.zip.ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                names.add(e.getName());
            }
        }
        assertEquals(Arrays.asList(Backup.DATA, "models/m.gguf"), names);
        assertTrue("compressed", zip.size() < weights.length);
        assertFalse(new String(zip.toByteArray(), StandardCharsets.ISO_8859_1).contains("\"text\":\"hi\""));

        chats.delete();
        model.delete();
        try {
            Backup.read(app, new ByteArrayInputStream(zip.toByteArray()), "wrong-pass", what -> { });
            fail();
        } catch (Sealed.WrongPassword expected) {
            assertFalse(chats.exists());
            assertFalse(model.exists());
        }
        String said = Backup.read(app, new ByteArrayInputStream(zip.toByteArray()), "secret-pass", what -> { });
        assertTrue(said, said.contains("1 model"));
        assertTrue(chats.isFile());
        assertEquals(weights.length, model.length());
    }
}
