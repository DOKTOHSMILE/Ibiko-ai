package ai.ibiko.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Keys and settings survive an uninstall: sealed with the owner's password, put back exactly, never in the clear. */
@RunWith(RobolectricTestRunner.class)
public class BackupTest {
    @Test
    public void thePasswordSealsAndOpensTheSettings() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        SharedPreferences p = app.getSharedPreferences("ibiko_providers", Context.MODE_PRIVATE);
        p.edit().putString("OPENAI.model", "gpt-x").putString("OPENAI.key", "plain-for-test").putBoolean("OPENAI.ok", true)
                .putInt("n", 7).putLong("at", 1765300000123L).putFloat("f", 0.5f)
                .putStringSet("tags", new HashSet<String>(Arrays.asList("a", "b"))).commit();
        String file = Backup.pack(Backup.collect(app), "secret-pass");
        assertFalse(file.contains("gpt-x"));
        assertFalse(file.contains("plain-for-test"));
        try {
            Backup.unpack(file, "wrong-pass");
            fail();
        } catch (Backup.WrongPassword expected) {
            // the keys stay sealed
        }
        Map<String, Object> back = Backup.unpack(file, "secret-pass");
        p.edit().clear().commit();
        assertTrue(Backup.apply(app, back) >= 7);
        assertEquals("gpt-x", p.getString("OPENAI.model", ""));
        assertEquals("plain-for-test", p.getString("OPENAI.key", ""));
        assertTrue(p.getBoolean("OPENAI.ok", false));
        assertEquals(7, p.getInt("n", 0));
        assertEquals(1765300000123L, p.getLong("at", 0));
        assertEquals(0.5f, p.getFloat("f", 0), 0.0001);
        assertEquals(new HashSet<String>(Arrays.asList("a", "b")), p.getStringSet("tags", null));
    }

    @Test
    public void onlyKeyStoreSealedValuesAreOpened() {
        assertTrue(Backup.sealed("AAAAAAAAAAAAAAAA:BBBBBBBBBBBBBBBBBBBBBB=="));
        assertFalse(Backup.sealed("https://api.example.com"));
        assertFalse(Backup.sealed("gpt-x"));
    }
}
