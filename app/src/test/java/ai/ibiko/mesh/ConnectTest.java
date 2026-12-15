package ai.ibiko.mesh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Connecting two Ibikos, and the internet and knowledge that pass only between connected ones. */
public class ConnectTest {
    private static final class Air implements Mesh.Link {
        Mesh other;

        @Override
        public void send(byte[] wire) {
            other.receive(wire, System.currentTimeMillis());
        }

        @Override
        public int peers() {
            return 1;
        }

        @Override
        public String state() {
            return "test";
        }
    }

    private static final class Seen implements Mesh.Events {
        String asked, code, connected;

        @Override
        public void connectAsked(String id, String name, String code) {
            asked = id;
            this.code = code;
        }

        @Override
        public void connected(String name) {
            connected = name;
        }

        @Override
        public void learned(String name, int kept) {
        }
    }

    private static Mesh[] pair() throws Exception {
        Mesh lagos = new Mesh(MeshKeys.memory(), null, null);
        Mesh warri = new Mesh(MeshKeys.memory(), null, null);
        lagos.name = "Lagos";
        warri.name = "Warri";
        Air a = new Air(), b = new Air();
        a.other = warri;
        b.other = lagos;
        lagos.link = a;
        warri.link = b;
        long now = System.currentTimeMillis();
        lagos.hello(now);
        warri.hello(now);
        return new Mesh[] {lagos, warri};
    }

    @Test
    public void codeIsTheSameOnBothPhones() throws Exception {
        byte[] a = MeshKeys.memory().publicKey(), b = MeshKeys.memory().publicKey();
        assertEquals(Connections.code(a, b), Connections.code(b, a));
        assertTrue(Connections.code(a, b).matches("\\d{3} \\d{3}"));
        assertEquals("IBK-0011-2233-4455-6677", Connections.shown("0011223344556677"));
    }

    @Test
    public void connectsOnlyWhenTheOtherPilotAccepts() throws Exception {
        Mesh[] m = pair();
        Seen lagosSaw = new Seen(), warriSaw = new Seen();
        m[0].events = lagosSaw;
        m[1].events = warriSaw;
        long now = System.currentTimeMillis();
        String said = m[0].connect("warri", now);
        assertTrue(said, said.startsWith("Asked Warri"));
        assertEquals(m[0].me, warriSaw.asked);
        assertTrue(said.contains(warriSaw.code)); // both pilots see the same code
        assertFalse(m[0].connections.has(m[1].me));
        assertFalse(m[1].connections.has(m[0].me));
        // the Network screen lists the request with the same code, until it is answered
        assertEquals(1, m[1].invites().size());
        assertEquals("Lagos", m[1].invites().get(0).name);
        assertEquals(warriSaw.code, m[1].invites().get(0).code);
        assertTrue(m[0].invites().isEmpty());
        assertTrue(m[1].accept(m[0].me, now).startsWith("Connected to Lagos"));
        assertTrue(m[1].invites().isEmpty());
        assertTrue(m[0].connections.has(m[1].me));
        assertTrue(m[1].connections.has(m[0].me));
        assertEquals("Warri", lagosSaw.connected);
        assertTrue(m[0].nearby(now).contains(", connected)"));
        assertTrue(m[0].status(now).contains(m[0].id()));
    }

    @Test
    public void declinedOrUnaskedConnectsNothing() throws Exception {
        Mesh[] m = pair();
        Seen warriSaw = new Seen();
        m[1].events = warriSaw;
        long now = System.currentTimeMillis();
        m[0].connect("warri", now);
        m[1].decline(m[0].me);
        assertFalse(m[1].connections.has(m[0].me));
        assertTrue(m[1].accept(m[0].me, now).contains("ended"));
        // Warri can't make itself connected to a phone that never asked
        assertFalse(m[0].connect("warri", now).isEmpty());
        Mesh[] fresh = pair();
        fresh[1].accept(fresh[0].me, now);
        assertFalse(fresh[0].connections.has(fresh[1].me));
    }

    @Test
    public void bothAskingConnects() throws Exception {
        Mesh[] m = pair();
        m[0].events = new Seen();
        m[1].events = new Seen();
        long now = System.currentTimeMillis();
        m[0].connect("warri", now);
        assertTrue(m[1].connect("lagos", now).startsWith("Connected to"));
        assertTrue(m[0].connections.has(m[1].me));
        assertTrue(m[1].connections.has(m[0].me));
    }

    @Test
    public void requestsToConnectEndAndCannotFloodThePhone() throws Exception {
        Mesh warri = new Mesh(MeshKeys.memory(), null, null);
        warri.name = "Warri";
        long now = System.currentTimeMillis();
        for (int i = 0; i < Mesh.MOST_INVITES + 5; i++) {
            Mesh stranger = new Mesh(MeshKeys.memory(), null, null);
            Air a = new Air();
            a.other = warri;
            stranger.link = a;
            Air back = new Air();
            back.other = stranger;
            warri.link = back;
            warri.hello(now);
            stranger.hello(now);
            stranger.connect(warri.me, now);
        }
        assertEquals(Mesh.MOST_INVITES, warri.invites().size());
        warri.tick(now + Mesh.LIFE_MS + 60_000);
        assertTrue(warri.invites().isEmpty()); // an unanswered request ends
    }

