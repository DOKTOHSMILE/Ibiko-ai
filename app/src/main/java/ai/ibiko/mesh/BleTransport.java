package ai.ibiko.mesh;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.ParcelUuid;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Ibikos over Bluetooth Low Energy. Every Ibiko advertises the network's service and keeps a GATT server with one
 * writable inbox; it scans for the others, and sends a packet by connecting to each one in reach and writing the packet
 * into its inbox in pieces. A piece starts with a flags byte (first, last) and a 4-byte message number.
 * Every call that Bluetooth may refuse (permission taken back, radio off) is caught: the network goes quiet, the app
 * goes on.
 */
public final class BleTransport implements Mesh.Link {
    public static final UUID SERVICE = UUID.fromString("6b1b0001-1b1c-4b1e-9b1a-1b1c0a1b0c01");
    static final UUID INBOX = UUID.fromString("6b1b0002-1b1c-4b1e-9b1a-1b1c0a1b0c01");
    static final int FIRST = 1, LAST = 2;
    /** Header bytes in every piece. */
    static final int HEAD = 5;
    /** The MTU asked for; the piece size follows the one granted. */
    static final int MTU = 247;
    /** How long a device counts as in reach after the scan last saw it. */
    static final long SEEN_MS = 60_000;
    /** The most Ibikos one packet is written to directly. */
    static final int MOST_PEERS = 7;

    public interface Inbox {
        void received(byte[] wire);
    }

