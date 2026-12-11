package ai.ibiko.learn;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Writes a file whole or not at all: the bytes go to a part file beside it, are synced to storage, then moved over it.
 * A crash or a power cut mid-save leaves the old file, never half of the new one. One part file per thread, so two
 * saves of the same file at once can't move each other's half-written bytes into place.
 */
public final class SafeFile {
    private SafeFile() {
    }

    public static void write(File f, byte[] bytes) throws IOException {
        if (f.getParentFile() != null) {
            f.getParentFile().mkdirs();
        }
        File part = new File(f.getPath() + "." + Thread.currentThread().getId() + ".part");
        try {
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(part)) {
                out.write(bytes);
                out.getFD().sync();
            }
            try {
                Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            part.delete();
            throw e;
        }
    }

    /** Moves a finished part file over {@code f} in one step (the old file stays until then). */
    public static void replace(File part, File f) throws IOException {
        try {
            Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static void write(File f, String text) throws IOException {
        write(f, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * A file that couldn't be read is copied aside to {@code name.unreadable} (kept for a look, never written over by
     * the next save of what is left). Quiet when it can't be.
     */
    public static void keepAside(File f) {
        if (f == null || !f.isFile()) {
            return;
        }
        try {
            java.nio.file.Files.copy(f.toPath(), new File(f.getPath() + ".unreadable").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException ignored) {
            // nothing more can be done
        }
    }
}
