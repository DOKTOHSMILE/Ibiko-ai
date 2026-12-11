package ai.ibiko.mesh;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * One message between Ibikos: who sent it (their public key), who it is for, what kind it is, how far it may travel,
 * and a body of words. Every packet is signed by its sender; the hop count is the one field a relay changes, so it is
 * left out of what is signed. Text bodies are written with {@link ai.ibiko.learn.Pack} when the pack reads back exactly,
 * else as UTF-8. Pure Java.
 */
public final class Packet {
    public static final int VERSION = 1;
    /** Anyone in reach. */
    public static final String EVERYONE = "*";
    /** How many radios a packet may cross. */
    public static final int MAX_HOPS = 6;
    /** The largest packet read: a body bigger than this is refused, never allocated. */
    static final int MOST_BYTES = 64 * 1024;

    public enum Kind {
        /** "I'm here": name, brain and what this Ibiko offers, in the body. */
        HELLO,
        /** A question for the recipient's brain. */
        ASK,
        /** The answer to an {@link #ASK}, with {@link #replyTo} its id. */
        ANSWER,
        /** "Connect with me": the pilot asked to connect to the recipient. */
        CONNECT,
        /** "Connected": the recipient's pilot agreed. */
        CONNECTED,
        /** For a connected Ibiko with internet: "search\n<question>" or "get\n<address>". */
        WEB,
        /** What the web gave, for a {@link #WEB}. */
        WEB_RESULT,
        /** "What do you know about": a subject, for a connected Ibiko. */
        KNOW,
        /** Confirmed facts, one "question\tanswer" a line: the reply to a {@link #KNOW}, or shared unasked. */
        KNOW_RESULT,
        /** "Lend me your internet": for a connected Ibiko with internet, over Wi-Fi Direct. */
        TUNNEL,
        /** The Wi-Fi Direct group to join: "name\npassphrase\naddress", or empty for no. */
        TUNNEL_READY,
        /** "Do you have these files?": one name a line, for connected Ibikos. */
        HAVE,
        /** The names asked about that this Ibiko can give. */
        HAS,
        /** For a connected Ibiko's own model: "system\u0001prompt". Words back, nothing run. */
        THINK,
        /** What that model wrote, for a {@link #THINK}. */
        THOUGHT,
        /** An alert from a pilot or a watching Ibiko, for every Ibiko in reach; shown only from connected ones. */
        ALERT,
        /** What a watching Ibiko reads (battery, heat, power), for its connected Ibikos. */
        REPORT,
        /** A sealed backup waits for the recipient on the sender's shelf: "name\tbytes". */
        BACKUP
    }

    public final Kind kind;
    public final long id;
    public final long replyTo;
    /** The sender's public key (X.509 encoded). */
    public final byte[] from;
    /** A node id ({@link #nodeId}) or {@link #EVERYONE}. */
    public final String to;
    /** The sender's name as its pilot set it ("Ibiko in Warri"). */
    public final String name;
    public final long created;
    /** When it stops being worth delivering, in milliseconds since 1970. */
    public final long expires;
    public final String body;
    public int hops;
    byte[] signature = new byte[0];

    public Packet(Kind kind, long id, long replyTo, byte[] from, String to, String name, long created, long expires, String body) {
        this.kind = kind;
        this.id = id;
        this.replyTo = replyTo;
        this.from = from == null ? new byte[0] : from.clone();
        this.to = to == null || to.isEmpty() ? EVERYONE : to;
        this.name = name == null ? "" : name;
        this.created = created;
        this.expires = expires;
        this.body = body == null ? "" : body;
    }

    /** The sender's node id: the first eight bytes of the SHA-256 of its key, in hex. */
    public String sender() {
        return nodeId(from);
    }

    public static String nodeId(byte[] publicKey) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(publicKey);
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                s.append(String.format(java.util.Locale.US, "%02x", h[i] & 0xff));
            }
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Signs the packet with this phone's key. */
    public Packet sign(MeshKeys.Signer keys) throws java.security.GeneralSecurityException {
        signature = keys.sign(signed());
        return this;
    }

    /** Whether the signature is the sender's own and covers these exact fields. */
    public boolean verified() {
        return signature.length > 0 && MeshKeys.verify(from, signed(), signature);
    }

    /** Everything but the hop count and the signature. */
    byte[] signed() {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeByte(VERSION);
            o.writeByte(kind.ordinal());
            o.writeLong(id);
            o.writeLong(replyTo);
            bytes(o, from);
            text(o, to);
            text(o, name);
            o.writeLong(created);
            o.writeLong(expires);
            bytes(o, body(body));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return b.toByteArray();
    }

    /** The packet as sent: the signed part, the hop count, then the signature. */
    public byte[] write() {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(b)) {
            bytes(o, signed());
            o.writeByte(hops);
            bytes(o, signature);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return b.toByteArray();
    }

    /** A packet read back, or an IOException for one that is damaged, too big or of a version this phone doesn't know. */
    public static Packet read(byte[] wire) throws IOException {
        if (wire == null || wire.length > MOST_BYTES) {
            throw new IOException("packet too big");
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(wire));
            byte[] signed = bytes(in);
            int hops = in.readUnsignedByte();
            byte[] signature = bytes(in);
            DataInputStream s = new DataInputStream(new ByteArrayInputStream(signed));
            int version = s.readUnsignedByte();
            if (version != VERSION) {
                throw new IOException("packet version " + version);
            }
            int k = s.readUnsignedByte();
            if (k >= Kind.values().length) {
                throw new IOException("packet kind " + k);
            }
            Packet p = new Packet(Kind.values()[k], s.readLong(), s.readLong(), bytes(s), text(s), text(s), s.readLong(),
                    s.readLong(), unbody(bytes(s)));
            p.hops = hops;
            p.signature = signature;
            return p;
        } catch (java.io.EOFException | IllegalArgumentException e) {
            throw new IOException("damaged packet", e);
        }
    }

    /** A text body: 'P' and a pack when it reads back exactly, else 'U' and UTF-8. */
    static byte[] body(String text) {
        try {
            byte[] p = ai.ibiko.learn.Pack.pack(text);
            if (p != null && text.equals(ai.ibiko.learn.Pack.unpack(p))) {
                byte[] out = new byte[p.length + 1];
                out[0] = 'P';
                System.arraycopy(p, 0, out, 1, p.length);
                return out;
            }
        } catch (IOException | RuntimeException ignored) {
            // no dictionary here, or a word it can't hold: plain words
        }
        byte[] u = text.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[u.length + 1];
        out[0] = 'U';
        System.arraycopy(u, 0, out, 1, u.length);
        return out;
    }

    static String unbody(byte[] b) throws IOException {
        if (b.length == 0) {
            return "";
        }
        byte[] rest = java.util.Arrays.copyOfRange(b, 1, b.length);
        if (b[0] == 'P') {
            return ai.ibiko.learn.Pack.unpack(rest);
        }
        if (b[0] == 'U') {
            return new String(rest, StandardCharsets.UTF_8);
        }
        throw new IOException("unknown body");
    }

    private static void bytes(DataOutputStream o, byte[] b) throws IOException {
        o.writeInt(b.length);
        o.write(b);
    }

    private static byte[] bytes(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > MOST_BYTES) {
            throw new IOException("field too big");
        }
        byte[] b = new byte[n];
        in.readFully(b);
        return b;
    }

    private static void text(DataOutputStream o, String s) throws IOException {
        bytes(o, s.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(DataInputStream in) throws IOException {
        return new String(bytes(in), StandardCharsets.UTF_8);
    }
}