    private final Context context;
    private final Inbox inbox;
    private final Map<String, Long> seen = Collections.synchronizedMap(new HashMap<String, Long>());
    private final Map<String, ByteArrayOutputStream> parts = new HashMap<String, ByteArrayOutputStream>();
    private final java.util.concurrent.ExecutorService sender = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ibiko-mesh-send");
        t.setDaemon(true);
        return t;
    });
    private final java.util.concurrent.atomic.AtomicInteger number = new java.util.concurrent.atomic.AtomicInteger();
    private BluetoothGattServer server;
    private BluetoothLeAdvertiser advertiser;
    private BluetoothLeScanner scanner;
    private volatile String problem = "";
    private volatile boolean running;

    public BleTransport(Context context, Inbox inbox) {
        this.context = context.getApplicationContext();
        this.inbox = inbox;
    }

    private BluetoothAdapter adapter() {
        BluetoothManager m = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        return m == null ? null : m.getAdapter();
    }

    /** Starts the inbox, the advertising and the scan; false (with {@link #state} saying why) when it can't. */
    public synchronized boolean start() {
        BluetoothAdapter a = adapter();
        if (a == null) {
            problem = "this phone has no Bluetooth";
            return false;
        }
        try {
            if (!a.isEnabled()) {
                problem = "Bluetooth is off";
                return false;
            }
            BluetoothManager m = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
            server = m.openGattServer(context, serverCallback);
            if (server == null) {
                problem = "Bluetooth refused the inbox";
                return false;
            }
            BluetoothGattService s = new BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
            s.addCharacteristic(new BluetoothGattCharacteristic(INBOX,
                    BluetoothGattCharacteristic.PROPERTY_WRITE, BluetoothGattCharacteristic.PERMISSION_WRITE));
            server.addService(s);
            advertiser = a.getBluetoothLeAdvertiser();
            if (advertiser != null) {
                advertiser.startAdvertising(new AdvertiseSettings.Builder()
                                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                                .setConnectable(true).build(),
                        new AdvertiseData.Builder().addServiceUuid(new ParcelUuid(SERVICE)).build(), advertised);
            }
            scanner = a.getBluetoothLeScanner();
            if (scanner != null) {
                List<ScanFilter> f = new ArrayList<ScanFilter>();
                f.add(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build());
                scanner.startScan(f, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build(), scan);
            }
            running = true;
            problem = "";
            return true;
        } catch (SecurityException e) {
            problem = "Bluetooth permission not given";
            stop();
            return false;
        } catch (RuntimeException e) {
            problem = "Bluetooth failed: " + e.getMessage();
            stop();
            return false;
        }
    }

    public synchronized void stop() {
        running = false;
        try {
            if (scanner != null) {
                scanner.stopScan(scan);
            }
            if (advertiser != null) {
                advertiser.stopAdvertising(advertised);
            }
            if (server != null) {
                server.close();
            }
        } catch (SecurityException | IllegalStateException ignored) {
            // the radio went off or the permission was taken back: nothing left to stop
        }
        scanner = null;
        advertiser = null;
        server = null;
        seen.clear();
    }

    @Override
    public int peers() {
        return reach().size();
    }

    @Override
    public String state() {
        if (!running) {
            return problem.isEmpty() ? "off" : "off (" + problem + ")";
        }
        int n = peers();
        return "on, " + n + (n == 1 ? " Ibiko" : " Ibikos") + " in range";
    }

    private List<String> reach() {
        long now = System.currentTimeMillis();
        List<String> out = new ArrayList<String>();
        synchronized (seen) {
            for (Map.Entry<String, Long> e : seen.entrySet()) {
                if (now - e.getValue() <= SEEN_MS) {
                    out.add(e.getKey());
                }
            }
        }
        return out.size() > MOST_PEERS ? out.subList(0, MOST_PEERS) : out;
    }

    @Override
    public void send(final byte[] wire) {
        if (!running) {
            return;
        }
        final List<String> to = reach();
        sender.execute(() -> {
            for (String address : to) {
                write(address, wire);
            }
        });
    }

    /** Pieces of a packet, each at most {@code size} bytes with its header. */
    static List<byte[]> pieces(byte[] wire, int size, int message) {
        int room = Math.max(1, size - HEAD);
        List<byte[]> out = new ArrayList<byte[]>();
        for (int at = 0; at < wire.length || out.isEmpty(); at += room) {
            int n = Math.min(room, wire.length - at);
            byte[] p = new byte[HEAD + n];
            p[0] = (byte) ((at == 0 ? FIRST : 0) | (at + n >= wire.length ? LAST : 0));
            p[1] = (byte) (message >>> 24);
            p[2] = (byte) (message >>> 16);
            p[3] = (byte) (message >>> 8);
            p[4] = (byte) message;
            System.arraycopy(wire, at, p, HEAD, n);
            out.add(p);
        }
        return out;
    }

    /** One piece from a device; the whole packet once its last piece is in, else null. */
    static byte[] join(Map<String, ByteArrayOutputStream> parts, String from, byte[] piece) {
        if (piece == null || piece.length < HEAD) {
            return null;
        }
        String key = from + "/" + (((piece[1] & 0xff) << 24) | ((piece[2] & 0xff) << 16) | ((piece[3] & 0xff) << 8) | (piece[4] & 0xff));
        ByteArrayOutputStream b = parts.get(key);
        if ((piece[0] & FIRST) != 0) {
            if (parts.size() > 64) {
                parts.clear(); // packets whose last piece never came
            }
            b = new ByteArrayOutputStream();
            parts.put(key, b);
        }
        if (b == null) {
            return null; // the first piece was missed: the rest can't make a packet
        }
        b.write(piece, HEAD, piece.length - HEAD);
        if (b.size() > Packet.MOST_BYTES) {
            parts.remove(key);
            return null;
        }
        if ((piece[0] & LAST) != 0) {
            parts.remove(key);
            return b.toByteArray();
        }
        return null;
    }

    /** Connects to one Ibiko, writes the packet into its inbox and disconnects; on the sender thread. */
    private void write(String address, byte[] wire) {
        BluetoothAdapter a = adapter();
        if (a == null) {
            return;
        }
        final CountDownLatch[] step = {new CountDownLatch(1)};
        final int[] mtu = {23};
        final boolean[] ok = {false};
        final BluetoothGattCharacteristic[] box = {null};
        BluetoothGattCallback cb = new BluetoothGattCallback() {
            @Override
            public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
                ok[0] = status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED;
                step[0].countDown();
            }

            @Override
            public void onMtuChanged(BluetoothGatt g, int m, int status) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    mtu[0] = m;
                }
                step[0].countDown();
            }

            @Override
            public void onServicesDiscovered(BluetoothGatt g, int status) {
                BluetoothGattService s = g.getService(SERVICE);
                box[0] = s == null ? null : s.getCharacteristic(INBOX);
                step[0].countDown();
            }

            @Override
            public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
                ok[0] = status == BluetoothGatt.GATT_SUCCESS;
                step[0].countDown();
            }
        };
        BluetoothGatt g = null;
        try {
            BluetoothDevice d = a.getRemoteDevice(address);
            g = d.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE);
            if (g == null || !await(step) || !ok[0]) {
                return;
            }
            step[0] = new CountDownLatch(1);
            if (g.requestMtu(MTU)) {
                await(step);
            }
            step[0] = new CountDownLatch(1);
            if (!g.discoverServices() || !await(step) || box[0] == null) {
                return;
            }
            for (byte[] piece : pieces(wire, mtu[0] - 3, number.incrementAndGet())) {
                step[0] = new CountDownLatch(1);
                ok[0] = false;
                int r = g.writeCharacteristic(box[0], piece, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                if (r != android.bluetooth.BluetoothStatusCodes.SUCCESS || !await(step) || !ok[0]) {
                    return;
                }
            }
        } catch (SecurityException | IllegalArgumentException e) {
            problem = e instanceof SecurityException ? "Bluetooth permission not given" : problem;
        } finally {
            if (g != null) {
                try {
                    g.disconnect();
                    g.close();
                } catch (SecurityException ignored) {
                    // the permission went while sending: the connection closes with the radio
                }
            }
        }
    }

    private static boolean await(CountDownLatch[] step) {
        try {
            return step[0].await(8, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private final AdvertiseCallback advertised = new AdvertiseCallback() {
        @Override
        public void onStartFailure(int errorCode) {
            problem = "advertising failed (" + errorCode + ")";
        }
    };

    private final ScanCallback scan = new ScanCallback() {
        @Override
        public void onScanResult(int type, ScanResult r) {
            if (r != null && r.getDevice() != null) {
                seen.put(r.getDevice().getAddress(), System.currentTimeMillis());
            }
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult r : results) {
                onScanResult(0, r);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            problem = "scanning failed (" + errorCode + ")";
        }
    };

    private final BluetoothGattServerCallback serverCallback = new BluetoothGattServerCallback() {
        @Override
        public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId, BluetoothGattCharacteristic c,
                boolean prepared, boolean responseNeeded, int offset, byte[] value) {
            BluetoothGattServer s = server;
            boolean ours = INBOX.equals(c.getUuid()) && !prepared && offset == 0;
            try {
                if (responseNeeded && s != null) {
                    s.sendResponse(device, requestId, ours ? BluetoothGatt.GATT_SUCCESS : BluetoothGatt.GATT_FAILURE, 0, null);
                }
            } catch (SecurityException ignored) {
                // the permission went: the piece is still read
            }
            if (!ours) {
                return;
            }
            seen.put(device.getAddress(), System.currentTimeMillis()); // whoever writes to us is in reach
            byte[] whole;
            synchronized (parts) {
                whole = join(parts, device.getAddress(), value);
            }
            if (whole != null) {
                inbox.received(whole);
            }
        }
    };
}
