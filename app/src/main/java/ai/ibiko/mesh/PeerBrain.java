package ai.ibiko.mesh;

import java.util.ArrayList;
import java.util.List;

/**
 * Another Ibiko's model answering for this phone: when this phone's model rests (too hot, cooling down, battery low)
 * or when the pilot chose a peer's brain (§IB), and as extra thinkers in Think 2. Only connected Ibikos, only their own
 * on-phone models (never their pilot's API), and what comes back is words: no function runs from it.
 */
public final class PeerBrain {
    private PeerBrain() {
    }

    /** How long a peer's model is given for one answer. */
    static final long WAIT_MS = 180_000;
    /** The model name a peer thinker carries in Think 2: "peer:<id>:<name>". */
    public static final String PREFIX = "peer:";

    /** The pilot's choice (§IB): "" (only while this phone rests), "strongest", or a node id. */
    public static volatile String chosen = "";

    /** The peer to answer now, or null: the chosen one, else the strongest when this phone rests or "strongest" is set. */
    static NodeDirectory.Node pick(Mesh m, boolean resting, long now) {
        List<NodeDirectory.Node> brains = m.brains(now);
        if (brains.isEmpty()) {
            return null;
        }
        String c = chosen;
        if (!c.isEmpty() && !"strongest".equals(c)) {
            for (NodeDirectory.Node n : brains) {
                if (n.id.equals(c)) {
                    return n;
                }
            }
            if (!resting) {
                return null; // the chosen Ibiko is out of reach: this phone answers
            }
        } else if (c.isEmpty() && !resting) {
            return null;
        }
        NodeDirectory.Node best = null;
        double strength = -1;
        for (NodeDirectory.Node n : brains) {
            double s = ai.ibiko.llm.ThinkTwo.strength(Mesh.brainOf(n));
            if (s > strength) {
                strength = s;
                best = n;
            }
        }
        return best;
    }

    /** The conversation as one prompt for a peer: the latest turns, then the message. */
    static String prompt(List<String[]> turns) {
        StringBuilder b = new StringBuilder();
        int from = Math.max(0, turns.size() - 7);
        for (int i = from; i < turns.size(); i++) {
            String[] t = turns.get(i);
            boolean last = i == turns.size() - 1;
            b.append(last ? "" : "user".equals(t[0]) ? "User: " : "Ibiko: ").append(t[1]).append(last ? "" : "\n\n");
        }
        return b.toString();
    }

    /**
     * {name, answer} from a peer, or null when none should or could answer. {@code resting} is why this phone's model
     * can't run now, or null.
     */
    public static String[] answer(String system, List<String[]> turns, String resting) {
        Mesh m = MeshService.current();
        if (m == null || turns == null || turns.isEmpty()) {
            return null;
        }
        NodeDirectory.Node n = pick(m, resting != null, System.currentTimeMillis());
        if (n == null) {
            return null;
        }
        String got = m.think(n.id, system, prompt(turns), WAIT_MS);
        return got == null ? null : new String[] {n.label() + "'s model (" + Mesh.brainOf(n) + ")", got};
    }

    /** Peer models in reach, as Think 2 thinkers (at most {@code most}). */
    public static List<ai.ibiko.llm.ThinkTwo.Thinker> thinkers(int most) {
        List<ai.ibiko.llm.ThinkTwo.Thinker> out = new ArrayList<ai.ibiko.llm.ThinkTwo.Thinker>();
        Mesh m = MeshService.current();
        if (m == null) {
            return out;
        }
        for (NodeDirectory.Node n : m.brains(System.currentTimeMillis())) {
            if (out.size() >= most) {
                break;
            }
            out.add(new ai.ibiko.llm.ThinkTwo.Thinker(-1, PREFIX + n.id + ":" + n.label() + " (" + Mesh.brainOf(n) + ")"));
        }
        return out;
    }

    /** One peer thinker's notes, or null. */
    public static String think(ai.ibiko.llm.ThinkTwo.Thinker t, String system, String prompt) {
        Mesh m = MeshService.current();
        if (m == null || t == null || t.model == null || !t.model.startsWith(PREFIX)) {
            return null;
        }
        String rest = t.model.substring(PREFIX.length());
        int colon = rest.indexOf(':');
        return colon < 0 ? null : m.think(rest.substring(0, colon), system, prompt, WAIT_MS);
    }
}
