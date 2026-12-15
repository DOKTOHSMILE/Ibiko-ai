package ai.ibiko.mesh;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.Test;

/** Ibiko packets over a Meshtastic LoRa board: the protobuf frames, pieces rebuilt in any order, alerts and the map. */
public class LoraTest {
    /** What the board would hand back for a packet it heard: FromRadio { packet = the MeshPacket that was sent }. */
    private static byte[] heard(byte[] toRadio) {
        byte[] packet = Meshtastic.field(toRadio, 1);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(0x12);
        int n = packet.length;
        while (n >= 0x80) {
            o.write((n & 0x7F) | 0x80);
            n >>>= 7;
        }
        o.write(n);
        o.write(packet, 0, packet.length);
        return o.toByteArray();
    }

    @Test
    public void aPacketGoesOutInPiecesAndComesBackWhole() {
        byte[] wire = new byte[1234];
        new Random(7).nextBytes(wire);
        List<byte[]> pieces = Meshtastic.Pieces.split(wire, 4242);
        assertEquals(7, pieces.size());
        List<byte[]> frames = new ArrayList<byte[]>();
        for (byte[] p : pieces) {
            byte[] f = Meshtastic.send(p, 99, 3);
            assertTrue(f.length <= 240);
            frames.add(heard(f));
        }
        Collections.reverse(frames); // LoRa doesn't promise order
        Meshtastic.Pieces back = new Meshtastic.Pieces();
        byte[] whole = null;
        for (byte[] f : frames) {
            assertNull(whole);
            whole = back.add("board", Meshtastic.received(f), 0);
        }
        assertArrayEquals(wire, whole);
    }

    @Test
    public void otherFramesAndDamageAreIgnored() {
        assertNull(Meshtastic.received(Meshtastic.wantConfig(5))); // not a packet
        assertNull(Meshtastic.received(new byte[] {0x12, 0x7F, 1, 2})); // too short
        assertNull(Meshtastic.received(new byte[] {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF}));
        assertNull(new Meshtastic.Pieces().add("x", new byte[] {'X', 'Y', 0, 0, 0, 1, 9}, 0));
        assertTrue(Meshtastic.Pieces.split(new byte[30_000], 1).isEmpty()); // too big for the radio
        assertNotNull(new Meshtastic.Pieces().add("x", Meshtastic.Pieces.split(new byte[] {1, 2, 3}, 1).get(0), 0));
    }

    @Test
    public void watchingRaisesEachAlertOnce() {
        assertEquals("battery 80% charging, 31°C", Watch.reading(80, 31f, true));
        assertNull(Watch.alert(80, 31f, false, false, false));
        assertTrue(Watch.alert(12, 31f, false, false, false).startsWith("Battery low"));
        assertNull(Watch.alert(12, 31f, false, true, false));
        assertNull(Watch.alert(12, 31f, true, false, false)); // on the charger
        assertTrue(Watch.alert(70, 47f, false, false, false).startsWith("Running hot"));
    }

    private static final class Air implements Mesh.Link {
        final List<Mesh> others = new ArrayList<Mesh>();

        @Override
        public void send(byte[] wire) {
            for (Mesh m : others) {
                m.receive(wire, System.currentTimeMillis());
            }
        }

        @Override
        public int peers() {
            return others.size();
        }

        @Override
        public String state() {
            return "test radio";
        }
    }

    @Test
    public void alertsReachConnectedPilotsAndTheMapShowsHops() throws Exception {
        Mesh a = new Mesh(MeshKeys.memory(), null, null), b = new Mesh(MeshKeys.memory(), null, null),
                c = new Mesh(MeshKeys.memory(), null, null);
        a.name = "Sapele";
        b.name = "Relay";
        c.name = "Warri";
        Air ab = new Air(), ba = new Air(), cb = new Air();
        ab.others.add(b);
        ba.others.add(a);
        ba.others.add(c);
        cb.others.add(b);
        a.link = ab;
        b.link = ba;
        c.link = cb;
        final List<String> shown = new ArrayList<String>();
        c.events = new Mesh.Events() {
            @Override
            public void connectAsked(String id, String name, String code) {
            }

            @Override
            public void connected(String name) {
            }

            @Override
            public void learned(String name, int kept) {
            }

            @Override
            public void alert(String name, String text) {
                shown.add(name + ": " + text);
            }
        };
        long now = System.currentTimeMillis();
        a.hello(now);
        b.hello(now);
        c.hello(now);
        a.alert("Road to Warri flooded", now); // Warri isn't connected to Sapele: carried, not shown
        assertTrue(shown.isEmpty());
        c.report("battery 90%", now); // hellos stay one hop; this carries Warri's name to Sapele through the relay
        assertTrue(a.nearby(now), a.nearby(now).contains("Warri"));
        a.connect("Warri", now);
        c.accept(a.me, now);
        a.alert("§SH Bridge closed", now);
        assertEquals(1, shown.size());
        assertEquals("Sapele: SH Bridge closed", shown.get(0));
        a.report("battery 50%", now);
        String map = c.map(now);
        assertTrue(map, map.contains("Relay"));
        assertTrue(map, map.contains("2 hops away"));
        assertTrue(map, map.contains("Sapele (connected)"));
        assertTrue(map, map.contains("reports battery 50%"));
        assertTrue(map, map.contains("Bridge closed"));
    }
}
