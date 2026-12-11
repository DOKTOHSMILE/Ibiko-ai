package ai.ibiko.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;

import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Audit finding 154: a share hands out a copy in cache/share, never the app's own files. */
@RunWith(RobolectricTestRunner.class)
public class ShareableTest {
    @Test
    public void aShareIsACopyInTheShareFolder() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        File f = new File(c.getFilesDir(), "chats/report.txt");
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), "hello".getBytes(StandardCharsets.UTF_8));
        File copy = Shareable.copy(c, f);
        assertNotNull(copy);
        assertTrue(copy.getCanonicalPath().startsWith(new File(c.getCacheDir(), "share").getCanonicalPath()));
        assertEquals("hello", new String(Files.readAllBytes(copy.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void aMissingFileOrAnOutsiderIsNotShared() {
        Context c = RuntimeEnvironment.getApplication();
        assertNull(Shareable.copy(c, new File(c.getFilesDir(), "nope.txt")));
        assertNull(Shareable.fileOf(c, Uri.parse("file:///etc/hosts")));
        assertTrue(Shareable.passesAsIs(Uri.parse("https://github.com/a/b/pull/1")));
    }

    @Test
    public void anOldArtifactLinkStillOpens() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        File f = new File(c.getFilesDir(), "ibiko/chats/x/page.html");
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), "<p>hi</p>".getBytes(StandardCharsets.UTF_8));
        Uri old = Uri.parse("content://ai.ibiko.files/files/ibiko/chats/x/page.html");
        assertTrue(!Shareable.passesAsIs(old));
        assertEquals(f.getCanonicalFile(), Shareable.fileOf(c, old).getCanonicalFile());
        assertEquals(f.getCanonicalFile(), Shareable.fileOf(c, Uri.fromFile(f)).getCanonicalFile());
    }
}
