package ai.ibiko.mesh;

import android.content.Context;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pGroup;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Looper;

import java.net.InetSocketAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Internet through a connected Ibiko over Wi-Fi Direct. Asked over Bluetooth, the phone with internet starts a Wi-Fi
 * Direct group and a {@link Tunnel.Server} on it, and sends back the group's name, passphrase and address; this phone
 * joins the group, runs a {@link Tunnel.LocalProxy} and points the app's https connections at it while it has no
 * internet of its own ({@link Selector}). Everything that opens an https URL (API brains, web search, GitHub, sync,
 * downloads) and Gmail's mail connection then pass through, with this phone's TLS end to end.
 */
public final class MeshTunnel implements Mesh.Tunnels {
    /** Asked again after this long when a helping phone didn't answer. */
    static final long RETRY_MS = 120_000;
    /** The helping phone's group closes after this long unused. */
    static final long IDLE_MS = 15 * 60_000;

    private static volatile MeshTunnel it;
    /** Told when the route through another Ibiko comes or goes (the app rechecks "online"). */
    public static volatile Runnable changed;

    private final Context app;
    private final Mesh mesh;
    private final WifiP2pManager p2p;
    private final WifiP2pManager.Channel channel;
    // the helping side
    private Tunnel.Server server;
    private String offered;
    private volatile long lastUse;
    private int lastServed;
    // the side without internet
    private volatile InetSocketAddress via;
    private volatile Tunnel.LocalProxy proxy;
    private volatile String helper = "";
    /** The group joined belongs to this Ibiko (node id). */
    private volatile String helperId = "";
    /** True when the app's https goes through the group (no internet here); false for a group joined only for files. */
    private volatile boolean routing;
    private volatile long lastFile;
    private volatile long asked;
    private volatile boolean joining;

    private MeshTunnel(Context app, Mesh mesh) {
        this.app = app;
        this.mesh = mesh;
        this.p2p = (WifiP2pManager) app.getSystemService(Context.WIFI_P2P_SERVICE);
        this.channel = p2p == null ? null : p2p.initialize(app, Looper.getMainLooper(), null);
    }

    /** Made once with the network; installs the proxy choice and the "online through a peer" reading. */
    static synchronized MeshTunnel attach(Context c, Mesh mesh) {
        if (it == null) {
            it = new MeshTunnel(c.getApplicationContext(), mesh);
            java.net.ProxySelector base = java.net.ProxySelector.getDefault();
            if (!(base instanceof Selector)) {
                java.net.ProxySelector.setDefault(new Selector(base));
            }
            ai.ibiko.net.Connectivity.throughPeer = MeshTunnel::active;
        }
        mesh.tunnels = it;
        return it;
    }

    /** Whether this phone reaches the internet through another Ibiko now. */
    public static boolean active() {
        MeshTunnel t = it;
        return t != null && t.via != null && t.proxy != null && t.routing;
    }

    /** Which Ibiko the internet comes through, or "". */
    public static String helper() {
        MeshTunnel t = it;
        return t == null || !active() ? "" : t.helper;
    }

    /** A connection through the helping Ibiko (for mail, which doesn't open URLs); null when there's no route. */
    public static java.net.Socket socket(String host, int port) throws java.io.IOException {
        MeshTunnel t = it;
        InetSocketAddress v = t == null ? null : t.via;
        if (v == null) {
            return null;
        }
        return Tunnel.open(v, t.mesh.keys(), host, port);
    }

    /**
     * A file from a connected Ibiko, from byte {@code from}: joins its Wi-Fi Direct group first when needed (leaving
     * another group). Blocks for up to a minute: never on the screen's thread.
     */
    public static java.io.InputStream file(String peerId, String name, long from) throws java.io.IOException {
        MeshTunnel t = it;
        if (t == null) {
            throw new java.io.IOException("the Ibiko network isn't on");
        }
        return t.fileFrom(peerId, name, from);
    }

