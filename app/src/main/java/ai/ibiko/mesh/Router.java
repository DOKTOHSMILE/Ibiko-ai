package ai.ibiko.mesh;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What to do with a packet that arrived: keep it for this phone, pass it on, both, or drop it. Unsigned, forged, stale,
 * already-seen and this phone's own echoed packets are dropped; a packet for one Ibiko is passed on until it has crossed
 * {@link Packet#MAX_HOPS} radios; "I'm here" stays one hop. Pure Java.
 */
public final class Router {
    public enum Step {
        DROP, DELIVER, FORWARD, DELIVER_AND_FORWARD
    }

    /** How many packet ids are remembered, so a packet that comes round again isn't handled twice. */
    static final int REMEMBERED = 4096;

    private final String me;
    private final Map<String, Boolean> seen = new LinkedHashMap<String, Boolean>(256, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > REMEMBERED;
        }
    };

    public Router(String me) {
        this.me = me;
    }

    /** Marks a packet this phone sent, so its echo from a neighbour is dropped. */
    public synchronized void sent(Packet p) {
        seen.put(p.sender() + ":" + p.id, Boolean.TRUE);
    }

    public synchronized Step decide(Packet p, long now) {
        if (p == null || now > p.expires || p.hops > Packet.MAX_HOPS) {
            return Step.DROP;
        }
        String sender = p.sender();
        if (sender.equals(me) || seen.containsKey(sender + ":" + p.id)) {
            return Step.DROP;
        }
        if (!p.verified()) {
            return Step.DROP; // checked after the cheap tests: a repeat costs no signature check
        }
        seen.put(sender + ":" + p.id, Boolean.TRUE);
        boolean mine = me.equals(p.to);
        boolean everyone = Packet.EVERYONE.equals(p.to);
        boolean onward = !mine && p.kind != Packet.Kind.HELLO && p.hops < Packet.MAX_HOPS;
        if ((mine || everyone) && onward) {
            return Step.DELIVER_AND_FORWARD;
        }
        if (mine || everyone) {
            return Step.DELIVER;
        }
        return onward ? Step.FORWARD : Step.DROP;
    }
}