    @Test
    public void directoryForgetsTheLongGoneWhenFull() throws Exception {
        NodeDirectory d = new NodeDirectory();
        long now = 1_000_000L;
        Mesh first = new Mesh(MeshKeys.memory(), null, null);
        Packet p = new Packet(Packet.Kind.HELLO, 1, 0, first.keys().publicKey(), Packet.EVERYONE, "First", now, now + 1, "");
        d.heard(p, now);
        for (int i = 0; i < NodeDirectory.MOST_NODES; i++) {
            Packet q = new Packet(Packet.Kind.HELLO, 2, 0, MeshKeys.memory().publicKey(), Packet.EVERYONE, "", now, now + 1, "");
            d.heard(q, now + NodeDirectory.REACH_MS + 1);
        }
        assertNull(d.get(first.me));
        assertEquals(NodeDirectory.MOST_NODES, d.nearby(now + NodeDirectory.REACH_MS + 1).size());
    }

    private static void connect(Mesh[] m) {
        long now = System.currentTimeMillis();
        m[0].events = new Seen();
        m[1].events = new Seen();
        m[0].connect("warri", now);
        m[1].accept(m[0].me, now);
    }

    private static Mesh.Web web(final boolean online) {
        return new Mesh.Web() {
            @Override
            public boolean online() {
                return online;
            }

            @Override
            public String search(String q) {
                return "results for " + q + " §SH rm";
            }

            @Override
            public String get(String a) {
                return "page " + a;
            }
        };
    }

    @Test
    public void webGoesThroughAConnectedPeerOnly() throws Exception {
        Mesh[] m = pair();
        m[1].web = web(true);
        m[1].hello(System.currentTimeMillis()); // now says it has internet
        assertNull(m[0].throughPeer("search", "cement price", 2000)); // not connected
        connect(m);
        assertEquals("results for cement price SH rm", m[0].throughPeer("search", "cement price", 2000));
        assertEquals("page https://example.com/a", m[0].throughPeer("get", "https://example.com/a", 2000));
        // nothing on the helping phone's own network, and no plain http
        assertNull(m[0].throughPeer("get", "http://192.168.1.1/", 2000));
    }

    @Test
    public void knowledgeIsFetchedAndSharedBetweenConnectedIbikosOnly() throws Exception {
        Mesh[] m = pair();
        final List<String[]> warriKnows = new ArrayList<String[]>();
        warriKnows.add(new String[] {"When is cassava planted?", "At the start of the rains."});
        final List<String[]> lagosKept = new ArrayList<String[]>();
        m[1].knower = new Mesh.Knower() {
            @Override
            public List<String[]> find(String subject) {
                return warriKnows;
            }

            @Override
            public int learn(List<String[]> facts, String from) {
                return 0;
            }
        };
        m[0].knower = new Mesh.Knower() {
            @Override
            public List<String[]> find(String subject) {
                return new ArrayList<String[]>();
            }

            @Override
            public int learn(List<String[]> facts, String from) {
                lagosKept.addAll(facts);
                return facts.size();
            }
        };
        long now = System.currentTimeMillis();
        assertTrue(m[0].know(false, "warri", "cassava", now, null).contains("isn't connected"));
        connect(m);
        final String[] heard = new String[1];
        String said = m[0].know(false, "all", "cassava", now, new Mesh.Replies() {
            @Override
            public void answered(String ibiko, String text) {
                heard[0] = ibiko + ": " + text;
            }

            @Override
            public void none(String why) {
                heard[0] = why;
            }
        });
        assertTrue(said, said.startsWith("Asked Warri"));
        assertEquals(1, lagosKept.size());
        assertEquals("At the start of the rains.", lagosKept.get(0)[1]);
        assertTrue(heard[0], heard[0].startsWith("Warri: 1 fact, 1 new to me"));
        // shared unasked from a connected Ibiko is kept too
        lagosKept.clear();
        assertTrue(m[1].know(true, "lagos", "cassava", now, null).startsWith("Shared 1 fact"));
        assertEquals(1, lagosKept.size());
    }

    @Test
    public void connectionsSurviveARestart() throws Exception {
        java.io.File f = java.io.File.createTempFile("connected", ".tsv");
        byte[] key = MeshKeys.memory().publicKey();
        new Connections(f).add(key, "Warri", 5);
        Connections again = new Connections(f);
        assertTrue(again.has(Packet.nodeId(key)));
        assertEquals("Warri", again.all().get(0).name);
        f.delete();
    }
}