    private java.io.InputStream fileFrom(String peerId, String name, long from) throws java.io.IOException {
        lastFile = System.currentTimeMillis();
        if (via == null || !peerId.equals(helperId)) {
            if (via != null) {
                leave(); // one Wi-Fi Direct group at a time
            }
            long now = System.currentTimeMillis();
            if (!mesh.askTunnel(peerId, true, now)) {
                throw new java.io.IOException("that Ibiko isn't connected");
            }
            try {
                for (int i = 0; i < 120 && (via == null || !peerId.equals(helperId)); i++) {
                    Thread.sleep(500);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new java.io.IOException("stopped");
            }
        }
        InetSocketAddress v = via;
        if (v == null || !peerId.equals(helperId)) {
            throw new java.io.IOException("the other Ibiko's Wi-Fi Direct group couldn't be joined");
        }
        lastFile = System.currentTimeMillis();
        final java.io.InputStream in = Tunnel.file(v, mesh.keys(), name, from);
        return new java.io.FilterInputStream(in) {
            @Override
            public int read(byte[] b, int off, int len) throws java.io.IOException {
                lastFile = System.currentTimeMillis();
                return super.read(b, off, len);
            }
        };
    }

    /** The app's https goes through the local proxy while the route is up; everything else as before. */
    static final class Selector extends java.net.ProxySelector {
        private final java.net.ProxySelector base;

        Selector(java.net.ProxySelector base) {
            this.base = base;
        }

        @Override
        public java.util.List<java.net.Proxy> select(java.net.URI uri) {
            MeshTunnel t = it;
            Tunnel.LocalProxy p = t == null ? null : t.proxy;
            if (uri != null && "https".equalsIgnoreCase(uri.getScheme()) && p != null && t.via != null && t.routing) {
                return java.util.Collections.singletonList(new java.net.Proxy(java.net.Proxy.Type.HTTP,
                        new InetSocketAddress("127.0.0.1", p.port())));
            }
            return base != null ? base.select(uri) : java.util.Collections.singletonList(java.net.Proxy.NO_PROXY);
        }

        @Override
        public void connectFailed(java.net.URI uri, java.net.SocketAddress sa, java.io.IOException e) {
            if (base != null) {
                base.connectFailed(uri, sa, e);
            }
        }
    }

    /** Every few seconds from the service: asks for a route when offline, drops it once back online. */
    void tick(long now, boolean online) {
        if (via != null && !routing && !joining && now - lastFile > 120_000) {
            leave(); // a group joined for a file, and the file is done
        } else if (online) {
            if (routing) {
                leave();
            }
        } else if (via == null && !joining && now - asked > RETRY_MS && mesh.internetPeer(now) != null) {
            asked = now;
            mesh.askTunnel(now);
        }
        Tunnel.Server s = server;
        if (s != null) {
            if (s.served != lastServed) {
                lastServed = s.served;
                lastUse = now;
            }
            if (now - lastUse > IDLE_MS) {
                closeGroup();
            }
        }
    }

    // ---- the helping side ------------------------------------------------------------------------------------------

    /** Starts (or reuses) the group and the server; "name\npassphrase\naddress", or null. Blocks: not on the screen. */
    @Override
    public synchronized String offer() {
        lastUse = System.currentTimeMillis();
        if (server != null && server.running() && offered != null) {
            return offered;
        }
        if (p2p == null || channel == null) {
            return null;
        }
        try {
            WifiP2pGroup g = group();
            if (g == null || !g.isGroupOwner()) {
                if (g != null) {
                    remove(); // a group this phone joins elsewhere: replaced by its own
                }
                String name = "DIRECT-ib-" + Long.toHexString(new java.security.SecureRandom().nextLong()).substring(0, 6);
                String pass = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(random(15));
                final CountDownLatch made = new CountDownLatch(1);
                final boolean[] ok = {false};
                p2p.createGroup(channel, new WifiP2pConfig.Builder().setNetworkName(name).setPassphrase(pass)
                        .enablePersistentMode(false).build(), new WifiP2pManager.ActionListener() {
                    @Override
                    public void onSuccess() {
                        ok[0] = true;
                        made.countDown();
                    }

                    @Override
                    public void onFailure(int reason) {
                        made.countDown();
                    }
                });
                if (!made.await(10, TimeUnit.SECONDS) || !ok[0]) {
                    return null;
                }
                for (int i = 0; i < 20 && (g == null || !g.isGroupOwner()); i++) {
                    Thread.sleep(500);
                    g = group();
                }
                if (g == null || !g.isGroupOwner()) {
                    return null;
                }
            }
            WifiP2pInfo info = info();
            if (info == null || info.groupOwnerAddress == null) {
                return null;
            }
            if (server != null) {
                server.close();
            }
            server = new Tunnel.Server(info.groupOwnerAddress, Tunnel.PORT, id -> mesh.connections.has(id), Tunnel.INTERNET,
                    name -> {
                        Tunnel.Shelf s = mesh.shelf;
                        return s == null ? null : s.find(name);
                    });
            offered = g.getNetworkName() + "\n" + g.getPassphrase() + "\n" + info.groupOwnerAddress.getHostAddress();
            return offered;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (java.io.IOException | SecurityException | IllegalArgumentException e) {
            return null; // no Wi-Fi permission, Wi-Fi off, or the port taken
        }
    }

    private static byte[] random(int n) {
        byte[] b = new byte[n];
        new java.security.SecureRandom().nextBytes(b);
        return b;
    }

    private synchronized void closeGroup() {
        if (server != null) {
            server.close();
            server = null;
        }
        offered = null;
        remove();
    }

    // ---- the side without internet ---------------------------------------------------------------------------------

    /** The helping Ibiko's group: joined on a thread of its own, then the proxy starts. */
    @Override
    public void ready(final String body, final String from, final String id, final boolean forFiles) {
        final String[] f = body == null ? new String[0] : body.split("\n");
        if (f.length < 3 || joining || via != null || p2p == null || channel == null) {
            return;
        }
        joining = true;
        Thread t = new Thread(() -> {
            try {
                join(f[0], f[1], f[2], from, id, forFiles);
            } finally {
                joining = false;
            }
        }, "ibiko-tunnel-join");
        t.setDaemon(true);
        t.start();
    }

    private void join(String name, String pass, String address, String from, String id, boolean forFiles) {
        try {
            final CountDownLatch done = new CountDownLatch(1);
            final boolean[] ok = {false};
            p2p.connect(channel, new WifiP2pConfig.Builder().setNetworkName(name).setPassphrase(pass)
                    .enablePersistentMode(false).build(), new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                    ok[0] = true;
                    done.countDown();
                }

                @Override
                public void onFailure(int reason) {
                    done.countDown();
                }
            });
            if (!done.await(10, TimeUnit.SECONDS) || !ok[0]) {
                return;
            }
            java.net.InetAddress owner = null;
            for (int i = 0; i < 40 && owner == null; i++) {
                Thread.sleep(500);
                WifiP2pInfo info = info();
                if (info != null && info.groupFormed && !info.isGroupOwner && info.groupOwnerAddress != null) {
                    owner = info.groupOwnerAddress;
                }
            }
            if (owner == null || !owner.getHostAddress().equals(address)) {
                remove();
                return;
            }
            InetSocketAddress v = new InetSocketAddress(owner, Tunnel.PORT);
            helper = from;
            helperId = id;
            lastFile = System.currentTimeMillis();
            if (forFiles) {
                routing = false;
                via = v;
                return; // only files: the app's own internet (if any) is left as it is
            }
            Tunnel.LocalProxy p = new Tunnel.LocalProxy(() -> via, mesh.keys());
            routing = true;
            via = v;
            proxy = p;
            Runnable r = changed;
            if (r != null) {
                r.run();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.io.IOException | SecurityException | IllegalArgumentException e) {
            remove();
        }
    }

    /** Back on this phone's own internet (or the network stopped): the route and the group go. */
    void leave() {
        Tunnel.LocalProxy p = proxy;
        boolean was = via != null && routing;
        via = null;
        proxy = null;
        routing = false;
        helper = "";
        helperId = "";
        if (p != null) {
            p.close();
        }
        remove();
        Runnable r = changed;
        if (was && r != null) {
            r.run();
        }
    }

    /** Everything stops with the network. */
    void stop() {
        leave();
        closeGroup();
    }

    // ---- Wi-Fi Direct, waited for -------------------------------------------------------------------------------

    private WifiP2pGroup group() throws InterruptedException {
        final CountDownLatch done = new CountDownLatch(1);
        final WifiP2pGroup[] g = {null};
        p2p.requestGroupInfo(channel, group -> {
            g[0] = group;
            done.countDown();
        });
        done.await(5, TimeUnit.SECONDS);
        return g[0];
    }

    private WifiP2pInfo info() throws InterruptedException {
        final CountDownLatch done = new CountDownLatch(1);
        final WifiP2pInfo[] in = {null};
        p2p.requestConnectionInfo(channel, info -> {
            in[0] = info;
            done.countDown();
        });
        done.await(5, TimeUnit.SECONDS);
        return in[0];
    }

    private void remove() {
        if (p2p == null || channel == null) {
            return;
        }
        try {
            p2p.removeGroup(channel, null);
        } catch (SecurityException ignored) {
            // the permission went: the group ends with Wi-Fi
        }
    }
}
