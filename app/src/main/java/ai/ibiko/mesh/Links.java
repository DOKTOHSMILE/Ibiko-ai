package ai.ibiko.mesh;

import java.util.ArrayList;
import java.util.List;

/** Several radios as one: Bluetooth for the room, LoRa for the town. Sends on each, and adds up what they reach. */
public final class Links implements Mesh.Link {
    private final List<Mesh.Link> all = new ArrayList<Mesh.Link>();

    public Links(Mesh.Link... links) {
        for (Mesh.Link l : links) {
            if (l != null) {
                all.add(l);
            }
        }
    }

    public boolean has(Mesh.Link l) {
        return all.contains(l);
    }

    @Override
    public void send(byte[] wire) {
        for (Mesh.Link l : all) {
            try {
                l.send(wire);
            } catch (RuntimeException ignored) {
                // the other radios still carry it
            }
        }
    }

    @Override
    public int peers() {
        int n = 0;
        for (Mesh.Link l : all) {
            n += l.peers();
        }
        return n;
    }

    @Override
    public String state() {
        StringBuilder b = new StringBuilder();
        for (Mesh.Link l : all) {
            b.append(b.length() == 0 ? "" : "; ").append(l.state());
        }
        return b.toString();
    }
}
