package ai.ibiko.chat.ui;

import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import ai.ibiko.mesh.Connections;
import ai.ibiko.mesh.Mesh;
import ai.ibiko.mesh.MeshService;
import ai.ibiko.mesh.NodeDirectory;
import java.util.List;

/**
 * Settings › Ibiko network: the phone-to-phone network on one screen. The switch and this Ibiko's name, the Ibikos
 * in reach with Connect, the connected ones with Disconnect, the LoRa board and watching switches, the map and the
 * status, requests to connect with Accept and Decline, and backups sent to or received from another Ibiko. What is
 * in reach is read again every few seconds while the screen is open. Opened from Settings and from the menu.
 */
public class SettingsNetworkActivity extends SettingsDataActivity {
    static final int ASK_BLUETOOTH = 41;
    static final long REFRESH_MS = 4000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout inReach, connected, requests;
    private TextView status, map;
    private com.google.android.material.switchmaterial.SwitchMaterial onSwitch;
    private android.widget.EditText nameBox;
    /** What the lists show (who, connected or not, requests); while it is the same, only the seconds change. */
    private String shown;
    private final java.util.Map<String, TextView> heard = new java.util.HashMap<String, TextView>();
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            ui.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected int layoutRes() {
        return ai.ibiko.R.layout.activity_settings_network;
    }

    @Override
    protected String sectionTitle() {
        return "Ibiko network";
    }

    @Override
    protected void buildSection() {
        LinearLayout net = group("Ibiko network", "Ibikos in reach, connections, LoRa radio, the map");
        LinearLayout on = (LinearLayout) toggle("Ibiko network", "Other phones with Ibiko, over Bluetooth: no internet"
                + " needed. Connected Ibikos share knowledge, models and internet.", MeshService.PREF_ON, false, this::turn);
        onSwitch = (com.google.android.material.switchmaterial.SwitchMaterial) on.getChildAt(on.getChildCount() - 1);
        net.addView(on);
        net.addView(Ui.text(this, "This Ibiko's name", 16, Ui.TEXT, false), Ui.wide(this, 6));
        final android.widget.EditText name = nameBox = Ui.field(this, "As other Ibikos see it",
                prefs.getString(MeshService.PREF_NAME, ""), false, false);
        name.setOnFocusChangeListener((v, focused) -> {
            if (!focused) {
                saveName(name.getText().toString());
            }
        });
        name.setOnEditorActionListener((v, action, e) -> {
            saveName(name.getText().toString());
            return false;
        });
        net.addView(name, Ui.wide(this, 8));

        LinearLayout asking = group("Requests", "Ibikos asking to connect");
        requests = new LinearLayout(this);
        requests.setOrientation(LinearLayout.VERTICAL);
        asking.addView(requests);

        LinearLayout reach = group("In reach", "Ibikos this phone can hear now");
        inReach = new LinearLayout(this);
        inReach.setOrientation(LinearLayout.VERTICAL);
        reach.addView(inReach);

        LinearLayout linked = group("Connected", "Ibikos you accepted, with the same code on both phones");
        connected = new LinearLayout(this);
        connected.setOrientation(LinearLayout.VERTICAL);
        linked.addView(connected);

        LinearLayout radios = group("Radios", "The LoRa board and watching");
        radios.addView(toggle("LoRa board", "A Meshtastic board paired over Bluetooth carries short messages across town."
                + " Models and files stay on Bluetooth and Wi-Fi Direct.", MeshService.PREF_LORA, false,
                v -> MeshService.lora(this, v)));
        radios.addView(toggle("Watch this phone", "Every 15 minutes, tell connected Ibikos the battery and heat; raise an"
                + " alert when the battery is low or the phone runs hot.", MeshService.PREF_WATCH, false,
                v -> MeshService.watching(this, v)));

        LinearLayout backups = group("Backups between phones", "To and from your other phone, sealed with a password");
        backups.addView(action("Send a backup to another Ibiko", "To a connected Ibiko in reach: chats, memory and"
                + " settings, without models.", this::sendToIbiko));
        backups.addView(action("Receive a backup", "From your other phone, after it sent one. Replaces this phone's data.",
                this::receiveFromIbiko), Ui.wide(this, 6));

        LinearLayout where = group("Map and status", "Who reaches whom, and what is waiting");
        map = mono();
        where.addView(map);
        status = mono();
        where.addView(status, Ui.wide(this, 12));
        refresh();
    }

