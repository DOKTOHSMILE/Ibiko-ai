package ai.ibiko.mesh;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Every Ibiko heard from lately: its id, its name and what it said it offers. Pure Java. */
public final class NodeDirectory {
    /** How long an Ibiko counts as in reach after it was last heard. */
    public static final long REACH_MS = 180_000;
    /** The most Ibikos remembered at once. */
    static final int MOST_NODES = 500;

    public static final class Node {
        public final String id;
        public final String name;
        /** What it offers, as it said it ("brain: Qwen; internet: yes"). */
        public final String about;
        public final long heard;
        public final int hops;
        /** Its public key, checked against its id by every packet's signature. */
        public final byte[] key;

        Node(String id, String name, String about, long heard, int hops, byte[] key) {
            this.key = key;
            this.id = id;
            this.name = name;
            this.about = about;
            this.heard = heard;
            this.hops = hops;
        }

        /** Whether it said it has internet. */
        public boolean online() {
            return about.contains("internet: yes");
        }

        public String label() {
            return name.isEmpty() ? "Ibiko " + id.substring(0, Math.min(6, id.length())) : name;
        }
    }

    private final Map<String, Node> nodes = new LinkedHashMap<String, Node>();

    /** Notes the sender of a packet that passed the router. */
    public synchronized void heard(Packet p, long now) {
        Node was = nodes.get(p.sender());
        if (was == null && nodes.size() >= MOST_NODES) {
            nodes.values().removeIf(n -> now - n.heard > REACH_MS); // long gone: a flood of new keys can't fill the phone
            if (nodes.size() >= MOST_NODES) {
                nodes.remove(nodes.keySet().iterator().next());
            }
        }
        String about = p.kind == Packet.Kind.HELLO ? p.body : was == null ? "" : was.about;
        nodes.remove(p.sender()); // the latest heard last, so the oldest goes first when full
        nodes.put(p.sender(), new Node(p.sender(), p.name, about, now, p.hops, p.from));
    }

    /** An Ibiko heard at any time, by id, or null. */
    public synchronized Node get(String id) {
        return nodes.get(id);
    }

    /** The Ibikos in reach, last heard first. */
    public synchronized List<Node> nearby(long now) {
        List<Node> out = new ArrayList<Node>();
        for (Node n : nodes.values()) {
            if (now - n.heard <= REACH_MS) {
                out.add(n);
            }
        }
        out.sort((a, b) -> Long.compare(b.heard, a.heard));
        return out;
    }

    /** The Ibiko in reach whose name or id the pilot gave, or null. */
    public synchronized Node find(String said, long now) {
        String s = said == null ? "" : said.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            return null;
        }
        Node named = null;
        for (Node n : nearby(now)) {
            String name = n.name.toLowerCase(Locale.ROOT);
            if (n.id.startsWith(s) || name.equals(s)) {
                return n;
            }
            if (named == null && !name.isEmpty() && (name.contains(s) || s.contains(name))) {
                named = n;
            }
        }
        return named;
    }
}
