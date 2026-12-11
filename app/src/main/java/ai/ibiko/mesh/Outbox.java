package ai.ibiko.mesh;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Packets waiting for a hop to take them: kept until they expire, and written to a file (when there is one) so a
 * restart doesn't lose them. Pure Java.
 */
public final class Outbox {
    /** The most packets kept: the oldest goes first. */
    static final int MOST = 200;

    private final File file;
    private final List<Packet> waiting = new ArrayList<Packet>();

    public Outbox(File file) {
        this.file = file;
        load();
    }

    public synchronized void add(Packet p) {
        waiting.add(p);
        while (waiting.size() > MOST) {
            waiting.remove(0);
        }
        save();
    }

    /** The packets still worth sending; expired ones are dropped. */
    public synchronized List<Packet> due(long now) {
        boolean changed = false;
        for (Iterator<Packet> i = waiting.iterator(); i.hasNext(); ) {
            if (now > i.next().expires) {
                i.remove();
                changed = true;
            }
        }
        if (changed) {
            save();
        }
        return new ArrayList<Packet>(waiting);
    }

    /** A packet that was handed to a hop. */
    public synchronized void sent(Packet p) {
        if (waiting.remove(p)) {
            save();
        }
    }

    public synchronized int size() {
        return waiting.size();
    }

    private void save() {
        if (file == null) {
            return;
        }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeInt(waiting.size());
            for (Packet p : waiting) {
                byte[] w = p.write();
                o.writeInt(w.length);
                o.write(w);
            }
            ai.ibiko.learn.SafeFile.write(file, b.toByteArray());
        } catch (IOException ignored) {
            // kept in memory: sent while this run lasts
        }
    }

    private void load() {
        if (file == null || !file.isFile()) {
            return;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(java.nio.file.Files.readAllBytes(file.toPath())));
            int n = Math.min(in.readInt(), MOST);
            for (int i = 0; i < n; i++) {
                int len = in.readInt();
                if (len < 0 || len > Packet.MOST_BYTES) {
                    break;
                }
                byte[] w = new byte[len];
                in.readFully(w);
                waiting.add(Packet.read(w));
            }
        } catch (IOException e) {
            waiting.clear(); // a damaged file: start empty rather than send something half read
        }
    }
}
