package ai.ibiko.mesh;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The few parts of the Meshtastic radio protocol Ibiko needs to talk through an ESP32 LoRa board over Bluetooth: a
 * ToRadio asking for the board's config (which starts the FromRadio stream), a ToRadio carrying one broadcast packet on
 * the private-app port, and the payload of a FromRadio packet on that port. Hand-written protobuf, nothing else. Ibiko's
 * packets are bigger than one LoRa frame, so {@link Pieces} splits them and puts them back together. Pure Java.
 */
public final class Meshtastic {
    private Meshtastic() {
    }

    /** PortNum.PRIVATE_APP: what other apps leave alone. */
    static final int PORT = 256;
    static final long BROADCAST = 0xFFFFFFFFL;
    /** A Meshtastic data payload holds at most 233 bytes; a piece is its header plus up to this much. */
    static final int PIECE = 200;

    /** ToRadio { want_config_id = id }. */
    static byte[] wantConfig(int id) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        tag(o, 3, 0);
        varint(o, id & 0xFFFFFFFFL);
        return o.toByteArray();
    }

    /** ToRadio { packet = MeshPacket { to = broadcast, decoded = Data { portnum = PRIVATE_APP, payload }, hop_limit } }. */
    static byte[] send(byte[] payload, int id, int hops) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        tag(data, 1, 0);
        varint(data, PORT);
        tag(data, 2, 2);
        varint(data, payload.length);
        data.write(payload, 0, payload.length);
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        tag(packet, 2, 5);
        fixed32(packet, BROADCAST);
        tag(packet, 4, 2);
        varint(packet, data.size());
        packet.write(data.toByteArray(), 0, data.size());
        tag(packet, 6, 5);
        fixed32(packet, id & 0xFFFFFFFFL);
        tag(packet, 9, 0);
        varint(packet, Math.max(0, Math.min(7, hops)));
        ByteArrayOutputStream to = new ByteArrayOutputStream();
        tag(to, 1, 2);
        varint(to, packet.size());
        to.write(packet.toByteArray(), 0, packet.size());
        return to.toByteArray();
    }

    /** The payload of a FromRadio packet on Ibiko's port, or null for anything else (config, logs, other apps). */
    static byte[] received(byte[] fromRadio) {
        byte[] packet = field(fromRadio, 2);
        byte[] data = packet == null ? null : field(packet, 4);
        if (data == null) {
            return null;
        }
        long[] port = varintField(data, 1);
        return port != null && port[0] == PORT ? field(data, 2) : null;
    }

    private static void tag(ByteArrayOutputStream o, int field, int wire) {
        varint(o, ((long) field << 3) | wire);
    }

    private static void varint(ByteArrayOutputStream o, long v) {
        while ((v & ~0x7FL) != 0) {
            o.write((int) ((v & 0x7F) | 0x80));
            v >>>= 7;
        }
        o.write((int) v);
    }

    private static void fixed32(ByteArrayOutputStream o, long v) {
        for (int i = 0; i < 4; i++) {
            o.write((int) (v >>> (8 * i)) & 0xFF);
        }
    }

    /** The bytes of a length-delimited field, or null; malformed input gives null, never an exception. */
    static byte[] field(byte[] msg, int want) {
        Object[] f = find(msg, want, 2);
        return f == null ? null : (byte[]) f[0];
    }

    private static long[] varintField(byte[] msg, int want) {
        Object[] f = find(msg, want, 0);
        return f == null ? null : new long[] {(Long) f[0]};
    }

    private static Object[] find(byte[] m, int want, int wantWire) {
        int[] at = {0};
        while (at[0] < m.length) {
            long key = readVarint(m, at);
            if (key < 0) {
                return null;
            }
            int field = (int) (key >>> 3), wire = (int) (key & 7);
            Object value;
            switch (wire) {
                case 0:
                    long v = readVarint(m, at);
                    if (v < 0 && at[0] > m.length) {
                        return null;
                    }
                    value = v;
                    break;
                case 1:
                    at[0] += 8;
                    value = null;
                    break;
                case 2:
                    long len = readVarint(m, at);
                    if (len < 0 || len > m.length - at[0]) {
                        return null;
                    }
                    value = Arrays.copyOfRange(m, at[0], at[0] + (int) len);
                    at[0] += (int) len;
                    break;
                case 5:
                    at[0] += 4;
                    value = null;
                    break;
                default:
                    return null;
            }
            if (at[0] > m.length) {
                return null;
            }
            if (field == want && wire == wantWire) {
                return new Object[] {value};
            }
        }
        return null;
    }

    private static long readVarint(byte[] m, int[] at) {
        long v = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            if (at[0] >= m.length) {
                at[0] = m.length + 1;
                return -1;
            }
            int b = m[at[0]++] & 0xFF;
            v |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return v;
            }
        }
        return -1;
    }

    /** Splits Ibiko packets into LoRa-sized pieces ("IB", id, index, count, bytes) and rebuilds them on arrival. */
    public static final class Pieces {
        static final int MOST = 24;
        static final long KEEP_MS = 10 * 60_000L;
        private final Map<String, Object[]> building = new LinkedHashMap<String, Object[]>();

        static List<byte[]> split(byte[] wire, int id) {
            List<byte[]> out = new ArrayList<byte[]>();
            int count = (wire.length + PIECE - 1) / PIECE;
            if (count == 0 || count > MOST) {
                return out; // too big for the radio: it goes by Bluetooth or not at all
            }
            for (int i = 0; i < count; i++) {
                int from = i * PIECE, n = Math.min(PIECE, wire.length - from);
                byte[] p = new byte[6 + n];
                p[0] = 'I';
                p[1] = 'B';
                p[2] = (byte) (id >>> 8);
                p[3] = (byte) id;
                p[4] = (byte) i;
                p[5] = (byte) count;
                System.arraycopy(wire, from, p, 6, n);
                out.add(p);
            }
            return out;
        }

        /** The whole packet once its last piece came, else null. {@code from} keeps two radios' ids apart. */
        public synchronized byte[] add(String from, byte[] piece, long now) {
            for (Iterator<Object[]> it = building.values().iterator(); it.hasNext(); ) {
                if ((Long) it.next()[1] < now) {
                    it.remove();
                }
            }
            if (piece == null || piece.length < 7 || piece[0] != 'I' || piece[1] != 'B') {
                return null;
            }
            int id = ((piece[2] & 0xFF) << 8) | (piece[3] & 0xFF), i = piece[4] & 0xFF, count = piece[5] & 0xFF;
            if (count == 0 || count > MOST || i >= count) {
                return null;
            }
            String key = from + "/" + id + "/" + count;
            Object[] b = building.get(key);
            if (b == null) {
                if (building.size() >= 64) {
                    building.remove(building.keySet().iterator().next());
                }
                b = new Object[] {new byte[count][], now + KEEP_MS};
                building.put(key, b);
            }
            byte[][] parts = (byte[][]) b[0];
            parts[i] = Arrays.copyOfRange(piece, 6, piece.length);
            ByteArrayOutputStream whole = new ByteArrayOutputStream();
            for (byte[] p : parts) {
                if (p == null) {
                    return null;
                }
                whole.write(p, 0, p.length);
            }
            building.remove(key);
            return whole.toByteArray();
        }
    }
}
