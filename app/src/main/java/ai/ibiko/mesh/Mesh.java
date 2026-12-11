package ai.ibiko.mesh;

import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Ibiko network on this phone: asks other Ibikos questions, answers theirs with this phone's brain, and passes on
 * packets meant for someone further away. It reaches the radios through a {@link Link} and the brain through an
 * {@link Answerer}, so it runs, and is tested, in plain Java.
 * <p>
 * Words from another Ibiko never run anything: a question is answered in plain words by a brain told it comes from
 * another Ibiko, and every function mark ({@code §}) is taken out of what goes out and what comes in.
 */
public final class Mesh {
    /** How long a question waits for answers. */
    public static final long WAIT_MS = 90_000;
    /** How long a packet is worth delivering. */
    static final long LIFE_MS = 10 * 60_000;
    /** The longest question or answer sent. */
    static final int MOST_CHARS = 4000;
    /** Questions from other Ibikos waiting for this phone's brain; past this they are told it is busy. */
    static final int MOST_QUEUED = 3;

    /** The radios: sends bytes to every Ibiko in reach. */
    public interface Link {
        void send(byte[] wire);

        /** How many Ibikos the radio can reach now. */
        int peers();

        /** "Bluetooth on, 2 in reach", for the status line. */
        String state();
    }

    /** This phone's brain, asked on another Ibiko's behalf; plain words back, or null when it can't answer. */
    public interface Answerer {
        String answer(String question, String askedBy);
    }

    /** Where answers to this phone's questions go. */
    public interface Replies {
        void answered(String ibiko, String text);

        /** No Ibiko answered in time. */
        void none(String why);
    }

    private static final class Waiting {
        final Replies to;
        final long until;
        final boolean one;
        int answers;

        Waiting(Replies to, long until, boolean one) {
            this.to = to;
            this.until = until;
            this.one = one;
        }
    }

    private final MeshKeys.Signer keys;
    public final String me;
    public final Router router;
    public final NodeDirectory nodes = new NodeDirectory();
    public final Outbox outbox;
    private final java.util.concurrent.ExecutorService work;
    private final java.util.concurrent.atomic.AtomicInteger queued = new java.util.concurrent.atomic.AtomicInteger();
    private final Map<Long, Waiting> waiting = new LinkedHashMap<Long, Waiting>();
    private final java.security.SecureRandom random = new java.security.SecureRandom();
    public volatile String name = "";
    /** What this Ibiko offers, said in its hello ("brain: Qwen 1.5B; internet: no"). */
    public volatile String offers = "";
    public volatile Link link;
    public volatile Answerer answerer;
    private volatile int answered, asked, passedOn;

    public Mesh(MeshKeys.Signer keys, Outbox outbox, java.util.concurrent.ExecutorService work) {
        this.keys = keys;
        this.me = Packet.nodeId(keys.publicKey());
        this.router = new Router(me);
        this.outbox = outbox == null ? new Outbox(null) : outbox;
        this.work = work;
    }

    /** Words with every function mark taken out: what passes between Ibikos is never an order. */
    public static String plain(String text) {
        String t = text == null ? "" : text.replace("§", "").trim();
        return t.length() > MOST_CHARS ? t.substring(0, MOST_CHARS) : t;
    }

    /**
     * Asks a question. {@code target} is an Ibiko's name or id, or "nearby" / "all" for every Ibiko in reach. Returns
     * what the pilot is told now, and answers go to {@code replies} as they come.
     */
    public String ask(String target, String question, long now, Replies replies) {
        String q = plain(question);
        if (q.isEmpty()) {
            return "What should I ask?";
        }
        String t = target == null ? "" : target.trim();
        String to = Packet.EVERYONE;
        String who = "the Ibikos in reach";
        boolean one = false;
        if (!t.isEmpty() && !t.matches("(?i)nearby|all|any|everyone|everybody|ibikos?")) {
            NodeDirectory.Node n = nodes.find(t, now);
            if (n == null) {
                return "I can't find an Ibiko called " + t + " in reach." + (nodes.nearby(now).isEmpty()
                        ? " No other Ibiko is in reach now." : " In reach: " + names(now) + ".");
            }
            to = n.id;
            who = n.label();
            one = true;
        }
        Packet p = new Packet(Packet.Kind.ASK, random.nextLong(), 0, keys.publicKey(), to, name, now, now + LIFE_MS, q);
        synchronized (waiting) {
            waiting.put(p.id, new Waiting(replies, now + WAIT_MS, one));
        }
        asked++;
        send(p);
        Link l = link;
        return l == null || l.peers() == 0
                ? "No other Ibiko is in reach yet. I'll keep the question for " + (LIFE_MS / 60_000)
                + " minutes and send it when one comes."
                : "Asked " + who + ". Their answer will show here.";
    }

    /** Says this Ibiko is here, with its name and what it offers. */
    public void hello(long now) {
        send(new Packet(Packet.Kind.HELLO, random.nextLong(), 0, keys.publicKey(), Packet.EVERYONE, name, now,
                now + 60_000, offers));
    }

