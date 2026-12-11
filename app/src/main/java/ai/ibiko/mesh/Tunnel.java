package ai.ibiko.mesh;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Internet through another Ibiko, byte for byte. The phone with internet runs a {@link Server} on its Wi-Fi Direct
 * address; the phone without opens a {@link #open} connection to it, proves with its signing key that it is a connected
 * Ibiko, names a host and port, and from then on the bytes pass straight through. The app lays its own TLS over that
 * connection, so the helping phone relays encrypted bytes only: it sees which server is reached, never what is said,
 * and the pilot's API keys never leave the phone. Pure Java.
 */
public final class Tunnel {
    private Tunnel() {
    }

    public static final int PORT = 47110;
    /** The only ports reached: https and mail over TLS. */
    static final int[] PORTS = {443, 993};
    static final byte OK = 0, REFUSED = 1, UNREACHABLE = 2;
    static final String PROOF = "ibiko-tunnel 1";
    /** Connections open at once through one helping phone. */
    static final int MOST_OPEN = 24;
    /** A connection silent this long is closed. */
    static final int IDLE_MS = 180_000;

    /** Requests for a file, not a host, start with this. */
    static final String FILE = "file:";

    /** The files this phone gives connected Ibikos (models): a checked, whole file by name, or null. */
    public interface Shelf {
        java.io.File find(String name);

        /** The file for this Ibiko: some (a backup) are given only to the one they were meant for. */
        default java.io.File find(String name, String askerId) {
            return find(name);
        }
    }

    /** Reaches a host on the helping phone's own internet. */
    public interface Dialer {
        Socket dial(String host, int port) throws IOException;
    }

    /** The real internet, public addresses only: nothing on the helping phone's own network is reached. */
    public static final Dialer INTERNET = (host, port) -> {
        IOException last = new IOException("no address for " + host);
        for (InetAddress a : InetAddress.getAllByName(host)) {
            if (!isPublic(a)) {
                last = new IOException(host + " isn't on the public internet");
                continue;
            }
            Socket s = new Socket(java.net.Proxy.NO_PROXY);
            try {
                s.connect(new InetSocketAddress(a, port), 10_000);
                return s;
            } catch (IOException e) {
                s.close();
                last = e;
            }
        }
        throw last;
    };

    static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return false;
        }
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int x = b[0] & 0xff, y = b[1] & 0xff;
            return !(x == 0 || x == 100 && y >= 64 && y < 128 || x == 192 && y == 0 && (b[2] & 0xff) == 0 || x >= 224
                    || x == 198 && (y == 18 || y == 19));
        }
        return (b[0] & 0xfe) != 0xfc; // IPv6 unique local (fc00::/7)
    }

    static boolean allowedPort(int port) {
        for (int p : PORTS) {
            if (p == port) {
                return true;
            }
        }
        return false;
    }

    static byte[] proof(byte[] nonce, String host, int port) {
        return (PROOF + "\n" + java.util.Base64.getEncoder().encodeToString(nonce) + "\n" + host.toLowerCase(java.util.Locale.ROOT)
                + "\n" + port).getBytes(StandardCharsets.UTF_8);
    }

    /** A connection to {@code host:port} through the helping phone at {@code via}, or an IOException saying why not. */
    public static Socket open(InetSocketAddress via, MeshKeys.Signer keys, String host, int port) throws IOException {
        Socket s = new Socket(java.net.Proxy.NO_PROXY);
        try {
            s.connect(via, 8_000);
            s.setSoTimeout(20_000);
            DataInputStream in = new DataInputStream(s.getInputStream());
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            byte[] nonce = new byte[32];
            in.readFully(nonce);
            byte[] key = keys.publicKey();
            byte[] sig;
            try {
                sig = keys.sign(proof(nonce, host, port));
            } catch (java.security.GeneralSecurityException e) {
                throw new IOException("this phone's key couldn't sign", e);
            }
            out.writeShort(key.length);
            out.write(key);
            out.writeShort(sig.length);
            out.write(sig);
            out.writeUTF(host);
            out.writeShort(port);
            out.flush();
            int answer = in.read();
            if (answer != OK) {
                throw new IOException(answer == REFUSED ? "the other Ibiko refused: not connected, or a port it doesn't open"
                        : "the other Ibiko couldn't reach " + host);
            }
            s.setSoTimeout(0);
            return s;
        } catch (IOException | RuntimeException e) {
            s.close();
            throw e instanceof IOException ? (IOException) e : new IOException(e);
        }
    }

    /**
     * A file from the phone at {@code via}, from byte {@code from}: the stream of the rest, closed with its connection.
     * The receiver checks the whole file's SHA-256 before using it, so the giving phone is trusted for nothing.
     */
    public static InputStream file(InetSocketAddress via, MeshKeys.Signer keys, String name, long from) throws IOException {
        Socket s = new Socket(java.net.Proxy.NO_PROXY);
        try {
            s.connect(via, 8_000);
            s.setSoTimeout(30_000);
            DataInputStream in = new DataInputStream(s.getInputStream());
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            byte[] nonce = new byte[32];
            in.readFully(nonce);
            byte[] key = keys.publicKey();
            byte[] sig;
            try {
                sig = keys.sign(proof(nonce, FILE + name, 0));
            } catch (java.security.GeneralSecurityException e) {
                throw new IOException("this phone's key couldn't sign", e);
            }
            out.writeShort(key.length);
            out.write(key);
            out.writeShort(sig.length);
            out.write(sig);
            out.writeUTF(FILE + name);
            out.writeShort(0);
            out.writeLong(from);
            out.flush();
            int answer = in.read();
            if (answer != OK) {
                throw new IOException(answer == REFUSED ? "the other Ibiko refused: not connected" : "the other Ibiko doesn't have " + name);
            }
            in.readLong(); // the bytes still to come
            final Socket open = s;
            return new java.io.FilterInputStream(in) {
                @Override
                public void close() throws IOException {
                    super.close();
                    open.close();
                }
            };
        } catch (IOException | RuntimeException e) {
            s.close();
            throw e instanceof IOException ? (IOException) e : new IOException(e);
        }
    }

    /** Copies bytes one way until either side ends, then closes both. */
    static void pipe(final Socket from, final Socket to, String name) {
        Thread t = new Thread(() -> {
            byte[] buf = new byte[16 * 1024];
            try {
                InputStream in = from.getInputStream();
                OutputStream out = to.getOutputStream();
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                    out.flush();
                }
            } catch (IOException ignored) {
                // one side closed or went silent
            } finally {
                closeQuietly(from);
                closeQuietly(to);
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    static void closeQuietly(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
            // already closed
        }
    }

    /** On the phone with internet: lets connected Ibikos reach https and mail servers through it. */
    public static final class Server {
        private final ServerSocket socket;
        private final java.util.function.Predicate<String> connected;
        private final Dialer dialer;
        private final Shelf shelf;
        private final java.util.concurrent.atomic.AtomicInteger open = new java.util.concurrent.atomic.AtomicInteger();
        private final java.security.SecureRandom random = new java.security.SecureRandom();
        private volatile boolean running = true;
        /** Connections passed through, for the status line. */
        public volatile int served;

        /** Listens on {@code at} (the Wi-Fi Direct address); {@code connected} says whether a node id may use it. */
        public Server(InetAddress at, int port, java.util.function.Predicate<String> connected, Dialer dialer) throws IOException {
            this(at, port, connected, dialer, null);
        }

        public Server(InetAddress at, int port, java.util.function.Predicate<String> connected, Dialer dialer, Shelf shelf)
                throws IOException {
            this.socket = new ServerSocket(port, 16, at);
            this.connected = connected;
            this.dialer = dialer;
            this.shelf = shelf;
            Thread t = new Thread(this::accept, "ibiko-tunnel-server");
            t.setDaemon(true);
            t.start();
        }

        public int port() {
            return socket.getLocalPort();
        }

        public void close() {
            running = false;
            try {
                socket.close();
            } catch (IOException ignored) {
                // already closed
            }
        }

        public boolean running() {
            return running && !socket.isClosed();
        }

        private void accept() {
            while (running) {
                final Socket c;
                try {
                    c = socket.accept();
                } catch (IOException e) {
                    if (!running) {
                        return;
                    }
                    continue;
                }
                if (open.incrementAndGet() > MOST_OPEN) {
                    open.decrementAndGet();
                    closeQuietly(c);
                    continue;
                }
                Thread t = new Thread(() -> serve(c), "ibiko-tunnel-in");
                t.setDaemon(true);
                t.start();
            }
        }

        private void serve(Socket c) {
            boolean piping = false;
            try {
                c.setSoTimeout(20_000);
                DataInputStream in = new DataInputStream(c.getInputStream());
                DataOutputStream out = new DataOutputStream(c.getOutputStream());
                byte[] nonce = new byte[32];
                random.nextBytes(nonce);
                out.write(nonce);
                out.flush();
                int kl = in.readUnsignedShort();
                if (kl > 512) {
                    return;
                }
                byte[] key = new byte[kl];
                in.readFully(key);
                int sl = in.readUnsignedShort();
                if (sl > 512) {
                    return;
                }
                byte[] sig = new byte[sl];
                in.readFully(sig);
                String host = in.readUTF();
                int port = in.readUnsignedShort();
                if (host.startsWith(FILE)) {
                    long from = in.readLong();
                    String name = host.substring(FILE.length());
                    boolean ok = name.matches("[A-Za-z0-9._-]{1,120}") && !name.startsWith(".") && port == 0
                            && connected.test(Packet.nodeId(key)) && MeshKeys.verify(key, proof(nonce, host, port), sig);
                    java.io.File f = ok && shelf != null ? shelf.find(name, Packet.nodeId(key)) : null;
                    if (!ok || f == null || !f.isFile() || from < 0 || from > f.length()) {
                        out.write(ok ? UNREACHABLE : REFUSED);
                        out.flush();
                        return;
                    }
                    out.write(OK);
                    out.writeLong(f.length() - from);
                    c.setSoTimeout(IDLE_MS);
                    try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "r")) {
                        r.seek(from);
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = r.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                    }
                    out.flush();
                    served++;
                    return;
                }
                if (host.length() > 253 || !host.matches("[A-Za-z0-9.-]+") || !allowedPort(port)
                        || !connected.test(Packet.nodeId(key)) || !MeshKeys.verify(key, proof(nonce, host, port), sig)) {
                    out.write(REFUSED);
                    out.flush();
                    return;
                }
                Socket far;
                try {
                    far = dialer.dial(host, port);
                } catch (IOException e) {
                    out.write(UNREACHABLE);
                    out.flush();
                    return;
                }
                out.write(OK);
                out.flush();
                c.setSoTimeout(IDLE_MS);
                far.setSoTimeout(IDLE_MS);
                served++;
                piping = true;
                pipe(far, c, "ibiko-tunnel-down");
                pipeAndCount(c, far);
            } catch (IOException ignored) {
                // a client that went away or sent nonsense
            } finally {
                if (!piping) {
                    closeQuietly(c);
                    open.decrementAndGet();
                }
            }
        }

        /** The up direction on this thread; the count drops when it ends. */
        private void pipeAndCount(Socket from, Socket to) {
            byte[] buf = new byte[16 * 1024];
            try {
                InputStream in = from.getInputStream();
                OutputStream out = to.getOutputStream();
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                    out.flush();
                }
            } catch (IOException ignored) {
                // closed
            } finally {
                closeQuietly(from);
                closeQuietly(to);
                open.decrementAndGet();
            }
        }
    }

    /**
     * On the phone without internet: an HTTP CONNECT proxy on this phone's loopback that the app's https connections are
     * pointed at ({@link MeshTunnel}); each CONNECT becomes a {@link #open} through the helping phone.
     */
    public static final class LocalProxy {
        private final ServerSocket socket;
        private final java.util.function.Supplier<InetSocketAddress> via;
        private final MeshKeys.Signer keys;
        private volatile boolean running = true;

        public LocalProxy(java.util.function.Supplier<InetSocketAddress> via, MeshKeys.Signer keys) throws IOException {
            this.socket = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"));
            this.via = via;
            this.keys = keys;
            Thread t = new Thread(this::accept, "ibiko-tunnel-proxy");
            t.setDaemon(true);
            t.start();
        }

        public int port() {
            return socket.getLocalPort();
        }

        public void close() {
            running = false;
            try {
                socket.close();
            } catch (IOException ignored) {
                // already closed
            }
        }

        private void accept() {
            while (running) {
                final Socket c;
                try {
                    c = socket.accept();
                } catch (IOException e) {
                    if (!running) {
                        return;
                    }
                    continue;
                }
                Thread t = new Thread(() -> serve(c), "ibiko-tunnel-local");
                t.setDaemon(true);
                t.start();
            }
        }

        private void serve(Socket c) {
            try {
                c.setSoTimeout(20_000);
                InputStream in = c.getInputStream();
                String first = line(in);
                String h;
                do {
                    h = line(in);
                } while (h != null && !h.isEmpty());
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("CONNECT ([A-Za-z0-9.-]+):(\\d{1,5}) HTTP/1\\.[01]")
                        .matcher(first == null ? "" : first);
                OutputStream out = c.getOutputStream();
                if (!m.matches()) {
                    out.write("HTTP/1.1 405 Method Not Allowed\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                    closeQuietly(c);
                    return;
                }
                InetSocketAddress v = via.get();
                Socket far;
                try {
                    if (v == null) {
                        throw new IOException("no helping Ibiko");
                    }
                    far = open(v, keys, m.group(1), Integer.parseInt(m.group(2)));
                } catch (IOException e) {
                    out.write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                    closeQuietly(c);
                    return;
                }
                out.write("HTTP/1.1 200 Connection established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                out.flush();
                c.setSoTimeout(0);
                pipe(far, c, "ibiko-tunnel-local-down");
                pipe(c, far, "ibiko-tunnel-local-up");
            } catch (IOException e) {
                closeQuietly(c);
            }
        }

        /** One header line (CRLF or LF), or null at the end; at most 8 KB. */
        static String line(InputStream in) throws IOException {
            StringBuilder s = new StringBuilder();
            int b;
            while ((b = in.read()) >= 0) {
                if (b == '\n') {
                    int n = s.length();
                    return n > 0 && s.charAt(n - 1) == '\r' ? s.substring(0, n - 1) : s.toString();
                }
                if (s.length() > 8192) {
                    throw new IOException("header too long");
                }
                s.append((char) b);
            }
            return s.length() == 0 ? null : s.toString();
        }
    }
}
