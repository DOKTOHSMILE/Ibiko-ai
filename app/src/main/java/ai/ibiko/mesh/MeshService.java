package ai.ibiko.mesh;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Keeps the Ibiko network running while the screen is off: a foreground service ({@code connectedDevice}) that holds
 * the Bluetooth link, says hello every half minute and sends what waited for a hop. Stopped from its notification.
 */
public final class MeshService extends Service {
    static final String CHANNEL = "ibiko_mesh";
    static final int NOTE = 4471;
    static final String ACTION_STOP = "ai.ibiko.mesh.STOP";
    /** Whether the pilot left the network on: it starts again with the app. */
    public static final String PREF_ON = "mesh_on";
    /** The name other Ibikos see. */
    public static final String PREF_NAME = "mesh_name";
    static final long TICK_MS = 10_000, HELLO_MS = 30_000;

    /** The Bluetooth permissions the network needs, asked for before it starts. */
    public static final String[] PERMISSIONS = {android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.BLUETOOTH_ADVERTISE, android.Manifest.permission.BLUETOOTH_CONNECT};

    private static volatile Mesh mesh;
    private static volatile BleTransport ble;
    /** Fills in the brain that answers other Ibikos; the app sets it. */
    public static volatile Mesh.Answerer answerer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastHello;

    /** The network on this phone, made the first time; null when this phone can't make a signing key. */
    public static synchronized Mesh mesh(Context c) {
        if (mesh == null) {
            try {
                Context app = c.getApplicationContext();
                java.io.File dir = new java.io.File(app.getFilesDir(), "mesh");
                java.util.concurrent.ExecutorService work = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(r, "ibiko-mesh-answer");
                    t.setDaemon(true);
                    return t;
                });
                Mesh m = new Mesh(MeshKeys.keystore(), new Outbox(new java.io.File(dir, "outbox.bin")), work);
                m.name = app.getSharedPreferences("ibiko", MODE_PRIVATE).getString(PREF_NAME, "");
                mesh = m;
            } catch (java.security.GeneralSecurityException | java.io.IOException | RuntimeException e) {
                return null;
            }
        }
        Mesh m = mesh;
        m.answerer = answerer;
        return m;
    }

    public static boolean allowed(Context c) {
        for (String p : PERMISSIONS) {
            if (c.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    public static boolean running() {
        BleTransport b = ble;
        return b != null && mesh != null && mesh.link == b;
    }

    /** Starts the network (the permissions must already be given). */
    public static void start(Context c) {
        c.getSharedPreferences("ibiko", MODE_PRIVATE).edit().putBoolean(PREF_ON, true).apply();
        try {
            c.startForegroundService(new Intent(c, MeshService.class));
        } catch (RuntimeException ignored) {
            // not allowed from the background now: it starts with the app next time
        }
    }

    /** Starts it with the app when the pilot left it on and the permissions are still there. */
    public static void resume(Context c) {
        if (c.getSharedPreferences("ibiko", MODE_PRIVATE).getBoolean(PREF_ON, false) && allowed(c) && !running()) {
            start(c);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            getSharedPreferences("ibiko", MODE_PRIVATE).edit().putBoolean(PREF_ON, false).apply();
            shutDown();
            return START_NOT_STICKY;
        }
        final Mesh m = mesh(this);
        if (m == null || !allowed(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        channel();
        try {
            startForeground(NOTE, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } catch (RuntimeException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ble == null) {
            final Handler h = handler;
            ble = new BleTransport(this, wire -> h.post(() -> m.receive(wire, System.currentTimeMillis())));
        }
        m.link = ble;
        if (ble.start()) {
            m.hello(System.currentTimeMillis());
            lastHello = System.currentTimeMillis();
        }
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, TICK_MS);
        return START_STICKY;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Mesh m = mesh;
            if (m == null) {
                return;
            }
            m.answerer = answerer;
            long now = System.currentTimeMillis();
            if (now - lastHello >= HELLO_MS) {
                lastHello = now;
                m.hello(now);
            }
            m.tick(now);
            handler.postDelayed(this, TICK_MS);
        }
    };

    private void shutDown() {
        handler.removeCallbacks(tick);
        BleTransport b = ble;
        if (b != null) {
            b.stop();
        }
        Mesh m = mesh;
        if (m != null) {
            m.link = null;
        }
        ble = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        BleTransport b = ble;
        if (b != null) {
            b.stop();
        }
        Mesh m = mesh;
        if (m != null) {
            m.link = null;
        }
        ble = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void channel() {
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Ibiko network", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Shown while this Ibiko talks with other Ibikos over Bluetooth");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(ch);
        }
    }

    private Notification note() {
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, MeshService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(ai.ibiko.R.drawable.ic_launcher_monochrome)
                .setContentTitle("Ibiko network on")
                .setContentText("Other Ibikos nearby can ask this one questions")
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Turn off", stop).build())
                .build();
    }
}