    /** Bytes from a radio. */
    public void receive(byte[] wire, long now) {
        Packet p;
        try {
            p = Packet.read(wire);
        } catch (java.io.IOException e) {
            return; // damaged or not ours
        }
        Router.Step step = router.decide(p, now);
        if (step == Router.Step.DROP) {
            return;
        }
        nodes.heard(p, now);
        if (step == Router.Step.FORWARD || step == Router.Step.DELIVER_AND_FORWARD) {
            p.hops++;
            passedOn++;
            Link l = link;
            if (l != null) {
                l.send(p.write());
            }
        }
        if (step == Router.Step.DELIVER || step == Router.Step.DELIVER_AND_FORWARD) {
            deliver(p, now);
        }
    }

    private void deliver(final Packet p, long now) {
        switch (p.kind) {
            case ASK:
                answer(p, now);
                return;
            case ANSWER: {
                Waiting w;
                synchronized (waiting) {
                    w = waiting.get(p.replyTo);
                    if (w != null) {
                        w.answers++;
                        if (w.one) {
                            waiting.remove(p.replyTo);
                        }
                    }
                }
                if (w != null) {
                    String from = p.name.isEmpty() ? "Ibiko " + p.sender().substring(0, 6) : p.name;
                    w.to.answered(from, plain(p.body));
                }
                return;
            }
            case HELLO:
            default:
        }
    }

    private void answer(final Packet p, final long now) {
        final Answerer a = answerer;
        if (a == null) {
            reply(p, "This Ibiko has no brain ready to answer.", now);
            return;
        }
        if (queued.incrementAndGet() > MOST_QUEUED) {
            queued.decrementAndGet();
            reply(p, "This Ibiko is busy with other questions. Ask again in a few minutes.", now);
            return;
        }
        Runnable job = () -> {
            String text;
            try {
                text = a.answer(plain(p.body), p.name.isEmpty() ? "another Ibiko" : p.name);
            } catch (RuntimeException e) {
                text = null;
            } finally {
                queued.decrementAndGet();
            }
            String said = plain(text);
            answered++;
            reply(p, said.isEmpty() ? "This Ibiko couldn't answer that." : said, System.currentTimeMillis());
        };
        if (work == null) {
            job.run();
        } else {
            work.execute(job);
        }
    }

    private void reply(Packet asked, String text, long now) {
        send(new Packet(Packet.Kind.ANSWER, random.nextLong(), asked.id, keys.publicKey(), asked.sender(), name, now,
                now + LIFE_MS, text));
    }

    private void send(Packet p) {
        try {
            p.sign(keys);
        } catch (GeneralSecurityException e) {
            return; // the key is gone (Keystore reset): nothing unsigned goes out
        }
        router.sent(p);
        Link l = link;
        if (l != null && l.peers() > 0) {
            l.send(p.write());
        } else if (p.kind != Packet.Kind.HELLO) {
            outbox.add(p);
        }
    }

    /** Every few seconds: sends what waited for a hop, and closes questions nobody answered in time. */
    public void tick(long now) {
        Link l = link;
        if (l != null && l.peers() > 0) {
            for (Packet p : outbox.due(now)) {
                l.send(p.write());
                outbox.sent(p);
            }
        }
        List<Waiting> late = new ArrayList<Waiting>();
        synchronized (waiting) {
            for (Iterator<Waiting> i = waiting.values().iterator(); i.hasNext(); ) {
                Waiting w = i.next();
                if (now > w.until) {
                    i.remove();
                    if (w.answers == 0) {
                        late.add(w);
                    }
                }
            }
        }
        for (Waiting w : late) {
            w.to.none(l == null || l.peers() == 0 ? "No other Ibiko came into reach." : "No Ibiko answered in time.");
        }
    }

    /** The Ibikos in reach, for the pilot. */
    public String nearby(long now) {
        List<NodeDirectory.Node> in = nodes.nearby(now);
        if (in.isEmpty()) {
            return "No other Ibiko is in reach. The other phone needs Ibiko open with the network on, within Bluetooth"
                    + " range (about 10 metres).";
        }
        StringBuilder s = new StringBuilder(in.size() == 1 ? "1 Ibiko in reach:" : in.size() + " Ibikos in reach:");
        for (NodeDirectory.Node n : in) {
            s.append("\n- ").append(n.label());
            if (!n.about.isEmpty()) {
                s.append(" (").append(plain(n.about)).append(')');
            }
            s.append(n.hops == 0 ? ", next to this phone" : ", " + (n.hops + 1) + " hops away")
                    .append(", heard ").append(Math.max(0, (now - n.heard) / 1000)).append("s ago");
        }
        return s.toString();
    }

    /** Which routes are up and what is waiting, for the pilot. */
    public String status(long now) {
        Link l = link;
        int open;
        synchronized (waiting) {
            open = waiting.size();
        }
        return "This Ibiko: " + (name.isEmpty() ? "Ibiko " + me.substring(0, 6) : name) + " (" + me.substring(0, 6) + ")."
                + "\nBluetooth: " + (l == null ? "off" : l.state()) + "."
                + "\nIn reach: " + nodes.nearby(now).size() + "."
                + "\nWaiting to send: " + outbox.size() + "; questions waiting for answers: " + open + "."
                + "\nAsked " + asked + ", answered " + answered + ", passed on " + passedOn + " since the network started.";
    }

    private String names(long now) {
        StringBuilder s = new StringBuilder();
        for (NodeDirectory.Node n : nodes.nearby(now)) {
            s.append(s.length() == 0 ? "" : ", ").append(n.label());
        }
        return s.toString();
    }
}
