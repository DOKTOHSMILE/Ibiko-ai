package ai.ibiko.mesh;

import java.io.File;
import java.security.SecureRandom;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Sealed backups moved between a pilot's phones. The sending phone seals its data with a password the pilot chooses (in
 * Settings, never in a chat) and keeps the file on its shelf for an hour, under a random name, for one connected Ibiko
 * only; the receiving phone is told the name, and its pilot enters the same password to restore. The file stays sealed
 * all the way: a phone in the middle, or the wrong one, gets nothing it can open. Pure Java.
 */
public final class BackupOffers {
    public static final Pattern NAME = Pattern.compile("ibiko-backup-[0-9a-f]{24}\\.ibk");
    static final long KEEP_MS = 60 * 60_000L;
    public static final BackupOffers shared = new BackupOffers();

    private static final class Out {
        final File file;
        final String forId;
        final long until;

        Out(File file, String forId, long until) {
            this.file = file;
            this.forId = forId;
            this.until = until;
        }
    }

    /** The latest backup another Ibiko offered this one. */
    public static final class Offer {
        public final String fromId, from, file;
        public final long bytes, until;

        Offer(String fromId, String from, String file, long bytes, long until) {
            this.fromId = fromId;
            this.from = from;
            this.file = file;
            this.bytes = bytes;
            this.until = until;
        }
    }

    private final Map<String, Out> out = new LinkedHashMap<String, Out>();
    private volatile Offer offered;

    public static String newName() {
        byte[] b = new byte[12];
        new SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder("ibiko-backup-");
        for (byte x : b) {
            s.append(String.format("%02x", x & 0xFF));
        }
        return s.append(".ibk").toString();
    }

    /** Keeps a sealed file for one Ibiko for an hour; an older backup for it is dropped. */
    public synchronized void keep(File file, String forId, long now) {
        for (Iterator<Out> it = out.values().iterator(); it.hasNext(); ) {
            Out o = it.next();
            if (o.forId.equals(forId)) {
                o.file.delete();
                it.remove();
            }
        }
        out.put(file.getName(), new Out(file, forId, now + KEEP_MS));
    }

    /** Drops one sealed file (the offer that could not be sent). Other backups stay. */
    public synchronized void drop(String name) {
        if (name == null) {
            return;
        }
        Out o = out.remove(name);
        if (o != null && o.file != null) {
            o.file.delete();
        }
    }

    /** The file, only for the Ibiko it was sealed for and only within the hour. */
    public synchronized File find(String name, String askerId, long now) {
        Out o = out.get(name);
        return o != null && o.forId.equals(askerId) && now <= o.until && o.file.isFile() ? o.file : null;
    }

    /** Deletes what is past its hour. */
    public synchronized void expire(long now) {
        for (Iterator<Out> it = out.values().iterator(); it.hasNext(); ) {
            Out o = it.next();
            if (now > o.until) {
                o.file.delete();
                it.remove();
            }
        }
        Offer f = offered;
        if (f != null && now > f.until) {
            offered = null;
        }
    }

    public void offered(String fromId, String from, String file, long bytes, long now) {
        offered = new Offer(fromId, from, file, bytes, now + KEEP_MS);
    }

    /** The backup waiting to be received, or null. */
    public Offer waiting(long now) {
        Offer f = offered;
        return f != null && now <= f.until ? f : null;
    }

    public void received() {
        offered = null;
    }
}
