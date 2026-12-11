package ai.ibiko.mesh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The tunnel on this machine's loopback: only connected Ibikos, only https and mail ports, bytes passed unchanged. */
public class TunnelTest {
    private ServerSocket echo;
    private Tunnel.Server server;
    private MeshKeys.Signer friend, stranger;
    private String[] dialed = new String[1];
    private java.io.File shelfDir;

    @Before
    public void start() throws Exception {
        echo = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!echo.isClosed()) {
                try {
                    final Socket s = echo.accept();
                    new Thread(() -> {
                        try {
                            InputStream in = s.getInputStream();
                            OutputStream out = s.getOutputStream();
                            int b;
                            while ((b = in.read()) >= 0) {
                                out.write(b == '\n' ? b : Character.toUpperCase(b));
                                out.flush();
                            }
                        } catch (IOException ignored) {
                            // closed
                        }
                    }).start();
                } catch (IOException e) {
                    return;
                }
            }
        });
        t.setDaemon(true);
        t.start();
        friend = MeshKeys.memory();
        stranger = MeshKeys.memory();
        final String friendId = Packet.nodeId(friend.publicKey());
        shelfDir = java.nio.file.Files.createTempDirectory("shelf").toFile();
        java.nio.file.Files.write(new java.io.File(shelfDir, "model.gguf").toPath(), "0123456789abcdef".getBytes(StandardCharsets.US_ASCII));
        server = new Tunnel.Server(InetAddress.getByName("127.0.0.1"), 0, id -> id.equals(friendId), (host, port) -> {
            dialed[0] = host + ":" + port;
            Socket s = new Socket(java.net.Proxy.NO_PROXY);
            s.connect(new InetSocketAddress("127.0.0.1", echo.getLocalPort()));
            return s;
        }, name -> name.equals("model.gguf") ? new java.io.File(shelfDir, name) : null);
    }

    @After
    public void stop() throws IOException {
        server.close();
        echo.close();
    }

    private InetSocketAddress via() {
        return new InetSocketAddress("127.0.0.1", server.port());
    }

    private static String roundTrip(Socket s, String text) throws IOException {
        s.setSoTimeout(5000);
        s.getOutputStream().write((text + "\n").getBytes(StandardCharsets.UTF_8));
        s.getOutputStream().flush();
        StringBuilder b = new StringBuilder();
        int c;
        while ((c = s.getInputStream().read()) >= 0 && c != '\n') {
            b.append((char) c);
        }
        return b.toString();
    }

    @Test
    public void aConnectedIbikoGetsThrough() throws Exception {
        try (Socket s = Tunnel.open(via(), friend, "api.example.com", 443)) {
            assertEquals("HELLO THROUGH", roundTrip(s, "hello through"));
        }
        assertEquals("api.example.com:443", dialed[0]);
        assertEquals(1, server.served);
    }

    @Test
    public void strangersAndOtherPortsAreRefused() throws Exception {
        try {
            Tunnel.open(via(), stranger, "api.example.com", 443).close();
            fail("a phone that isn't connected got through");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("refused"));
        }
        for (int port : new int[] {80, 22, 8080}) {
            try {
                Tunnel.open(via(), friend, "api.example.com", port).close();
                fail("port " + port + " was opened");
            } catch (IOException expected) {
                // refused
            }
        }
    }

    @Test
    public void aBorrowedKeyCantSignForTheFriend() throws Exception {
        // the friend's public key with the stranger's signature
        MeshKeys.Signer forged = new MeshKeys.Signer() {
            @Override
            public byte[] publicKey() {
                return friend.publicKey();
            }

            @Override
            public byte[] sign(byte[] data) throws java.security.GeneralSecurityException {
                return stranger.sign(data);
            }
        };
        try {
            Tunnel.open(via(), forged, "api.example.com", 443).close();
            fail("a forged proof got through");
        } catch (IOException expected) {
            // refused
        }
    }

    @Test
    public void localProxyTurnsConnectIntoTheTunnel() throws Exception {
        Tunnel.LocalProxy proxy = new Tunnel.LocalProxy(this::via, friend);
        try (Socket s = new Socket("127.0.0.1", proxy.port())) {
            s.setSoTimeout(5000);
            s.getOutputStream().write("CONNECT api.example.com:443 HTTP/1.1\r\nHost: api.example.com:443\r\n\r\n"
                    .getBytes(StandardCharsets.US_ASCII));
            InputStream in = s.getInputStream();
            assertEquals("HTTP/1.1 200 Connection established", Tunnel.LocalProxy.line(in));
            assertEquals("", Tunnel.LocalProxy.line(in));
            assertEquals("THROUGH THE PROXY", roundTrip(s, "through the proxy"));
        }
        try (Socket s = new Socket("127.0.0.1", proxy.port())) {
            s.setSoTimeout(5000);
            s.getOutputStream().write("GET http://example.com/ HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            assertTrue(Tunnel.LocalProxy.line(s.getInputStream()).startsWith("HTTP/1.1 405"));
        } finally {
            proxy.close();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[7];
        int n;
        while ((n = in.read(buf)) >= 0) {
            b.write(buf, 0, n);
        }
        in.close();
        return b.toString("US-ASCII");
    }

    @Test
    public void filesComeWholeOrFromAnOffset() throws Exception {
        assertEquals("0123456789abcdef", readAll(Tunnel.file(via(), friend, "model.gguf", 0)));
        assertEquals("abcdef", readAll(Tunnel.file(via(), friend, "model.gguf", 10)));
        assertEquals("", readAll(Tunnel.file(via(), friend, "model.gguf", 16)));
    }

    @Test
    public void filesAreGivenToConnectedIbikosOnlyAndOnlyFromTheShelf() throws Exception {
        for (String[] bad : new String[][] {{"stranger", "model.gguf"}, {"friend", "other.gguf"}, {"friend", "../model.gguf"},
                {"friend", ".hidden"}}) {
            try {
                Tunnel.file(via(), bad[0].equals("friend") ? friend : stranger, bad[1], 0).close();
                fail(bad[0] + " got " + bad[1]);
            } catch (IOException expected) {
                // refused
            }
        }
        try {
            Tunnel.file(via(), friend, "model.gguf", 17).close();
            fail("read past the end");
        } catch (IOException expected) {
            // refused
        }
    }

    @Test
    public void onlyPublicAddressesAreReached() throws Exception {
        for (String a : new String[] {"127.0.0.1", "10.0.0.1", "192.168.49.1", "172.16.0.5", "169.254.1.1", "100.64.0.1",
                "0.0.0.0", "::1", "fd00::1", "fe80::1"}) {
            assertFalse(a, Tunnel.isPublic(InetAddress.getByName(a)));
        }
        assertTrue(Tunnel.isPublic(InetAddress.getByName("1.1.1.1")));
        assertTrue(Tunnel.isPublic(InetAddress.getByName("2606:4700::1111")));
    }

    @Test
    public void meshAsksTheConnectedPeerForATunnel() throws Exception {
        Mesh lagos = new Mesh(MeshKeys.memory(), null, null);
        Mesh warri = new Mesh(MeshKeys.memory(), null, null);
        lagos.name = "Lagos";
        warri.name = "Warri";
        class Air implements Mesh.Link {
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
        Air a = new Air(), b = new Air();
        a.other = warri;
        b.other = lagos;
        lagos.link = a;
        warri.link = b;
        warri.web = new Mesh.Web() {
            @Override
            public boolean online() {
                return true;
            }

            @Override
            public String search(String q) {
                return "";
            }

            @Override
            public String get(String u) {
                return "";
            }
        };
        final String[] joined = new String[1];
        final int[] offered = new int[1];
        warri.tunnels = new Mesh.Tunnels() {
            @Override
            public String offer() {
                offered[0]++;
                return "DIRECT-ib-abc\nsecret\n192.168.49.1";
            }

            @Override
            public void ready(String body, String from, String id, boolean forFiles) {
            }
        };
        lagos.tunnels = new Mesh.Tunnels() {
            @Override
            public String offer() {
                return null;
            }

            @Override
            public void ready(String body, String from, String id, boolean forFiles) {
                joined[0] = from + "|" + body + "|" + forFiles;
            }
        };
        long now = System.currentTimeMillis();
        warri.hello(now);
        lagos.hello(now);
        assertFalse(lagos.askTunnel(now)); // not connected: no lending
        lagos.events = null;
        lagos.connect("warri", now);
        warri.accept(lagos.me, now);
        assertTrue(lagos.askTunnel(now));
        assertEquals(1, offered[0]);
        assertEquals("Warri|DIRECT-ib-abc\nsecret\n192.168.49.1|false", joined[0]);
        // files from a phone with no internet: still lent, for files only
        warri.web = null;
        assertTrue(lagos.askTunnel(warri.me, true, now));
        assertEquals("Warri|DIRECT-ib-abc\nsecret\n192.168.49.1|true", joined[0]);
        // and who has what
        warri.shelf = name -> name.equals("qwen.gguf") ? new java.io.File("qwen.gguf") : null;
        java.util.Map<String, java.util.List<String>> who = lagos.whoHas(java.util.Arrays.asList("qwen.gguf", "llama.gguf"), 1000);
        assertEquals(java.util.Collections.singletonList(warri.me), who.get("qwen.gguf"));
        assertTrue(who.get("llama.gguf").isEmpty());
    }
}
