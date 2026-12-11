package ai.ibiko.mesh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** A sealed backup goes only to the Ibiko it was made for, for an hour, and only connected Ibikos can offer one. */
public class BackupOffersTest {
    @Test
    public void onlyTheChosenIbikoGetsItAndOnlyForAnHour() throws Exception {
        BackupOffers o = new BackupOffers();
        File dir = Files.createTempDirectory("bk").toFile();
        String name = BackupOffers.newName();
        assertTrue(BackupOffers.NAME.matcher(name).matches());
        File f = new File(dir, name);
        Files.write(f.toPath(), "sealed".getBytes(StandardCharsets.US_ASCII));
        o.keep(f, "phone2", 1000);
        assertEquals(f, o.find(name, "phone2", 2000));
        assertNull(o.find(name, "someone", 2000));
        assertNull(o.find(name, "phone2", 1000 + BackupOffers.KEEP_MS + 1));
        File g = new File(dir, BackupOffers.newName());
        Files.write(g.toPath(), "newer".getBytes(StandardCharsets.US_ASCII));
        o.keep(g, "phone2", 3000); // a newer backup for the same phone drops the older
        assertFalse(f.exists());
        o.expire(3000 + BackupOffers.KEEP_MS + 1);
        assertFalse(g.exists());
    }

    @Test
    public void theTunnelServesTheBackupOnlyToItsIbiko() throws Exception {
        MeshKeys.Signer mine = MeshKeys.memory(), other = MeshKeys.memory();
        final String mineId = Packet.nodeId(mine.publicKey());
        final BackupOffers offers = new BackupOffers();
        File dir = Files.createTempDirectory("bk").toFile();
        final String name = BackupOffers.newName();
        File f = new File(dir, name);
        Files.write(f.toPath(), "sealed backup bytes".getBytes(StandardCharsets.US_ASCII));
        offers.keep(f, mineId, System.currentTimeMillis());
        Tunnel.Server server = new Tunnel.Server(InetAddress.getByName("127.0.0.1"), 0, id -> true,
                (host, port) -> { throw new IOException("no internet here"); }, new Tunnel.Shelf() {
                    @Override
                    public File find(String n) {
                        return null;
                    }

                    @Override
                    public File find(String n, String asker) {
                        return offers.find(n, asker, System.currentTimeMillis());
                    }
                });
        try {
            InetSocketAddress via = new InetSocketAddress("127.0.0.1", server.port());
            try (InputStream in = Tunnel.file(via, mine, name, 0)) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[64];
                int n;
                while ((n = in.read(buf)) > 0) {
                    b.write(buf, 0, n);
                }
                assertEquals("sealed backup bytes", b.toString("US-ASCII"));
            }
            try {
                Tunnel.file(via, other, name, 0).close();
                fail("another connected Ibiko got the backup");
            } catch (IOException expected) {
                // refused
            }
        } finally {
            server.close();
        }
    }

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

    @Test
    public void onlyAConnectedIbikoCanOfferOne() throws Exception {
        Mesh a = new Mesh(MeshKeys.memory(), null, null), b = new Mesh(MeshKeys.memory(), null, null);
        a.name = "Phone 1";
        b.name = "Phone 2";
        Air ab = new Air(), ba = new Air();
        ab.other = b;
        ba.other = a;
        a.link = ab;
        b.link = ba;
        final List<String> offered = new ArrayList<String>();
        b.events = new Mesh.Events() {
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
            public void backupOffered(String id, String name, String file, long bytes) {
                offered.add(name + " " + file + " " + bytes);
            }
        };
        long now = System.currentTimeMillis();
        a.hello(now);
        b.hello(now);
        String file = BackupOffers.newName();
        assertFalse(a.offerBackup(b.me, file, 42, now));
        a.connect("Phone 2", now);
        b.accept(a.me, now);
        assertEquals(1, a.connectedInReach(now).size());
        assertTrue(a.offerBackup(b.me, file, 42, now));
        assertEquals(1, offered.size());
        assertEquals("Phone 1 " + file + " 42", offered.get(0));
        assertNotNull(file);
    }
}