    private TextView mono() {
        TextView t = Ui.text(this, "", 13, Ui.SUB, false);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        return t;
    }

    private void saveName(String raw) {
        String n = raw.trim().replaceAll("\\s+", " ");
        if (n.length() > 24) {
            n = n.substring(0, 24);
        }
        prefs.edit().putString(MeshService.PREF_NAME, n).apply();
        Mesh m = MeshService.current();
        if (m != null) {
            m.name = n;
        }
    }

    /** The switch: on asks for Bluetooth first when it is not given yet. */
    private void turn(boolean on) {
        if (!on) {
            MeshService.stop(this);
            refresh();
            return;
        }
        if (!MeshService.allowed(this)) {
            requestPermissions(MeshService.PERMISSIONS, ASK_BLUETOOTH);
            return;
        }
        if (MeshService.mesh(this) == null) {
            toast("This phone couldn't make its signing key: the network can't start.");
            setOn(false);
            return;
        }
        MeshService.start(this);
        ui.postDelayed(this::refresh, 1500);
    }

    private void setOn(boolean on) {
        prefs.edit().putBoolean(MeshService.PREF_ON, on).apply();
        if (onSwitch != null && onSwitch.isChecked() != on) {
            onSwitch.setOnCheckedChangeListener(null);
            onSwitch.setChecked(on);
            onSwitch.setOnCheckedChangeListener((b, v) -> {
                prefs.edit().putBoolean(MeshService.PREF_ON, v).apply();
                turn(v);
            });
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != ASK_BLUETOOTH) {
            return;
        }
        boolean all = results.length > 0;
        for (int r : results) {
            all &= r == PackageManager.PERMISSION_GRANTED;
        }
        if (all) {
            turn(true);
        } else {
            toast("The Ibiko network needs Bluetooth and nearby devices.");
            setOn(false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(tick);
        ui.postDelayed(tick, REFRESH_MS);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(tick);
        if (nameBox != null) {
            saveName(nameBox.getText().toString()); // Back with the cursor still in the box keeps the name too
        }
        super.onPause();
    }

    /** Reads the network again: who is in reach, who is connected, the map and the status. */
    void refresh() {
        if (inReach == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean running = MeshService.running();
        Mesh m = MeshService.current();
        List<Mesh.Invite> asking = running && m != null ? m.invites() : new java.util.ArrayList<Mesh.Invite>();
        List<NodeDirectory.Node> nearNow = running && m != null ? m.nodes.nearby(now) : new java.util.ArrayList<NodeDirectory.Node>();
        List<Connections.Peer> peersNow = m == null ? new java.util.ArrayList<Connections.Peer>() : m.connections.all();
        StringBuilder key = new StringBuilder().append(running).append(m != null).append(prefs.getBoolean(MeshService.PREF_ON, false));
        for (Mesh.Invite i : asking) {
            key.append("|i").append(i.id).append(i.code);
        }
        for (NodeDirectory.Node n : nearNow) {
            key.append("|n").append(n.id).append(n.label()).append(m.connections.has(n.id));
        }
        for (Connections.Peer p : peersNow) {
            key.append("|p").append(p.id).append(p.name);
        }
        if (key.toString().equals(shown)) {
            // the same rows: their buttons stay under the finger, only "heard … ago", the map and the status change
            for (NodeDirectory.Node n : nearNow) {
                TextView t = heard.get(n.id);
                if (t != null) {
                    t.setText(about(n, now));
                }
            }
            map.setText(running && m != null ? m.map(now) : "");
            status.setText(running && m != null ? m.status(now) : m == null ? "" : "This Ibiko's id: " + m.id() + ".");
            return;
        }
        shown = key.toString();
        heard.clear();
        inReach.removeAllViews();
        connected.removeAllViews();
        requests.removeAllViews();
        List<Mesh.Invite> invites = asking;
        if (invites.isEmpty()) {
            requests.addView(Ui.text(this, "No Ibiko is asking to connect.", 14, Ui.SUB, false));
        }
        for (final Mesh.Invite i : invites) {
            requests.addView(invite(i));
        }
        if (!running || m == null) {
            inReach.addView(Ui.text(this, prefs.getBoolean(MeshService.PREF_ON, false) ? "Starting…"
                    : "The network is off. Turn it on to see the Ibikos in reach.", 14, Ui.SUB, false));
        } else {
            List<NodeDirectory.Node> near = nearNow;
            if (near.isEmpty()) {
                inReach.addView(Ui.text(this, "No other Ibiko is in reach. The other phone needs Ibiko open with the"
                        + " network on, within about 10 metres.", 14, Ui.SUB, false));
            }
            for (NodeDirectory.Node n : near) {
                boolean linked = m.connections.has(n.id);
                LinearLayout r = row(n.label(), about(n, now), linked ? "Connected" : "Connect",
                        linked ? null : () -> connect(m, n.id));
                heard.put(n.id, (TextView) ((LinearLayout) r.getChildAt(0)).getChildAt(1));
                inReach.addView(r);
            }
        }
        List<Connections.Peer> peers = peersNow;
        if (peers.isEmpty()) {
            connected.addView(Ui.text(this, "None yet. Tap Connect on an Ibiko in reach; both phones show a code to"
                    + " compare.", 14, Ui.SUB, false));
        }
        for (final Connections.Peer p : peers) {
            String label = p.name.isEmpty() ? Connections.shown(p.id) : p.name;
            connected.addView(row(label, Connections.shown(p.id), "Disconnect", () ->
                    new androidx.appcompat.app.AlertDialog.Builder(this)
                            .setMessage("Disconnect from " + label + "? You'd need to connect again to share.")
                            .setPositiveButton("Disconnect", (d, w) -> {
                                m.disconnect(p.id);
                                refresh();
                            })
                            .setNegativeButton("Cancel", null).show()));
        }
        map.setText(running && m != null ? m.map(now) : "");
        status.setText(running && m != null ? m.status(now) : m == null ? "" : "This Ibiko's id: " + m.id() + ".");
    }

    private static String about(NodeDirectory.Node n, long now) {
        return Connections.shown(n.id) + " · " + (n.hops == 0 ? "next to this phone" : (n.hops + 1) + " hops away")
                + (n.about.isEmpty() ? "" : " · " + Mesh.plain(n.about))
                + " · heard " + Math.max(0, (now - n.heard) / 1000) + "s ago";
    }

    /** One request: who asks and the code; Accept only when the other phone shows the same code. */
    private LinearLayout invite(final Mesh.Invite i) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        box.addView(Ui.text(this, i.name + " asks to connect", 16, Ui.TEXT, false));
        TextView code = Ui.text(this, "Code " + i.code, 22, Ui.ACCENT, true);
        box.addView(code, Ui.wide(this, 4));
        box.addView(Ui.text(this, "Accept only if " + i.name + "'s phone shows the same code.", 13, Ui.SUB, false),
                Ui.wide(this, 2));
        LinearLayout buttons = new LinearLayout(this);
        TextView yes = Ui.button(this, "Accept", true), no = Ui.button(this, "Decline", false);
        yes.setContentDescription("Accept " + i.name);
        no.setContentDescription("Decline " + i.name);
        yes.setOnClickListener(v -> {
            toast(MeshService.answerInvite(this, i.id, true));
            refresh();
        });
        no.setOnClickListener(v -> {
            toast(MeshService.answerInvite(this, i.id, false));
            refresh();
        });
        buttons.addView(yes);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = Ui.dp(this, 10);
        buttons.addView(no, gap);
        box.addView(buttons, Ui.wide(this, 8));
        return box;
    }

    private void connect(Mesh m, String id) {
        toast(m.connect(id, System.currentTimeMillis()));
        refresh();
    }

    private LinearLayout row(String title, String about, String button, Runnable tap) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(0, 0, Ui.dp(this, 12), 0);
        words.addView(Ui.text(this, title, 16, Ui.TEXT, false));
        words.addView(Ui.text(this, about, 12, Ui.SUB, false), Ui.wide(this, 2));
        r.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView b = Ui.button(this, button, tap != null);
        b.setContentDescription(button + " " + title);
        if (tap != null) {
            b.setOnClickListener(v -> tap.run());
        } else {
            b.setEnabled(false);
        }
        r.addView(b);
        return r;
    }
}
