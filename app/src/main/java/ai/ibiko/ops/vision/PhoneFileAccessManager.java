package ai.ibiko.ops.vision;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Walks only a directory the user authorized. Depth and count are capped. */
public final class PhoneFileAccessManager {
    public static final class ImageFile {
        public final File file;
        public final int score;

        public ImageFile(File file, int score) {
            this.file = file;
            this.score = score;
        }
    }

    private final int maxFiles;
    private final int maxDepth;

    public PhoneFileAccessManager() {
        this(200, 4);
    }

    public PhoneFileAccessManager(int maxFiles, int maxDepth) {
        this.maxFiles = maxFiles;
        this.maxDepth = maxDepth;
    }

    public List<ImageFile> searchImages(File root, String query) {
        List<ImageFile> out = new ArrayList<ImageFile>();
        if (root == null || !root.isDirectory()) {
            return out;
        }
        String q = query == null ? "" : query.toLowerCase(Locale.US);
        walk(root, root, 0, q, out);
        out.sort(Comparator.comparingInt((ImageFile i) -> i.score).reversed());
        return out;
    }

    public byte[] readSmall(File file, int maxBytes) {
        if (file == null || !file.isFile() || java.nio.file.Files.isSymbolicLink(file.toPath())) {
            return null;
        }
        // only what is kept is read: the whole file first (a video of gigabytes) ran out of memory
        try (java.io.InputStream in = Files.newInputStream(file.toPath())) {
            byte[] buf = new byte[(int) Math.min(Math.max(0, maxBytes), Math.max(0L, file.length()))];
            int n = 0, r;
            while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) {
                n += r;
            }
            return n == buf.length ? buf : java.util.Arrays.copyOf(buf, n);
        } catch (IOException e) {
            return null;
        }
    }

    private void walk(File root, File dir, int depth, String query, List<ImageFile> out) {
        if (depth > maxDepth || out.size() >= maxFiles) {
            return;
        }
        File[] kids = dir.listFiles();
        if (kids == null) {
            return;
        }
        for (File f : kids) {
            if (out.size() >= maxFiles) {
                return;
            }
            if (java.nio.file.Files.isSymbolicLink(f.toPath())) {
                continue; // a link may name a picture and point outside the folder the owner allowed
            }
            if (f.isDirectory()) {
                if (!f.getName().startsWith(".")) {
                    walk(root, f, depth + 1, query, out);
                }
            } else if (isImageName(f.getName()) && under(root, f)) {
                out.add(new ImageFile(f, score(f.getName(), query)));
            }
        }
    }

    /** Whether {@code f}, with links followed, is still {@code root} or inside it. */
    private static boolean under(File root, File f) {
        try {
            String base = root.getCanonicalPath();
            String at = f.getCanonicalPath();
            return at.equals(base) || at.startsWith(base + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    static boolean isImageName(String name) {
        String n = name.toLowerCase(Locale.US);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp");
    }

    static int score(String name, String query) {
        String n = name.toLowerCase(Locale.US);
        if (query.isEmpty()) {
            return 1;
        }
        int s = 0;
        for (String w : query.split("[^a-z0-9]+")) {
            if (w.length() < 3) {
                continue;
            }
            if (n.contains(w)) {
                s += 5;
            }
            if ((w.equals("motorcycle") || w.equals("bike")) && (n.contains("motorcycle") || n.contains("bike") || n.contains("moto"))) {
                s += 8;
            }
            if (w.equals("vehicle") && (n.contains("car") || n.contains("motor") || n.contains("bike") || n.contains("vehicle"))) {
                s += 4;
            }
        }
        return s;
    }
}
