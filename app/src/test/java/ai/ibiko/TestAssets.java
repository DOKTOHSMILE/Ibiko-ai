package ai.ibiko;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;

/**
 * An asset for a test: from the app's own assets, or else from {@code src/test/assets}, which keeps the few encyclopedia
 * pages the offline brain's tests read now that the encyclopedia is no longer shipped in the app.
 */
public final class TestAssets {
    private TestAssets() {
    }

    public static File file(String path) {
        File app = new File("src/main/assets", path);
        return app.exists() ? app : new File("src/test/assets", path);
    }

    public static InputStream open(String path) throws FileNotFoundException {
        File f = file(path);
        if (!f.exists() && path.startsWith("knowledge/encyclopedia/")) {
            System.err.println("MISSING TEST ASSET: " + path); // a page a test reads that src/test/assets lacks
        }
        return new FileInputStream(f);
    }
}
