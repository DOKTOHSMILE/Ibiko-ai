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

    /** The longest web page or search result passed between Ibikos. */
    static final int MOST_WEB_CHARS = 12_000;
    /** The most facts sent in one packet. */
    static final int MOST_FACTS = 25;

    /** What the pilot is told about connections and shared knowledge, off the chat (a notification). */
    public interface Events {
        /** Another Ibiko asks to connect; the pilot accepts if their phone shows the same code. */
        void connectAsked(String id, String name, String code);

        void connected(String name);

        /** A connected Ibiko shared facts unasked; {@code kept} were new. */
        void learned(String name, int kept);

        /** A connected Ibiko raised an alert; it spreads to every Ibiko in reach. */
        default void alert(String name, String text) {
        }

        /** A connected Ibiko sealed a backup for this one; the pilot receives it in Settings with its password. */
        default void backupOffered(String id, String name, String file, long bytes) {
        }
    }

    /** This phone's own internet, used for connected Ibikos that have none. */
    public interface Web {
        boolean online();

        String search(String question);

        String get(String address);
    }

    /** This phone's confirmed knowledge: facts on a subject to share, and facts from a connected Ibiko to keep. */
    public interface Knower {
        /** Up to a few {question, answer} pairs the pilot confirmed, never about the pilot. */
        List<String[]> find(String subject);

        /** Keeps facts as unconfirmed (offered with "accurate?" until the pilot confirms); returns how many were new. */
        int learn(List<String[]> facts, String from);
    }

    /** Internet over Wi-Fi Direct ({@link MeshTunnel}): offered by the phone with internet, joined by the one without. */
    public interface Tunnels {
        /** Starts the group and the tunnel; "name\npassphrase\naddress", or null. May block. */
        String offer();

        /** The helping Ibiko answered: join its group (for internet, or only for files). */
        void ready(String body, String from, String id, boolean forFiles);
    }

    /** This phone's own model, thinking for a connected Ibiko: words back, or null when it can't now. */
    public interface Thinker {
        String think(String system, String prompt);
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
    public volatile Connections connections = new Connections(null);
    public volatile Events events;
    public volatile Web web;
    public volatile Knower knower;
    /** Which Ibikos said each fact, once per installation. */
    public volatile Sightings sightings = new Sightings(null);
    public volatile Tunnels tunnels;
    public volatile Thinker thinker;
    private final Map<Long, java.util.concurrent.CompletableFuture<String>> thinking =
            new java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<String>>();
    static final int MOST_THOUGHT_CHARS = 12_000;
    /** The files this phone gives connected Ibikos; set by the app. */
    public volatile Tunnel.Shelf shelf;
    private volatile boolean tunnelForFiles;
    private final Map<Long, Map<String, List<String>>> haveWaiting =
            new java.util.concurrent.ConcurrentHashMap<Long, Map<String, List<String>>>();
    /** The Ibiko asked for a tunnel last, and until when its answer is taken. */
    private volatile String tunnelAsked = "";
    private volatile long tunnelUntil;
    /** Ibikos that asked to connect, waiting for the pilot: id to key. */
    private final Map<String, byte[]> invites = new LinkedHashMap<String, byte[]>();
    /** When each invite came: a request to connect ends after {@link #LIFE_MS}. */
    private final Map<String, Long> invitedAt = new LinkedHashMap<String, Long>();
    /** The most requests to connect kept at once: a flood of new keys can't fill the phone. */
    static final int MOST_INVITES = 20;
    /** Ibikos this phone asked to connect: id to when the asking ends. */
    private final Map<String, Long> asking = new LinkedHashMap<String, Long>();
    private final Map<Long, java.util.concurrent.CompletableFuture<String>> webWaiting =
            new java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<String>>();
    private volatile int answered, asked, passedOn;
    /** The latest report from each connected Ibiko that watches: id to {text, when}. */
    private final Map<String, Object[]> reports = new java.util.concurrent.ConcurrentHashMap<String, Object[]>();
    /** The latest alerts heard, newest last. */
    private final List<String> alertsHeard = new java.util.concurrent.CopyOnWriteArrayList<String>();
    static final long ALERT_LIFE_MS = 6 * 3600_000L;
    static final int MOST_ALERT_CHARS = 300;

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
        Web w = web;
        String about = (offers.isEmpty() ? "" : offers + "; ") + "internet: " + (w != null && w.online() ? "yes" : "no");
        send(new Packet(Packet.Kind.HELLO, random.nextLong(), 0, keys.publicKey(), Packet.EVERYONE, name, now,
                now + 60_000, about));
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
            case ALERT:
                alertFrom(p, now);
                return;
            case BACKUP: {
                String[] b = plain(p.body).split("\t");
                Events e = events;
                if (connections.has(p.sender()) && e != null && b.length == 2 && BackupOffers.NAME.matcher(b[0]).matches()
                        && b[1].matches("\\d{1,15}")) {
                    e.backupOffered(p.sender(), label(p), b[0], Long.parseLong(b[1]));
                }
                return;
            }
            case REPORT:
                if (connections.has(p.sender())) {
                    reports.put(p.sender(), new Object[] {cap(plain(p.body)), now});
                }
                return;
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
            case CONNECT:
                connectAsked(p, now);
                return;
            case CONNECTED:
                connectedBy(p, now);
                return;
            case WEB:
                webFor(p, now);
                return;
            case WEB_RESULT: {
                java.util.concurrent.CompletableFuture<String> f = webWaiting.get(p.replyTo);
                if (f != null && connections.has(p.sender())) {
                    f.complete(p.body.isEmpty() ? null : p.body.replace("\u00A7", ""));
                }
                return;
            }
            case KNOW:
                knowFor(p, now);
                return;
            case KNOW_RESULT:
                knowledgeFrom(p);
                return;
            case TUNNEL:
                tunnelFor(p, now);
                return;
            case HAVE:
                haveFor(p, now);
                return;
            case THINK:
                thinkFor(p, now);
                return;
            case THOUGHT: {
                java.util.concurrent.CompletableFuture<String> f = thinking.get(p.replyTo);
                if (f != null && connections.has(p.sender())) {
                    f.complete(p.body.isEmpty() ? null : p.body.replace("\u00A7", ""));
                }
                return;
            }
            case HAS: {
                Map<String, List<String>> w = haveWaiting.get(p.replyTo);
                if (w != null && connections.has(p.sender())) {
                    for (String name : p.body.split("\n")) {
                        List<String> who = w.get(name.trim());
                        if (who != null) {
                            synchronized (who) {
                                if (!who.contains(p.sender())) {
                                    who.add(p.sender()); // a peer that answers twice still counts once
                                }
                            }
                        }
                    }
                }
                return;
            }
            case TUNNEL_READY: {
                Tunnels t = tunnels;
                if (t != null && p.sender().equals(tunnelAsked) && now <= tunnelUntil && connections.has(p.sender())
                        && !p.body.isEmpty()) {
                    tunnelAsked = "";
                    t.ready(p.body, label(p), p.sender(), tunnelForFiles);
                }
                return;
            }
            case HELLO:
            default:
        }
    }

    private String label(Packet p) {
        return p.name.isEmpty() ? "Ibiko " + p.sender().substring(0, 6) : p.name;
    }

    // ---- connections: an id the other Ibiko proves with its key, and both pilots agreeing --------------------------

    /** This Ibiko's id as the pilot reads it. */
    public String id() {
        return Connections.shown(me);
    }

    /** The pilot asked to connect to an Ibiko in reach (or accepted one that asked). */
    public String connect(String target, long now) {
        NodeDirectory.Node n = nodes.find(target, now);
        if (n == null) {
            return "I can't find an Ibiko called " + (target == null ? "" : target.trim()) + " in reach."
                    + (nodes.nearby(now).isEmpty() ? " No other Ibiko is in reach now." : " In reach: " + names(now) + ".");
        }
        String code = Connections.code(keys.publicKey(), n.key);
        if (connections.has(n.id)) {
            return "This Ibiko is already connected to " + n.label() + " (" + Connections.shown(n.id) + ").";
        }
        boolean invited;
        synchronized (invites) {
            invited = invites.containsKey(n.id);
            if (!invited) {
                asking.put(n.id, now + LIFE_MS);
            }
        }
        if (invited) {
            return accept(n.id, now);
        }
        send(new Packet(Packet.Kind.CONNECT, random.nextLong(), 0, keys.publicKey(), n.id, name, now, now + LIFE_MS, ""));
        return "Asked " + n.label() + " (" + Connections.shown(n.id) + ") to connect. Code " + code + ": when their"
                + " phone shows the same code, they accept, and the two Ibikos are connected.";
    }

    /** The pilot accepted an Ibiko that asked to connect. */
    public String accept(String id, long now) {
        byte[] key;
        synchronized (invites) {
            key = invites.remove(id);
            invitedAt.remove(id);
            if (key == null && asking.containsKey(id)) {
                return "Waiting for the other Ibiko to accept.";
            }
        }
        if (key == null) {
            return "That Ibiko's request to connect has ended. Ask it to connect again.";
        }
        String who = nodeName(id);
        connections.add(key, who, now);
        send(new Packet(Packet.Kind.CONNECTED, random.nextLong(), 0, keys.publicKey(), id, name, now, now + LIFE_MS, ""));
        Events e = events;
        if (e != null) {
            e.connected(who.isEmpty() ? Connections.shown(id) : who);
        }
        return "Connected to " + (who.isEmpty() ? "that Ibiko" : who) + " (" + Connections.shown(id) + ").";
    }

    /** An Ibiko that asked to connect and waits for the pilot: its id, name and the code both phones show. */
    public static final class Invite {
        public final String id, name, code;

        Invite(String id, String name, String code) {
            this.id = id;
            this.name = name;
            this.code = code;
        }
    }

    /** The Ibikos waiting for the pilot to accept or decline. */
    public List<Invite> invites() {
        List<Invite> out = new ArrayList<Invite>();
        synchronized (invites) {
            for (Map.Entry<String, byte[]> e : invites.entrySet()) {
                String who = nodeName(e.getKey());
                out.add(new Invite(e.getKey(), who.isEmpty() ? Connections.shown(e.getKey()) : who,
                        Connections.code(keys.publicKey(), e.getValue())));
            }
        }
        return out;
    }

    public void decline(String id) {
        synchronized (invites) {
            invites.remove(id);
            invitedAt.remove(id);
        }
    }

    /** Ends a connection; the other Ibiko can no longer use this one's internet or knowledge. */
    public boolean disconnect(String id) {
        return connections.remove(id);
    }

    private String nodeName(String id) {
        NodeDirectory.Node n = nodes.get(id);
        return n == null ? "" : n.name;
    }

    private void connectAsked(Packet p, long now) {
        String id = p.sender();
        boolean both;
        synchronized (invites) {
            Long until = asking.get(id);
            both = until != null && now <= until;
            if (!both && !connections.has(id)) {
                if (!invites.containsKey(id) && invites.size() >= MOST_INVITES) {
                    String oldest = invites.keySet().iterator().next();
                    invites.remove(oldest);
                    invitedAt.remove(oldest);
                }
                invites.put(id, p.from.clone());
                invitedAt.put(id, now);
            }
        }
        if (both || connections.has(id)) {
            // both pilots asked, or the other phone lost the connection (reinstalled with the same key): it holds
            synchronized (invites) {
                asking.remove(id);
            }
            connections.add(p.from, p.name, now);
            send(new Packet(Packet.Kind.CONNECTED, random.nextLong(), 0, keys.publicKey(), id, name, now, now + LIFE_MS, ""));
            Events e = events;
            if (e != null && both) {
                e.connected(label(p));
            }
            return;
        }
        Events e = events;
        if (e != null) {
            e.connectAsked(id, label(p), Connections.code(keys.publicKey(), p.from));
        }
    }

    private void connectedBy(Packet p, long now) {
        String id = p.sender();
        boolean asked;
        synchronized (invites) {
            Long until = asking.remove(id);
            asked = until != null && now <= until;
        }
        if (!asked) {
            return; // nobody here asked: an unasked "connected" connects nothing
        }
        connections.add(p.from, p.name, now);
        Events e = events;
        if (e != null) {
            e.connected(label(p));
        }
    }

    // ---- internet through a connected Ibiko ------------------------------------------------------------------------

    /** A connected Ibiko in reach that said it has internet, or null. */
    public NodeDirectory.Node internetPeer(long now) {
        for (NodeDirectory.Node n : nodes.nearby(now)) {
            if (n.online() && connections.has(n.id)) {
                return n;
            }
        }
        return null;
    }

    /**
     * A web search ("search") or page ("get") through a connected Ibiko with internet; null when none is in reach or it
     * didn't answer in time. Blocks: never on the screen's thread.
     */
    public String throughPeer(String what, String text, long waitMs) {
        long now = System.currentTimeMillis();
        NodeDirectory.Node n = internetPeer(now);
        if (n == null || text == null || text.trim().isEmpty()) {
            return null;
        }
        Packet p = new Packet(Packet.Kind.WEB, random.nextLong(), 0, keys.publicKey(), n.id, name, now, now + waitMs,
                what + "\n" + text.trim());
        java.util.concurrent.CompletableFuture<String> f = new java.util.concurrent.CompletableFuture<String>();
        webWaiting.put(p.id, f);
        try {
            send(p);
            return f.get(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            webWaiting.remove(p.id);
        }
    }

    private void webFor(final Packet p, long now) {
        final Web w = web;
        if (!connections.has(p.sender()) || w == null || !w.online()) {
            reply(Packet.Kind.WEB_RESULT, p, "", now); // only connected Ibikos use this phone's internet
            return;
        }
        int nl = p.body.indexOf('\n');
        final String what = nl < 0 ? "" : p.body.substring(0, nl);
        final String text = nl < 0 ? "" : p.body.substring(nl + 1);
        if (queued.incrementAndGet() > MOST_QUEUED) {
            queued.decrementAndGet();
            reply(Packet.Kind.WEB_RESULT, p, "", now);
            return;
        }
        run(() -> {
            String out = null;
            try {
                if ("search".equals(what)) {
                    out = w.search(text);
                } else if ("get".equals(what) && text.matches("(?i)https://\\S+")) {
                    out = w.get(text); // pages over https only: nothing on this phone's own network is reached
                }
            } catch (RuntimeException ignored) {
                // an empty result
            } finally {
                queued.decrementAndGet();
            }
            String o = out == null ? "" : out.replace("\u00A7", "");
            reply(Packet.Kind.WEB_RESULT, p, o.length() > MOST_WEB_CHARS ? o.substring(0, MOST_WEB_CHARS) : o,
                    System.currentTimeMillis());
        });
    }

    MeshKeys.Signer keys() {
        return keys;
    }

    /** Asks the connected Ibiko with internet in reach to lend it over Wi-Fi Direct; false when there is none. */
    public boolean askTunnel(long now) {
        NodeDirectory.Node n = internetPeer(now);
        return n != null && askTunnel(n.id, false, now);
    }

    /** Asks one connected Ibiko for its Wi-Fi Direct group: for its internet, or only to fetch files from it. */
    public boolean askTunnel(String id, boolean forFiles, long now) {
        if (!connections.has(id)) {
            return false;
        }
        tunnelAsked = id;
        tunnelForFiles = forFiles;
        tunnelUntil = now + 60_000;
        send(new Packet(Packet.Kind.TUNNEL, random.nextLong(), 0, keys.publicKey(), id, name, now, now + 60_000,
                forFiles ? "files" : ""));
        return true;
    }

    /**
     * Which connected Ibikos in reach can give each of these files: name to node ids, waited for up to {@code waitMs}.
     * Blocks: never on the screen's thread.
     */
    public Map<String, List<String>> whoHas(List<String> names, long waitMs) {
        Map<String, List<String>> out = new LinkedHashMap<String, List<String>>();
        for (String n : names) {
            out.put(n, new ArrayList<String>());
        }
        long now = System.currentTimeMillis();
        List<NodeDirectory.Node> to = new ArrayList<NodeDirectory.Node>();
        for (NodeDirectory.Node n : nodes.nearby(now)) {
            if (connections.has(n.id)) {
                to.add(n);
            }
        }
        if (to.isEmpty() || names.isEmpty()) {
            return out;
        }
        StringBuilder body = new StringBuilder();
        for (String n : names) {
            body.append(n).append('\n');
        }
        List<Long> ids = new ArrayList<Long>();
        for (NodeDirectory.Node n : to) {
            Packet p = new Packet(Packet.Kind.HAVE, random.nextLong(), 0, keys.publicKey(), n.id, name, now, now + waitMs,
                    body.toString());
            haveWaiting.put(p.id, out);
            ids.add(p.id);
            send(p);
        }
        long end = now + waitMs;
        try {
            while (System.currentTimeMillis() < end) {
                boolean all = true;
                for (List<String> who : out.values()) {
                    synchronized (who) {
                        all &= who.size() >= to.size();
                    }
                }
                if (all) {
                    break;
                }
                Thread.sleep(100);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            for (Long id : ids) {
                haveWaiting.remove(id);
            }
        }
        return out;
    }

    private void haveFor(Packet p, long now) {
        Tunnel.Shelf s = shelf;
        StringBuilder has = new StringBuilder();
        if (s != null && connections.has(p.sender())) {
            for (String n : p.body.split("\n")) {
                String name = n.trim();
                if (!name.isEmpty() && has.length() < 4000) {
                    try {
                        if (s.find(name) != null) {
                            has.append(name).append('\n');
                        }
                    } catch (RuntimeException ignored) {
                        // not given
                    }
                }
            }
        }
        reply(Packet.Kind.HAS, p, has.toString(), now);
    }

    private void tunnelFor(final Packet p, long now) {
        final Tunnels t = tunnels;
        final Web w = web;
        boolean files = "files".equals(p.body);
        if (t == null || !connections.has(p.sender()) || !files && (w == null || !w.online())) {
            reply(Packet.Kind.TUNNEL_READY, p, "", now);
            return;
        }
        run(() -> {
            String body;
            try {
                body = t.offer();
            } catch (RuntimeException e) {
                body = null;
            }
            reply(Packet.Kind.TUNNEL_READY, p, body == null ? "" : body, System.currentTimeMillis());
        });
    }

    // ---- brains on other Ibikos -----------------------------------------------------------------------------------

    /** The model a node said it runs ("brain: Qwen3 1.7B"), or "" when it offers none. */
    public static String brainOf(NodeDirectory.Node n) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("brain: ([^;]+)").matcher(n.about);
        String b = m.find() ? m.group(1).trim() : "";
        return b.equalsIgnoreCase("none") ? "" : b;
    }

    /** Connected Ibikos in reach whose own model can think for this one. */
    public List<NodeDirectory.Node> brains(long now) {
        List<NodeDirectory.Node> out = new ArrayList<NodeDirectory.Node>();
        for (NodeDirectory.Node n : nodes.nearby(now)) {
            if (connections.has(n.id) && !brainOf(n).isEmpty()) {
                out.add(n);
            }
        }
        return out;
    }

    /**
     * A connected Ibiko's own model, asked to think: its words, or null when it didn't answer in time. Blocks: never on
     * the screen's thread.
     */
    public String think(String peerId, String system, String prompt, long waitMs) {
        if (!connections.has(peerId)) {
            return null;
        }
        String s = system == null ? "" : system;
        String q = prompt == null ? "" : prompt;
        if (s.length() > 8_000) {
            s = s.substring(0, 8_000);
        }
        if (q.length() > 24_000) {
            q = q.substring(q.length() - 24_000); // the latest of a long prompt
        }
        long now = System.currentTimeMillis();
        Packet p = new Packet(Packet.Kind.THINK, random.nextLong(), 0, keys.publicKey(), peerId, name, now, now + waitMs,
                s + "\u0001" + q);
        java.util.concurrent.CompletableFuture<String> f = new java.util.concurrent.CompletableFuture<String>();
        thinking.put(p.id, f);
        try {
            send(p);
            String got = f.get(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS);
            return got == null || got.trim().isEmpty() ? null : got.trim();
        } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            thinking.remove(p.id);
        }
    }

    private void thinkFor(final Packet p, long now) {
        final Thinker t = thinker;
        int cut = p.body.indexOf('\u0001');
        if (t == null || cut < 0 || !connections.has(p.sender())) {
            reply(Packet.Kind.THOUGHT, p, "", now);
            return;
        }
        if (queued.incrementAndGet() > MOST_QUEUED) {
            queued.decrementAndGet();
            reply(Packet.Kind.THOUGHT, p, "", now);
            return;
        }
        final String system = p.body.substring(0, cut), prompt = p.body.substring(cut + 1);
        run(() -> {
            String out = null;
            try {
                out = t.think(system, prompt);
            } catch (RuntimeException ignored) {
                // nothing thought
            } finally {
                queued.decrementAndGet();
            }
            String o = out == null ? "" : out.replace("\u00A7", "").trim();
            reply(Packet.Kind.THOUGHT, p, o.length() > MOST_THOUGHT_CHARS ? o.substring(0, MOST_THOUGHT_CHARS) : o,
                    System.currentTimeMillis());
        });
    }

    // ---- knowledge between connected Ibikos ------------------------------------------------------------------------

    /**
     * Fetches what connected Ibikos know about a subject, or shares this phone's confirmed facts on it with them.
     * {@code target} is an Ibiko's name or id, or "all" for every connected Ibiko in reach.
     */
    public String know(boolean share, String target, String subject, long now, Replies replies) {
        String s = plain(subject);
        if (s.isEmpty()) {
            return share ? "What should I share?" : "What should I ask them about?";
        }
        List<NodeDirectory.Node> to = new ArrayList<NodeDirectory.Node>();
        String t = target == null ? "" : target.trim();
        if (t.isEmpty() || t.matches("(?i)nearby|all|any|everyone|everybody|ibikos?")) {
            for (NodeDirectory.Node n : nodes.nearby(now)) {
                if (connections.has(n.id)) {
                    to.add(n);
                }
            }
            if (to.isEmpty()) {
                return "No connected Ibiko is in reach. Connect to one first: say \"connect to\" and its name.";
            }
        } else {
            NodeDirectory.Node n = nodes.find(t, now);
            if (n == null) {
                return "I can't find an Ibiko called " + t + " in reach.";
            }
            if (!connections.has(n.id)) {
                return n.label() + " isn't connected to this Ibiko yet. Knowledge goes only between connected Ibikos:"
                        + " say \"connect to " + n.label() + "\" first.";
            }
            to.add(n);
        }
        StringBuilder who = new StringBuilder();
        for (NodeDirectory.Node n : to) {
            who.append(who.length() == 0 ? "" : ", ").append(n.label());
        }
        if (share) {
            Knower k = knower;
            List<String[]> facts = k == null ? new ArrayList<String[]>() : k.find(s);
            if (facts.isEmpty()) {
                return "I have nothing you confirmed about " + s + " to share.";
            }
            String body = facts(facts);
            for (NodeDirectory.Node n : to) {
                send(new Packet(Packet.Kind.KNOW_RESULT, random.nextLong(), 0, keys.publicKey(), n.id, name, now,
                        now + LIFE_MS, body));
            }
            return "Shared " + facts.size() + (facts.size() == 1 ? " fact" : " facts") + " about " + s + " with " + who + ".";
        }
        for (NodeDirectory.Node n : to) {
            Packet p = new Packet(Packet.Kind.KNOW, random.nextLong(), 0, keys.publicKey(), n.id, name, now, now + LIFE_MS, s);
            synchronized (waiting) {
                waiting.put(p.id, new Waiting(replies, now + WAIT_MS, true));
            }
            send(p);
        }
        return "Asked " + who + " what they know about " + s + ".";
    }

    static String facts(List<String[]> facts) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String[] f : facts) {
            if (f.length < 2 || n++ >= MOST_FACTS) {
                break;
            }
            b.append(line(f[0])).append('\t').append(line(f[1])).append('\n');
        }
        return b.toString();
    }

    private static String line(String s) {
        return plain(s).replace('\t', ' ').replace('\n', ' ');
    }

    static List<String[]> facts(String body) {
        List<String[]> out = new ArrayList<String[]>();
        for (String l : plain(body.length() > 60_000 ? body.substring(0, 60_000) : body).split("\n")) {
            String[] f = l.split("\t", 2);
            if (f.length == 2 && !f[0].trim().isEmpty() && !f[1].trim().isEmpty() && out.size() < MOST_FACTS) {
                out.add(new String[] {f[0].trim(), f[1].trim()});
            }
        }
        return out;
    }

    private void knowFor(final Packet p, long now) {
        final Knower k = knower;
        if (!connections.has(p.sender()) || k == null) {
            reply(Packet.Kind.KNOW_RESULT, p, "", now);
            return;
        }
        run(() -> {
            String body;
            try {
                body = facts(k.find(plain(p.body)));
            } catch (RuntimeException e) {
                body = "";
            }
            reply(Packet.Kind.KNOW_RESULT, p, body, System.currentTimeMillis());
        });
    }

    private void knowledgeFrom(Packet p) {
        if (!connections.has(p.sender())) {
            return; // knowledge is taken only from connected Ibikos
        }
        List<String[]> facts = facts(p.body);
        for (String[] f : facts) {
            sightings.saw(f[0], f[1], p.sender()); // once per installation, however often it is sent
        }
        Knower k = knower;
        int kept = 0;
        if (k != null && !facts.isEmpty()) {
            try {
                kept = k.learn(facts, label(p));
            } catch (RuntimeException ignored) {
                // nothing kept
            }
        }
        Waiting w = null;
        if (p.replyTo != 0) {
            synchronized (waiting) {
                w = waiting.remove(p.replyTo);
                if (w != null) {
                    w.answers++;
                }
            }
        }
        if (w != null) {
            if (facts.isEmpty()) {
                w.to.answered(label(p), "Nothing confirmed about that.");
            } else {
                StringBuilder s = new StringBuilder(facts.size() + (facts.size() == 1 ? " fact" : " facts") + ", "
                        + kept + " new to me. I keep them as unconfirmed, and ask \"accurate?\" when I use one:");
                for (String[] f : facts) {
                    int n = sightings.count(f[0], f[1]);
                    s.append("\n- ").append(f[0]).append(": ").append(f[1])
                            .append(n > 1 ? " (" + n + " Ibikos say so)" : "");
                }
                w.to.answered(label(p), s.toString());
            }
        } else if (p.replyTo == 0) {
            Events e = events;
            if (e != null && !facts.isEmpty()) {
                e.learned(label(p), kept);
            }
        }
    }

    private void run(Runnable job) {
        if (work == null) {
            job.run();
        } else {
            work.execute(job);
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
        run(job);
    }

    private void reply(Packet asked, String text, long now) {
        reply(Packet.Kind.ANSWER, asked, text, now);
    }

    private void reply(Packet.Kind kind, Packet asked, String text, long now) {
        send(new Packet(kind, random.nextLong(), asked.id, keys.publicKey(), asked.sender(), name, now,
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
        synchronized (invites) {
            for (Iterator<Map.Entry<String, Long>> i = invitedAt.entrySet().iterator(); i.hasNext(); ) {
                Map.Entry<String, Long> e = i.next();
                if (now - e.getValue() > LIFE_MS) {
                    invites.remove(e.getKey());
                    i.remove();
                }
            }
            for (Iterator<Long> i = asking.values().iterator(); i.hasNext(); ) {
                if (now > i.next()) {
                    i.remove();
                }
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
            s.append("\n- ").append(n.label()).append(" (").append(Connections.shown(n.id)).append(", ")
                    .append(connections.has(n.id) ? "connected \u2713" : "not connected").append(')');
            if (!n.about.isEmpty()) {
                s.append(", ").append(plain(n.about));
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
        StringBuilder linked = new StringBuilder();
        for (Connections.Peer p : connections.all()) {
            linked.append(linked.length() == 0 ? "" : ", ").append(p.name.isEmpty() ? Connections.shown(p.id) : p.name);
        }
        return "This Ibiko: " + (name.isEmpty() ? "Ibiko " + me.substring(0, 6) : name) + ", id " + id() + "."
                + "\nConnected Ibikos: " + (linked.length() == 0 ? "none" : linked) + "."
                + "\nInternet through a connected Ibiko: " + (MeshTunnel.active() ? "on, through " + MeshTunnel.helper()
                + " over Wi-Fi Direct" : internetPeer(now) == null ? "none in reach" : internetPeer(now).label() + " can lend it")
                + "."
                + "\nRadios: " + (l == null ? "off" : l.state()) + "."
                + "\nIn reach: " + nodes.nearby(now).size() + "."
                + "\nWaiting to send: " + outbox.size() + "; questions waiting for answers: " + open + "."
                + "\nAsked " + asked + ", answered " + answered + ", passed on " + passedOn + " since the network started.";
    }

    private static String cap(String t) {
        return t.length() > MOST_ALERT_CHARS ? t.substring(0, MOST_ALERT_CHARS - 1) + "\u2026" : t;
    }

    /** Connected Ibikos in reach now. */
    public List<NodeDirectory.Node> connectedInReach(long now) {
        List<NodeDirectory.Node> out = new ArrayList<NodeDirectory.Node>();
        for (NodeDirectory.Node n : nodes.nearby(now)) {
            if (connections.has(n.id)) {
                out.add(n);
            }
        }
        return out;
    }

    /** Tells a connected Ibiko a sealed backup waits for it on this phone's shelf. */
    public boolean offerBackup(String id, String file, long bytes, long now) {
        if (!connections.has(id)) {
            return false;
        }
        send(new Packet(Packet.Kind.BACKUP, random.nextLong(), 0, keys.publicKey(), id, name, now, now + LIFE_MS,
                file + "\t" + bytes));
        return true;
    }

    /** Sends an alert to every Ibiko in reach, carried on over every hop; connected Ibikos show it to their pilots. */
    public String alert(String text, long now) {
        String t = cap(plain(text));
        if (t.isEmpty()) {
            return "What should the alert say?";
        }
        send(new Packet(Packet.Kind.ALERT, random.nextLong(), 0, keys.publicKey(), Packet.EVERYONE, name, now,
                now + ALERT_LIFE_MS, t));
        return "Alert sent to every Ibiko in reach, and passed on from there: \"" + t + "\". Ibikos connected to this one"
                + " show it to their pilots.";
    }

    /** What this watching Ibiko reads, for its connected Ibikos. */
    public void report(String text, long now) {
        send(new Packet(Packet.Kind.REPORT, random.nextLong(), 0, keys.publicKey(), Packet.EVERYONE, name, now,
                now + 30 * 60_000L, cap(plain(text))));
    }

    private void alertFrom(Packet p, long now) {
        if (!connections.has(p.sender())) {
            return; // carried on for others, but shown only from Ibikos this pilot connected to
        }
        String t = cap(plain(p.body));
        alertsHeard.add(label(p) + ": " + t);
        while (alertsHeard.size() > 10) {
            alertsHeard.remove(0);
        }
        Events e = events;
        if (e != null) {
            e.alert(label(p), t);
        }
    }

    /** The network as text: this phone, the radios, every Ibiko by how many hops away, reports and alerts. */
    public String map(long now) {
        Link l = link;
        StringBuilder s = new StringBuilder("Map of the Ibiko network\n");
        s.append("\u25C9 ").append(name.isEmpty() ? "Ibiko " + me.substring(0, 6) : name).append(" (this phone) \u2014 ")
                .append(l == null ? "radios off" : l.state()).append('\n');
        List<NodeDirectory.Node> in = nodes.nearby(now);
        int most = 0;
        for (NodeDirectory.Node n : in) {
            most = Math.max(most, n.hops);
        }
        for (int h = 0; h <= most; h++) {
            boolean head = false;
            for (NodeDirectory.Node n : in) {
                if (n.hops != h) {
                    continue;
                }
                if (!head) {
                    s.append(h == 0 ? "  \u251C next to this phone\n" : "  \u251C " + (h + 1) + " hops away\n");
                    head = true;
                }
                s.append("  \u2502   \u2022 ").append(n.label()).append(connections.has(n.id) ? " \u2713" : "");
                String brain = brainOf(n);
                if (!brain.isEmpty()) {
                    s.append(", brain ").append(brain);
                }
                Object[] r = reports.get(n.id);
                if (r != null) {
                    s.append(", reports ").append(r[0]).append(" (").append(Math.max(0, (now - (Long) r[1]) / 60_000))
                            .append(" min ago)");
                }
                s.append('\n');
            }
        }
        if (in.isEmpty()) {
            s.append("  \u2514 no other Ibiko in reach\n");
        }
        s.append("Internet: ").append(MeshTunnel.active() ? "through " + MeshTunnel.helper()
                : internetPeer(now) == null ? "none lent in reach" : internetPeer(now).label() + " can lend it").append('\n');
        if (!alertsHeard.isEmpty()) {
            s.append("Latest alerts:");
            for (String a : alertsHeard) {
                s.append("\n  ! ").append(a);
            }
        }
        return s.toString().trim();
    }

    private String names(long now) {
        StringBuilder s = new StringBuilder();
        for (NodeDirectory.Node n : nodes.nearby(now)) {
            s.append(s.length() == 0 ? "" : ", ").append(n.label());
        }
        return s.toString();
    }
}
