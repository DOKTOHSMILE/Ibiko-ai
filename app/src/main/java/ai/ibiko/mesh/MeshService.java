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
    static final String ACTION_ACCEPT = "ai.ibiko.mesh.ACCEPT", ACTION_DECLINE = "ai.ibiko.mesh.DECLINE";
    static final String EXTRA_ID = "id";
    /** Whether the pilot left the network on: it starts again with the app. */
    public static final String PREF_ON = "mesh_on";
    /** The name other Ibikos see. */
    public static final String PREF_NAME = "mesh_name";
    /** A Meshtastic LoRa board carries the network across town too. */
    public static final String PREF_LORA = "mesh_lora";
    /** This Ibiko reports its battery and heat to connected Ibikos, and raises alerts. */
    public static final String PREF_WATCH = "mesh_watch";
    static final long REPORT_MS = 15 * 60_000L;
    private static volatile LoraTransport lora;
    private long lastReport;
    private boolean lowSaid, hotSaid;
    static final long TICK_MS = 10_000, HELLO_MS = 30_000;

    /** The Bluetooth permissions the network needs, asked for before it starts. */
    public static final String[] PERMISSIONS = {android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.BLUETOOTH_ADVERTISE, android.Manifest.permission.BLUETOOTH_CONNECT,
            android.Manifest.permission.NEARBY_WIFI_DEVICES};

    private static volatile Mesh mesh;
    private static volatile BleTransport ble;
    /** Fills in the brain that answers other Ibikos; the app sets it. */
    public static volatile Mesh.Answerer answerer;
    /** This phone's own internet, offered to connected Ibikos; the app sets it. */
    public static volatile Mesh.Web web;
    /** This phone's own model thinking for connected Ibikos; the app sets it. */
    public static volatile Mesh.Thinker thinker;
    /** What this Ibiko offers in its hello ("brain: Qwen3 1.7B"); the app sets it. */
    public static volatile java.util.function.Supplier<String> offers = () -> "";

    /** This phone's confirmed knowledge; the app sets it. */
    public static volatile Mesh.Knower knower;

    /** The network if it was made this run, else null (never makes it: for callers off the screen). */
    public static Mesh current() {
        return mesh;
    }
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
                m.connections = new Connections(new java.io.File(dir, "connected.tsv"));
                m.sightings = new Sightings(new java.io.File(dir, "sightings.tsv"));
                m.events = events(app);
                final java.io.File models = new java.io.File(app.getFilesDir(), "models");
                m.shelf = shelf(models);
                mesh = m;
                MeshTunnel.attach(app, m);
            } catch (java.security.GeneralSecurityException | java.io.IOException | RuntimeException e) {
                return null;
            }
        }
        Mesh m = mesh;
        m.answerer = answerer;
        m.web = web;
        m.knower = knower;
        m.thinker = thinker;
        return m;
    }

    /** The models this phone gives connected Ibikos: only catalogue models, whole (their size checked). */
    static Tunnel.Shelf shelf(final java.io.File models) {
        return new Tunnel.Shelf() {
            @Override
            public java.io.File find(String name) {
                ai.ibiko.llm.ModelSpec spec = ai.ibiko.llm.ModelSpec.byFile(name);
                if (spec == null || !spec.file.equals(name)) {
                    return null;
                }
                java.io.File f = new java.io.File(models, spec.file);
                return f.isFile() && f.length() == spec.bytes ? f : null;
            }

            @Override
            public java.io.File find(String name, String askerId) {
                return BackupOffers.NAME.matcher(name).matches()
                        ? BackupOffers.shared.find(name, askerId, System.currentTimeMillis()) : find(name);
            }
        };
    }

    /**
     * Seals this phone's data (no models: they come from nearby Ibikos) with the pilot's password, keeps it for an hour
     * for one connected Ibiko, and tells that Ibiko. Blocks while sealing: never on the screen's thread.
     */
    public static String sendBackup(Context c, String toId, String toName, String password, ai.ibiko.backup.Backup.Progress p)
            throws Exception {
        Mesh m = mesh;
        if (m == null || !running()) {
            return "The Ibiko network is off. Turn it on first.";
        }
        java.io.File dir = new java.io.File(c.getCacheDir(), "mesh-backups");
        dir.mkdirs();
        java.io.File f = new java.io.File(dir, BackupOffers.newName());
        String what;
        try (java.io.OutputStream o = new java.io.FileOutputStream(f)) {
            what = ai.ibiko.backup.Backup.write(c, o, password, p, false);
        } catch (Exception e) {
            f.delete();
            throw e;
        }
        long now = System.currentTimeMillis();
        BackupOffers.shared.keep(f, toId, now);
        if (!m.offerBackup(toId, f.getName(), f.length(), now)) {
            BackupOffers.shared.drop(f.getName());
            return toName + " isn't connected to this Ibiko.";
        }
        return "Sealed " + what + " for " + toName + ". On " + toName + ", open Settings \u203A Data \u203A Receive a backup"
                + " within the hour, and enter the same password. Models aren't included: get them from nearby Ibikos.";
    }

    /** Connected Ibikos in reach, for choosing where a backup goes. */
    public static java.util.List<NodeDirectory.Node> connectedInReach() {
        Mesh m = mesh;
        return m == null || !running() ? new java.util.ArrayList<NodeDirectory.Node>()
                : m.connectedInReach(System.currentTimeMillis());
    }

    /** Fetches the waiting backup over Wi-Fi Direct and restores it. Blocks: never on the screen's thread. */
    public static String receiveBackup(Context c, BackupOffers.Offer o, String password, ai.ibiko.backup.Backup.Progress p)
            throws Exception {
        if (mesh == null || !running()) {
            return "The Ibiko network is off. Turn it on first.";
        }
        p.say("Joining " + o.from + " over Wi-Fi Direct\u2026");
        String out;
        try (java.io.InputStream in = MeshTunnel.file(o.fromId, o.file, 0)) {
            out = ai.ibiko.backup.Backup.read(c, in, password, p);
        }
        BackupOffers.shared.received();
        return out;
    }

    /** Connections and shared knowledge reach the pilot as notifications, whatever screen is open. */
    private static Mesh.Events events(final Context app) {
        return new Mesh.Events() {
            @Override
            public void connectAsked(String id, String name, String code) {
                Intent accept = new Intent(app, MeshService.class).setAction(ACTION_ACCEPT).putExtra(EXTRA_ID, id);
                Intent decline = new Intent(app, MeshService.class).setAction(ACTION_DECLINE).putExtra(EXTRA_ID, id);
                int n = id.hashCode();
                tell(app, n, name + " asks to connect", "Code " + code + ". Accept only if " + name
                        + "'s phone shows the same code. Connected Ibikos share knowledge and internet.",
                        new Notification.Action.Builder(null, "Accept", PendingIntent.getService(app, n, accept,
                                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build(),
                        new Notification.Action.Builder(null, "Decline", PendingIntent.getService(app, n + 1, decline,
                                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
            }

            @Override
            public void connected(String name) {
                tell(app, name.hashCode(), "Connected to " + name, "The two Ibikos can now share knowledge and internet.");
            }

            @Override
            public void learned(String name, int kept) {
                tell(app, ("k" + name).hashCode(), name + " shared knowledge", kept == 0 ? "Nothing new to this Ibiko."
                        : kept + " new " + (kept == 1 ? "fact" : "facts") + ", kept as unconfirmed until you confirm them.");
            }

            @Override
            public void backupOffered(String id, String name, String file, long bytes) {
                BackupOffers.shared.offered(id, name, file, bytes, System.currentTimeMillis());
                tell(app, ("b" + id).hashCode(), name + " sent you a backup", "Open Settings \u203A Data \u203A Receive a backup"
                        + " within the hour and enter its password. It replaces this phone's chats, settings and keys.");
            }

            @Override
            public void alert(String name, String text) {
                tell(app, ("a" + name + text).hashCode(), "Alert from " + name, text);
            }
        };
    }

    private static void tell(Context c, int id, String title, String text, Notification.Action... actions) {
        try {
            channel(c);
            Notification.Builder b = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(ai.ibiko.R.drawable.ic_launcher_monochrome)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true);
            for (Notification.Action a : actions) {
                b.addAction(a);
            }
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.notify(NOTE + 1 + Math.abs(id % 1000), b.build());
            }
        } catch (RuntimeException ignored) {
            // notifications off: the pilot sees it with "who's nearby?"
        }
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
        Mesh m = mesh;
        return b != null && m != null && (m.link == b || m.link instanceof Links && ((Links) m.link).has(b));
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

    /** Turns the network off (the pilot's switch): the radios stop and it stays off until turned on. */
    public static void stop(Context c) {
        c.getSharedPreferences("ibiko", MODE_PRIVATE).edit().putBoolean(PREF_ON, false).apply();
        if (running()) {
            try {
                c.startService(new Intent(c, MeshService.class).setAction(ACTION_STOP));
            } catch (RuntimeException ignored) {
                // not allowed from the background now: it stays off from the next start
            }
        }
    }

    /** The pilot's answer to an Ibiko asking to connect, from the Network screen; its notification goes too. */
    public static String answerInvite(Context c, String id, boolean accept) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(NOTE + 1 + Math.abs(id.hashCode() % 1000));
        }
        Mesh m = mesh;
        if (m == null) {
            return "The Ibiko network is off.";
        }
        if (accept) {
            return m.accept(id, System.currentTimeMillis());
        }
        m.decline(id);
        return "Declined.";
    }

    /** Starts it with the app when the pilot left it on and the permissions are still there. */
    public static void resume(Context c) {
        if (c.getSharedPreferences("ibiko", MODE_PRIVATE).getBoolean(PREF_ON, false) && allowed(c) && !running()) {
            start(c);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && (ACTION_ACCEPT.equals(intent.getAction()) || ACTION_DECLINE.equals(intent.getAction()))) {
            Mesh m = mesh;
            String id = intent.getStringExtra(EXTRA_ID);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && id != null) {
                nm.cancel(NOTE + 1 + Math.abs(id.hashCode() % 1000));
            }
            if (m != null && id != null) {
                if (ACTION_ACCEPT.equals(intent.getAction())) {
                    m.accept(id, System.currentTimeMillis());
                } else {
                    m.decline(id);
                }
            }
            return running() ? START_STICKY : START_NOT_STICKY;
        }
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
        channel(this);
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
        if (getSharedPreferences("ibiko", MODE_PRIVATE).getBoolean(PREF_LORA, false)) {
            if (lora == null) {
                final Handler h = handler;
                lora = new LoraTransport(this, wire -> h.post(() -> m.receive(wire, System.currentTimeMillis())));
                lora.start();
            }
            m.link = new Links(ble, lora);
        }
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
            m.web = web;
            m.knower = knower;
            m.thinker = thinker;
            try {
                m.offers = offers.get();
            } catch (RuntimeException ignored) {
                // said next time
            }
            long now = System.currentTimeMillis();
            if (now - lastHello >= HELLO_MS) {
                lastHello = now;
                m.hello(now);
            }
            m.tick(now);
            BackupOffers.shared.expire(now);
            watch(m, now);
            final Mesh.Web w = web;
            final MeshTunnel t = (MeshTunnel) m.tunnels;
            if (t != null) {
                final boolean online = w != null && w.online();
                t.tick(now, online);
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    private void shutDown() {
        handler.removeCallbacks(tick);
        stopTunnel();
        BleTransport b = ble;
        if (b != null) {
            b.stop();
        }
        Mesh m = mesh;
        if (m != null) {
            m.link = null;
        }
        ble = null;
        stopLora();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private static void stopLora() {
        LoraTransport l = lora;
        lora = null;
        if (l != null) {
            l.stop();
        }
    }

    /** Turns the LoRa board on or off; the network restarts its radios. */
    public static void lora(Context c, boolean on) {
        c.getSharedPreferences("ibiko", MODE_PRIVATE).edit().putBoolean(PREF_LORA, on).apply();
        if (!on) {
            stopLora();
            Mesh m = mesh;
            if (m != null && m.link instanceof Links) {
                m.link = ble;
            }
        }
        if (running() || on) {
            start(c);
        }
    }

    public static boolean loraOn(Context c) {
        return c.getSharedPreferences("ibiko", MODE_PRIVATE).getBoolean(PREF_LORA, false);
    }

    /** A watching Ibiko: every quarter hour it reports battery and heat; low battery or heat raise an alert once. */
    private void watch(Mesh m, long now) {
        if (!getSharedPreferences("ibiko", MODE_PRIVATE).getBoolean(PREF_WATCH, false)) {
            return;
        }
        Intent b = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b == null) {
            return;
        }
        int level = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
        int scale = Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100));
        int pct = level < 0 ? -1 : level * 100 / scale;
        float temp = b.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        boolean charging = b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0;
        String reading = Watch.reading(pct, temp, charging);
        if (now - lastReport >= REPORT_MS) {
            lastReport = now;
            m.report(reading, now);
        }
        String alert = Watch.alert(pct, temp, charging, lowSaid, hotSaid);
        lowSaid = Watch.low(pct, charging) && (lowSaid || alert != null);
        hotSaid = Watch.hot(temp) && (hotSaid || alert != null);
        if (alert != null) {
            m.alert(alert, now);
        }
    }

    public static void watching(Context c, boolean on) {
        c.getSharedPreferences("ibiko", MODE_PRIVATE).edit().putBoolean(PREF_WATCH, on).apply();
    }

    private static void stopTunnel() {
        Mesh m = mesh;
        if (m != null && m.tunnels instanceof MeshTunnel) {
            final MeshTunnel t = (MeshTunnel) m.tunnels;
            ai.ibiko.Background.job(t::stop, "ibiko-tunnel-stop").start();
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        stopTunnel();
        BleTransport b = ble;
        if (b != null) {
            b.stop();
        }
        Mesh m = mesh;
        if (m != null) {
            m.link = null;
        }
        ble = null;
        stopLora();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static void channel(Context c) {
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Ibiko network", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Shown while this Ibiko talks with other Ibikos over Bluetooth");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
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
