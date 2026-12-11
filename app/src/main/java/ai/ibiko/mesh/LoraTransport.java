package ai.ibiko.mesh;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.ParcelUuid;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ibikos across town over LoRa: an ESP32 LoRa board running the Meshtastic firmware, paired with this phone over
 * Bluetooth, carries Ibiko's packets as broadcast data on the private-app port ({@link Meshtastic}). Each packet goes in
 * pieces of a LoRa frame and is rebuilt on the other side; the Ibiko packet inside is still signed, so a radio in the
 * middle can carry it but can't change it. LoRa is slow (a few hundred bytes a second at best), so big things (models,
 * files, the internet tunnel) stay on Bluetooth and Wi-Fi Direct; questions, answers, hellos and lessons fit.
 * Every Bluetooth call is caught: without the board, the rest of the network goes on.
 */
// Every Bluetooth call runs inside connect(), write() or drain(), which catch SecurityException (permission taken back)
@SuppressLint("MissingPermission")
public final class LoraTransport implements Mesh.Link {
    static final UUID SERVICE = UUID.fromString("6ba1b218-15a8-461f-9fa8-5dcae273eafd");
    static final UUID TO_RADIO = UUID.fromString("f75c76d2-129e-4dad-a1dd-7866124401e7");
    static final UUID FROM_RADIO = UUID.fromString("2c55e69e-4993-11ed-b878-0242ac120002");
    static final UUID FROM_NUM = UUID.fromString("ed9da18b-a800-4f66-a670-aa7547e34453");
    static final UUID NOTIFY = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final long WAIT_MS = 10_000;

