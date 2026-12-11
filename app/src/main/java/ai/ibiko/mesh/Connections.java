package ai.ibiko.mesh;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Ibikos this one is connected to. An Ibiko's id is the fingerprint of its signing key ({@link Packet#nodeId}), so
 * an id can't be borrowed: every packet it sends is checked against the key. Two Ibikos connect when both pilots agree
 * and see the same six-digit code ({@link #code}), made from both keys, so a third phone in the middle would show a
 * different one. Kept in a file. Pure Java.
 */
public final class Connections {
    public static final class Peer {
        public final String id, name;
        public final byte[] key;
        public final long since;

        Peer(String id, String name, byte[] key, long since) {
            this.id = id;
            this.name = name;
            this.key = key;
            this.since = since;
        }
    }

    private final File file;
    private final Map<String, Peer> peers = new LinkedHashMap<String, Peer>();

    public Connections(File file) {
        this.file = file;
        load();
    }

    /** The code both pilots compare: the same on both phones, whoever asked. */
    public static String code(byte[] a, byte[] b) {
        try {
            java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
            boolean aFirst = Base64.getEncoder().encodeToString(a).compareTo(Base64.getEncoder().encodeToString(b)) < 0;
            d.update(aFirst ? a : b);
            d.update(aFirst ? b : a);
            byte[] h = d.digest();
            long n = ((h[0] & 0xffL) << 24 | (h[1] & 0xffL) << 16 | (h[2] & 0xffL) << 8 | (h[3] & 0xffL)) % 1_000_000L;
            String s = String.format(java.util.Locale.US, "%06d", n);
            return s.substring(0, 3) + " " + s.substring(3);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An id as the pilot reads it: IBK-1a2b-3c4d-5e6f-7a8b. */
    public static String shown(String id) {
        StringBuilder s = new StringBuilder("IBK");
        for (int i = 0; i + 4 <= id.length(); i += 4) {
            s.append('-').append(id, i, i + 4);
        }
        return s.toString();
    }

    public synchronized boolean has(String id) {
        return id != null && peers.containsKey(id);
    }

    /** Connected: kept only when the key really is that id's. */
    public synchronized boolean add(byte[] key, String name, long now) {
        String id = Packet.nodeId(key);
        peers.put(id, new Peer(id, name == null ? "" : name, key.clone(), now));
        save();
        return true;
    }

    public synchronized boolean remove(String id) {
        boolean was = peers.remove(id) != null;
        if (was) {
            save();
        }
        return was;
    }

    public synchronized List<Peer> all() {
        return new ArrayList<Peer>(peers.values());
    }

    private void save() {
        if (file == null) {
            return;
        }
        StringBuilder s = new StringBuilder();
        for (Peer p : peers.values()) {
            s.append(p.id).append('\t').append(p.name.replace('\t', ' ').replace('\n', ' ')).append('\t')
                    .append(Base64.getEncoder().encodeToString(p.key)).append('\t').append(p.since).append('\n');
        }
        try {
            ai.ibiko.learn.SafeFile.write(file, s.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // kept for this run
        }
    }

    private void load() {
        if (file == null || !file.isFile()) {
            return;
        }
        try {
            for (String line : new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\n")) {
                String[] f = line.split("\t");
                if (f.length < 4) {
                    continue;
                }
                byte[] key = Base64.getDecoder().decode(f[2]);
                if (Packet.nodeId(key).equals(f[0])) { // an edited line whose key isn't the id's is dropped
                    peers.put(f[0], new Peer(f[0], f[1], key, Long.parseLong(f[3])));
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            // a damaged file: no connections rather than wrong ones
        }
    }
}