    private final Context context;
    private final BleTransport.Inbox inbox;
    private final ExecutorService radio = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ibiko-lora");
        t.setDaemon(true);
        return t;
    });
    private final Meshtastic.Pieces pieces = new Meshtastic.Pieces();
    private final AtomicInteger number = new AtomicInteger((int) (System.nanoTime() & 0x7FFF));
    private volatile BluetoothGatt gatt;
    private volatile BluetoothGattCharacteristic toRadio, fromRadio;
    private volatile String board = "", problem = "not started";
    private volatile int heard;
    private volatile CountDownLatch step = new CountDownLatch(1);
    private volatile boolean ok;
    private volatile byte[] read;

    public LoraTransport(Context context, BleTransport.Inbox inbox) {
        this.context = context.getApplicationContext();
        this.inbox = inbox;
    }

    /** Looks for the paired board and connects to it, in the background. */
    public void start() {
        radio.execute(this::connect);
    }

    public void stop() {
        BluetoothGatt g = gatt;
        gatt = null;
        toRadio = null;
        if (g != null) {
            try {
                g.close();
            } catch (SecurityException ignored) {
                // permission taken back: Android closes it
            } catch (RuntimeException ignored) {
                // already gone
            }
        }
        problem = "stopped";
        radio.shutdownNow();
    }

    public boolean connected() {
        return gatt != null && toRadio != null;
    }

    @Override
    public int peers() {
        return connected() ? 1 : 0; // the board is the way out to every Ibiko it hears
    }

    @Override
    public String state() {
        return connected() ? "LoRa through " + board + ", " + heard + " packets heard" : "LoRa: " + problem;
    }

    @Override
    public void send(final byte[] wire) {
        if (!connected() || radio.isShutdown()) {
            return;
        }
        final int id = number.incrementAndGet() & 0xFFFF;
        try {
            radio.execute(() -> {
                for (byte[] piece : Meshtastic.Pieces.split(wire, id)) {
                    if (!write(Meshtastic.send(piece, number.incrementAndGet(), 3))) {
                        return;
                    }
                }
            });
        } catch (RuntimeException ignored) {
            // stopped
        }
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            ok = status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED;
            if (state == BluetoothProfile.STATE_DISCONNECTED && gatt == g) {
                toRadio = null;
                problem = "the board went out of reach";
            }
            step.countDown();
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            step.countDown();
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService s = g.getService(SERVICE);
            if (s != null) {
                toRadio = s.getCharacteristic(TO_RADIO);
                fromRadio = s.getCharacteristic(FROM_RADIO);
            }
            step.countDown();
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            ok = status == BluetoothGatt.GATT_SUCCESS;
            step.countDown();
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            step.countDown();
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int status) {
            read = status == BluetoothGatt.GATT_SUCCESS ? value : null;
            step.countDown();
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            if (FROM_NUM.equals(c.getUuid())) {
                try {
                    radio.execute(LoraTransport.this::drain); // the board has something: read it all
                } catch (RuntimeException ignored) {
                    // stopped
                }
            }
        }
    };

    private boolean await() {
        try {
            return step.await(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void connect() {
        BluetoothManager m = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter a = m == null ? null : m.getAdapter();
        if (a == null) {
            problem = "this phone has no Bluetooth";
            return;
        }
        try {
            BluetoothDevice d = find(a);
            if (d == null) {
                problem = "no Meshtastic LoRa board found; switch it on, pair it in Bluetooth settings, and try again";
                return;
            }
            board = d.getName() == null ? d.getAddress() : d.getName();
            step = new CountDownLatch(1);
            BluetoothGatt g = d.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
            if (g == null || !await() || !ok) {
                problem = "couldn't connect to " + board;
                close(g);
                return;
            }
            step = new CountDownLatch(1);
            if (g.requestMtu(512)) {
                await();
            }
            step = new CountDownLatch(1);
            if (!g.discoverServices() || !await() || toRadio == null || fromRadio == null) {
                problem = board + " isn't a Meshtastic board";
                close(g);
                return;
            }
            BluetoothGattService s = g.getService(SERVICE);
            BluetoothGattCharacteristic num = s.getCharacteristic(FROM_NUM);
            if (num != null && g.setCharacteristicNotification(num, true)) {
                BluetoothGattDescriptor cccd = num.getDescriptor(NOTIFY);
                if (cccd != null) {
                    step = new CountDownLatch(1);
                    g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    await();
                }
            }
            gatt = g;
            problem = "";
            write(Meshtastic.wantConfig(number.incrementAndGet()));
            drain();
        } catch (SecurityException e) {
            problem = "Bluetooth permission not given";
        } catch (RuntimeException e) {
            problem = "LoRa failed: " + e.getMessage();
        }
    }

    private static void close(BluetoothGatt g) {
        if (g != null) {
            try {
                g.close();
            } catch (SecurityException ignored) {
                // permission taken back: Android closes it
            } catch (RuntimeException ignored) {
                // gone
            }
        }
    }

    /** A paired board first, else one advertising the Meshtastic service within a few seconds. */
    private BluetoothDevice find(BluetoothAdapter a) {
        for (BluetoothDevice d : a.getBondedDevices()) {
            android.os.ParcelUuid[] ids = d.getUuids();
            String name = d.getName() == null ? "" : d.getName();
            boolean meshtastic = name.toLowerCase(java.util.Locale.ROOT).contains("meshtastic");
            if (ids != null) {
                for (android.os.ParcelUuid u : ids) {
                    meshtastic |= SERVICE.equals(u.getUuid());
                }
            }
            if (meshtastic) {
                return d;
            }
        }
        BluetoothLeScanner scanner = a.getBluetoothLeScanner();
        if (scanner == null) {
            return null;
        }
        final BluetoothDevice[] found = {null};
        final CountDownLatch seen = new CountDownLatch(1);
        ScanCallback cb = new ScanCallback() {
            @Override
            public void onScanResult(int type, ScanResult r) {
                found[0] = r.getDevice();
                seen.countDown();
            }
        };
        List<ScanFilter> f = new ArrayList<ScanFilter>();
        f.add(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build());
        scanner.startScan(f, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);
        try {
            seen.await(8, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            scanner.stopScan(cb);
        }
        return found[0];
    }

    private boolean write(byte[] toRadioMessage) {
        BluetoothGatt g = gatt;
        BluetoothGattCharacteristic c = toRadio;
        if (g == null || c == null) {
            return false;
        }
        try {
            step = new CountDownLatch(1);
            ok = false;
            int r = g.writeCharacteristic(c, toRadioMessage, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            return r == android.bluetooth.BluetoothStatusCodes.SUCCESS && await() && ok;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Reads FromRadio until it is empty, passing every whole Ibiko packet to the mesh. */
    private void drain() {
        for (int i = 0; i < 500; i++) {
            BluetoothGatt g = gatt;
            BluetoothGattCharacteristic c = fromRadio;
            if (g == null || c == null) {
                return;
            }
            try {
                step = new CountDownLatch(1);
                read = null;
                if (!g.readCharacteristic(c) || !await()) {
                    return;
                }
            } catch (RuntimeException e) {
                return;
            }
            byte[] got = read;
            if (got == null || got.length == 0) {
                return;
            }
            byte[] piece = Meshtastic.received(got);
            byte[] whole = piece == null ? null : pieces.add("lora", piece, System.currentTimeMillis());
            if (whole != null) {
                heard++;
                inbox.received(whole);
            }
        }
    }
}
