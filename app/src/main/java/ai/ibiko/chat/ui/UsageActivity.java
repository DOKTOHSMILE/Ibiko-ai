package ai.ibiko.chat.ui;

import androidx.appcompat.app.AppCompatActivity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;

import ai.ibiko.llm.LocalModel;
import ai.ibiko.llm.ModelHub;
import ai.ibiko.llm.ProviderStore;
import ai.ibiko.llm.Providers;
import ai.ibiko.llm.UsageLog;

/**
 * Usage, laid out like Claude's: how full the model's context window was on the last reply (the conversation, the
 * instructions, the new message, the reply, what was free), today's requests and tokens, which model answers, and
 * what is stored on the phone. Counts the API reported are marked as measured; the rest are estimates and say so.
 */
public final class UsageActivity extends AppCompatActivity {
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        // the frame (top bar, scroll, body) is res/layout/screen_usage.xml; the cards are drawn into the body
        Screen s = Screen.of(this, ai.ibiko.R.layout.screen_usage);
        LinearLayout root = s.column();
        body = s.body;
        int pad = Ui.dp(this, 16);
        TextView refresh = s.text(ai.ibiko.R.id.usage_refresh, 24, Ui.TEXT, false);
        Ui.press(refresh);
        refresh.setOnClickListener(v -> fill());
        setContentView(root);
        Ui.fitInsets(root);
        fill();
    }

    /** The model chosen now, as its last reply would name it ("gpt-5-mini", "Qwen3 0.6B"); "" for Ibiko v1. */
    private String chosenBrain(ProviderStore store) {
        String pick = getSharedPreferences("ibiko", MODE_PRIVATE).getString("brain_pick", "api");
        java.util.List<Providers> apis = store.usable();
        if ("ibiko".equals(pick)) {
            return "";
        }
        if ("api".equals(pick) && !apis.isEmpty()) {
            return store.model(apis.get(0));
        }
        return ModelHub.get(this).model.spec.weights;
    }

    private void fill() {
        body.removeAllViews();
        ModelHub hub = ModelHub.get(this);
        LocalModel m = hub.model;
        UsageLog log = m.usage;
        long now = System.currentTimeMillis();
        ProviderStore store = new ProviderStore(this);
        Providers active = store.active();

        // ---- context window
        section("Context");
        LinearLayout ctx = card();
        UsageLog.Call c = log.last();
        int window = c != null ? c.window : m.window();
        int used = c == null ? 0 : Math.min(window, c.used());
        LinearLayout top = new LinearLayout(this);
        top.addView(Ui.text(this, "Context window", 18, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(Ui.text(this, percent(used, window) + " used", 15, Ui.SUB, false));
        ctx.addView(top);
        int[] parts = c == null ? new int[0] : new int[]{c.conversation, c.system, c.message, c.reply};
        int[] colours = {Ui.BLUE, Ui.ORANGE, Ui.GREEN, Ui.AMBER};
        ctx.addView(bar(parts, colours, window), Ui.wide(this, 14));
        ctx.addView(Ui.text(this, c == null ? "Nothing asked yet. Send a message and refresh."
                : tokens(used) + " of " + tokens(window) + " tokens" + (c.measured ? " (counted by the API)" : " (estimated)"), 13, Ui.SUB, false),
                Ui.wide(this, 10));
        if (c != null) {
            divider(ctx);
            String[] names = {"Messages", "System prompt", "This message", "Reply"};
            for (int i = 0; i < names.length; i++) {
                ctx.addView(legend(colours[i], names[i], parts[i], window), Ui.wide(this, 10));
            }
            ctx.addView(legend(Ui.TRACK, "Free space", Math.max(0, window - used), window), Ui.wide(this, 10));
            divider(ctx);
            ctx.addView(row("Answered by", c.brain + ", " + WorkloadSheet.ago(now - c.at)), Ui.wide(this, 10));
            if (c.firstMs > 0) {
                ctx.addView(row("First word after", String.format(Locale.US, "%.1f s", c.firstMs / 1000.0)), Ui.wide(this, 8));
            }
            ctx.addView(row("Writing speed", c.speed() <= 0 ? "-" : String.format(Locale.US, "%.1f tokens a second", c.speed())), Ui.wide(this, 8));
            String chosen = chosenBrain(store);
            String stale = WorkloadSheet.staleNote(c, chosen, now);
            if (stale != null) {
                ctx.addView(Ui.text(this, stale, 13, Ui.AMBER, false), Ui.wide(this, 10));
            }
        }
        body.addView(ctx, Ui.wide(this, 8));

        // ---- today
        section("Today");
        LinearLayout today = card();
        today.addView(row("Requests", String.valueOf(log.callsToday(now))));
        today.addView(row("Tokens sent", tokens(log.inToday(now))), Ui.wide(this, 8));
        today.addView(row("Tokens written", tokens(log.outToday(now))), Ui.wide(this, 8));
        float speed = log.speedToday(now);
        today.addView(row("Average writing speed", speed <= 0 ? "-" : String.format(Locale.US, "%.1f tokens a second", speed)), Ui.wide(this, 8));
        today.addView(row("Failed replies", String.valueOf(log.failedToday(now))), Ui.wide(this, 8));
        today.addView(row("Ibiko v1 answers", String.valueOf(log.ownToday(now))), Ui.wide(this, 8));
        today.addView(row("  from its memory", String.valueOf(log.ownMemoryToday(now))), Ui.wide(this, 6));
        today.addView(row("  researched", String.valueOf(log.ownResearchToday(now))), Ui.wide(this, 6));
        today.addView(row("  other (small talk, maths, app actions)", String.valueOf(log.ownOtherToday(now))), Ui.wide(this, 6));
        today.addView(Ui.text(this, "Resets at midnight. API spending and limits are on your provider's own dashboard.", 13, Ui.SUB, false),
                Ui.wide(this, 12));
        body.addView(today, Ui.wide(this, 8));

        // ---- each provider today: who answered, who failed and who took over (the free tiers pooled)
        java.util.Map<String, long[]> per = log.providersToday(now);
        if (!per.isEmpty()) {
            section("By provider, today");
            LinearLayout byp = card();
            boolean first = true;
            for (java.util.Map.Entry<String, long[]> e : per.entrySet()) {
                long[] v = e.getValue();
                if (!first) {
                    divider(byp);
                }
                first = false;
                byp.addView(Ui.text(this, e.getKey(), 16, Ui.TEXT, false), Ui.wide(this, first ? 0 : 6));
                byp.addView(row("Answered", v[0] + (v[4] > 0 ? " (" + v[4] + " after another failed)" : "")), Ui.wide(this, 6));
                byp.addView(row("Tokens sent \u00B7 written", tokens((int) Math.min(Integer.MAX_VALUE, v[1])) + " \u00B7 "
                        + tokens((int) Math.min(Integer.MAX_VALUE, v[2]))), Ui.wide(this, 6));
                if (v[3] > 0) {
                    byp.addView(row("Failed (limit, credit or no answer)", String.valueOf(v[3])), Ui.wide(this, 6));
                }
            }
            byp.addView(Ui.text(this, "Each provider's own free limits are on its dashboard. When one runs out, the next in your order"
                    + " (Settings \u203A AI providers) answers.", 13, Ui.SUB, false), Ui.wide(this, 12));
            body.addView(byp, Ui.wide(this, 8));
        }

        // ---- model
        section("Model");
        LinearLayout brain = card();
        // the brain the pilot picked in the model menu: Ibiko v1, the offline model, or the API models
        String pick = getSharedPreferences("ibiko", MODE_PRIVATE).getString("brain_pick", "api");
        java.util.List<Providers> apis = store.usable();
        boolean api = "api".equals(pick) && !apis.isEmpty();
        String answers = "ibiko".equals(pick) ? "Ibiko v1 \u00B7 0.0.1 (Ibiko's own)"
                : api ? apis.get(0).title + ": " + store.model(apis.get(0)) + (store.connected(apis.get(0)) ? "" : " (not tested yet)")
                        + (apis.size() > 1 ? " +" + (apis.size() - 1) + " backup" : "")
                : "On this device: " + hub.model.spec.weights;
        brain.addView(row("Chosen", answers));
        brain.addView(row("Offline model", phoneState(m)), Ui.wide(this, 8));
        brain.addView(row("Context window", "ibiko".equals(pick) ? "none (answers from memory and research)"
                : tokens(api ? store.window(apis.get(0)) : hub.model.localWindow()) + " tokens"), Ui.wide(this, 8));
        TextView change = Ui.text(this, "Change the model", 15, Ui.ACCENT, false);
        change.setPadding(0, Ui.dp(this, 14), 0, 0);
        change.setOnClickListener(v -> startActivity(new android.content.Intent(this, ProvidersActivity.class)));
        brain.addView(change);
        body.addView(brain, Ui.wide(this, 8));

        // ---- data
        section("Data");
        LinearLayout data = card();
        long[] bytes = ai.ibiko.main.DataMeter.used(this);
        data.addView(row("Used by Ibiko today", ai.ibiko.main.DataMeter.size(bytes[0])));
        data.addView(row("Last 7 days", ai.ibiko.main.DataMeter.size(bytes[1])), Ui.wide(this, 8));
        LinearLayout saverRow = new LinearLayout(this);
        saverRow.setGravity(Gravity.CENTER_VERTICAL);
        saverRow.addView(Ui.text(this, "Data saver", 16, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        com.google.android.material.switchmaterial.SwitchMaterial saver = new com.google.android.material.switchmaterial.SwitchMaterial(this);
        saver.setTag("data_saver");
        saver.setChecked(ai.ibiko.main.DataMeter.saver(this));
        saver.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.CORAL, Ui.FIELD}));
        saver.setOnCheckedChangeListener((b, on) -> {
            ai.ibiko.main.DataMeter.setSaver(this, on);
            ai.ibiko.marketing.MarketWorker.reschedule(this);
        });
        saverRow.addView(saver);
        data.addView(saverRow, Ui.wide(this, 12));
        data.addView(Ui.text(this, "When on, pictures stay off when Ibiko reads pages, and the marketplace check waits for Wi-Fi. "
                + "Posting is not affected. Counted by Android; your network's own count may differ a little.", 13, Ui.SUB, false),
                Ui.wide(this, 6));
        body.addView(data, Ui.wide(this, 8));

        // ---- learning
        section("Learning");
        LinearLayout learn = card();
        final android.content.SharedPreferences prefs = getSharedPreferences("ibiko", MODE_PRIVATE);
        final ai.ibiko.learn.LearningLog ll = new ai.ibiko.learn.LearningLog(new File(getFilesDir(), "learning"));
        LinearLayout sw = new LinearLayout(this);
        sw.setGravity(Gravity.CENTER_VERTICAL);
        sw.addView(Ui.text(this, "Learn from the API models", 16, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        com.google.android.material.switchmaterial.SwitchMaterial toggle = new com.google.android.material.switchmaterial.SwitchMaterial(this);
        toggle.setChecked(learningOn(prefs));
        toggle.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.CORAL, Ui.FIELD}));
        toggle.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("learn_on", on).apply();
            m.learning = on ? ll : null;
        });
        sw.addView(toggle);
        learn.addView(sw);
        // Ibiko v1 asking the API model what it doesn't know, checking the answer and keeping it
        LinearLayout ask = new LinearLayout(this);
        ask.setGravity(Gravity.CENTER_VERTICAL);
        ask.addView(Ui.text(this, "Ibiko v1 asks your API model", 16, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        com.google.android.material.switchmaterial.SwitchMaterial asks = new com.google.android.material.switchmaterial.SwitchMaterial(this);
        asks.setChecked(prefs.getBoolean("ibiko1_asks_api", true));
        asks.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.CORAL, Ui.FIELD}));
        asks.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("ibiko1_asks_api", on).apply());
        ask.addView(asks);
        learn.addView(ask, Ui.wide(this, 12));
        learn.addView(Ui.text(this, "When Ibiko v1 doesn't know something and the web doesn't either, it asks your API model (its faster,"
                + " cheaper model when you set one), checks the answer against what it knows, and keeps it: the same question is then"
                + " answered from memory, offline and free. An answer that goes against what it knows is shown beside it and not kept."
                + " This uses your API tokens.", 13, Ui.SUB, false), Ui.wide(this, 8));
        learn.addView(row("Answers kept", String.valueOf(ll.count())), Ui.wide(this, 8));
        learn.addView(row("Size", bytes(ll.bytes())), Ui.wide(this, 8));
        learn.addView(Ui.text(this, "Each request, reply and Ibiko step from your API models is kept on this device, never sent anywhere."
                + " Ibiko's own model uses the closest ones as examples when it answers offline, and Export saves them"
                + " as a training file to fine-tune Ibiko's model. Check your provider's terms before training a model on its replies.",
                13, Ui.SUB, false), Ui.wide(this, 12));
        LinearLayout buttons = new LinearLayout(this);
        TextView export = Ui.text(this, "Export", 15, Ui.ACCENT, false);
        export.setPadding(0, Ui.dp(this, 14), Ui.dp(this, 28), 0);
        export.setOnClickListener(v -> exportLearning(ll));
        buttons.addView(export);
        // a trained adapter (docs/TRAINING.md) laid over the device's model from its next start; a long press takes it back
        TextView adapter = Ui.text(this, "Install adapter", 15, Ui.ACCENT, false);
        adapter.setPadding(0, Ui.dp(this, 14), Ui.dp(this, 28), 0);
        adapter.setOnClickListener(v -> {
            android.content.Intent choose = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
            choose.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            choose.setType("*/*");
            startActivityForResult(choose, PICK_ADAPTER);
        });
        adapter.setOnLongClickListener(v -> {
            String said;
            try {
                said = ai.ibiko.llm.Adapters.rollBack(m.file()) ? "The adapter before is back (or none): used from the model's next start."
                        : "No adapter to take back.";
            } catch (java.io.IOException e) {
                said = "Couldn't take it back: " + e.getMessage();
            }
            android.widget.Toast.makeText(this, said, android.widget.Toast.LENGTH_LONG).show();
            return true;
        });
        buttons.addView(adapter);
        TextView clear = Ui.text(this, "Delete", 15, Ui.ACCENT, false);
        clear.setPadding(0, Ui.dp(this, 14), 0, 0);
        clear.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage("Delete everything Ibiko has learned from the API models?")
                .setPositiveButton("Delete", (d, w) -> {
                    ll.clear();
                    fill();
                })
                .setNegativeButton("Cancel", null)
                .show());
        buttons.addView(clear);
        learn.addView(buttons);
        body.addView(learn, Ui.wide(this, 8));

        // ---- storage
        section("On this device");
        final LinearLayout disk = card();
        final long model = m.installed() ? m.file().length() : 0;
        disk.addView(row("Model file", m.installed() ? bytes(model) : "not downloaded"));
        final android.view.View counting = row("Files", "counting…");
        disk.addView(counting, Ui.wide(this, 8));
        body.addView(disk, Ui.wide(this, 8));
        // the folders are added up off the screen's thread: with Ibiko's Linux and brain in them, a walk of every file
        // took seconds and froze the screen (Android closed it as not responding)
        final File files = getFilesDir();
        final int pass = ++sizing;
        ai.ibiko.Background.job(() -> {
            long chats = size(new File(files, "chats.json")), drawings = size(new File(files, "drawings")), all = size(files);
            runOnUiThread(() -> {
                if (pass != sizing || isFinishing() || isDestroyed() || counting.getParent() != disk) {
                    return; // the screen was refreshed or closed meanwhile
                }
                int at = disk.indexOfChild(counting);
                disk.removeView(counting);
                disk.addView(row("Chats", bytes(chats)), at, Ui.wide(this, 8));
                disk.addView(row("Saved drawings", bytes(drawings)), at + 1, Ui.wide(this, 8));
                disk.addView(row("Everything else", bytes(Math.max(0, all - drawings - chats - model))), at + 2, Ui.wide(this, 8));
            });
        }, "ibiko-usage-sizes").start();
    }

    /** Which counting of the folders is the latest (a refresh starts another). */
    private int sizing;

    /** Whether Ibiko learns from the API models (on unless the user turned it off). */
    public static boolean learningOn(android.content.SharedPreferences prefs) {
        return prefs.getBoolean("learn_on", true);
    }

    private static final int PICK_ADAPTER = 41;

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_ADAPTER || result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final android.net.Uri picked = data.getData();
        final java.io.File model = ModelHub.get(this).model.file();
        android.widget.Toast.makeText(this, "Installing the adapter\u2026", android.widget.Toast.LENGTH_SHORT).show();
        // copied off the screen's thread: an adapter is tens of megabytes, and copying it here froze the screen
        new Thread(() -> {
            String said;
            java.io.File tmp = new java.io.File(getCacheDir(), "adapter-in.gguf");
            try (java.io.InputStream in = getContentResolver().openInputStream(picked)) {
                if (in == null) {
                    throw new java.io.IOException("the file couldn't be opened");
                }
                java.nio.file.Files.copy(in, tmp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                said = ai.ibiko.llm.Adapters.install(model, tmp)
                        ? "Adapter installed for " + model.getName() + ": used from the model's next start. Hold the button to take it back."
                        : "That isn't a GGUF adapter.";
            } catch (java.io.IOException | RuntimeException e) {
                said = "Couldn't install it: " + e.getMessage();
            } finally {
                tmp.delete();
            }
            final String s = said;
            runOnUiThread(() -> android.widget.Toast.makeText(getApplicationContext(), s, android.widget.Toast.LENGTH_LONG).show());
        }, "ibiko-adapter").start();
    }
    /** Saves the training file to Downloads/Ibiko. */
    private void exportLearning(ai.ibiko.learn.LearningLog ll) {
        if (ll.count() == 0 && ai.ibiko.ibiko1.Store.knowledge(new java.io.File(getFilesDir(), "brain")).confirmed().isEmpty()) {
            android.widget.Toast.makeText(this, "Nothing learned yet.", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String name = "ibiko-training-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new java.util.Date()) + ".jsonl";
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name);
        v.put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/jsonl");
        v.put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Ibiko");
        String said;
        try {
            android.net.Uri uri = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) {
                throw new java.io.IOException("no Downloads folder");
            }
            int n;
            try (java.io.OutputStream o = getContentResolver().openOutputStream(uri)) {
                n = ai.ibiko.llm.Adapters.trainingSet(getFilesDir(), ll, o); // confirmed answers, then the models' kept answers
            }
            said = "Saved " + n + " examples to Downloads/Ibiko/" + name;
        } catch (java.io.IOException | RuntimeException e) {
            said = "Couldn't export: " + e.getMessage();
        }
        android.widget.Toast.makeText(this, said, android.widget.Toast.LENGTH_LONG).show();
    }

    private static String phoneState(LocalModel m) {
        switch (m.state()) {
            case READY: return "running";
            case INSTALLED: return "installed";
            case LOADING: return "starting";
            case DOWNLOADING: return "downloading";
            case UNSUPPORTED: return "can't run here";
            case FAILED: return "couldn't start";
            default: return "not downloaded";
        }
    }

    private void section(String s) {
        TextView t = Ui.text(this, s, 15, Ui.SUB, false);
        t.setPadding(Ui.dp(this, 6), Ui.dp(this, 20), 0, Ui.dp(this, 4));
        body.addView(t);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.round(this, Ui.SURFACE, 0, 20));
        int p = Ui.dp(this, 18);
        c.setPadding(p, p, p, p);
        return c;
    }

    private void divider(LinearLayout c) {
        View v = new View(this);
        v.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        lp.topMargin = Ui.dp(this, 14);
        c.addView(v, lp);
    }

    /** The window as a bar: each part its colour, the rest the track. */
    private View bar(int[] parts, int[] colours, int window) {
        LinearLayout b = new LinearLayout(this);
        b.setBackground(Ui.round(this, Ui.TRACK, 0, 5));
        b.setClipToOutline(true);
        int total = 0;
        for (int i = 0; i < parts.length; i++) {
            if (parts[i] <= 0) {
                continue;
            }
            View seg = new View(this);
            seg.setBackgroundColor(colours[i]);
            b.addView(seg, new LinearLayout.LayoutParams(0, Ui.dp(this, 10), Math.max(0.004f, parts[i] / (float) window)));
            total += parts[i];
        }
        View free = new View(this);
        b.addView(free, new LinearLayout.LayoutParams(0, Ui.dp(this, 10), Math.max(0f, 1f - total / (float) window)));
        return b;
    }

    private View legend(int colour, String name, int value, int window) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView dot = Ui.text(this, "●", 14, colour, false);
        dot.setPadding(0, 0, Ui.dp(this, 10), 0);
        r.addView(dot);
        r.addView(Ui.text(this, name, 16, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(Ui.text(this, tokens(value), 16, Ui.TEXT, false));
        TextView pct = Ui.text(this, percent(value, window), 16, Ui.TEXT, false);
        pct.setGravity(Gravity.END);
        r.addView(pct, new LinearLayout.LayoutParams(Ui.dp(this, 76), -2));
        return r;
    }

    private View row(String name, String value) {
        LinearLayout r = new LinearLayout(this);
        r.addView(Ui.text(this, name, 16, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = Ui.text(this, value, 15, Ui.SUB, false);
        v.setGravity(Gravity.END);
        r.addView(v, new LinearLayout.LayoutParams(0, -2, 1.3f));
        return r;
    }

    static String tokens(int n) {
        if (n >= 1_000_000) {
            return String.format(Locale.US, "%.1fM", n / 1_000_000f).replace(".0M", "M");
        }
        return n >= 1000 ? String.format(Locale.US, "%.1fk", n / 1000f) : String.valueOf(n);
    }

    static String percent(int part, int whole) {
        return whole <= 0 ? "0%" : String.format(Locale.US, "%.1f%%", 100f * part / whole).replace(".0%", "%");
    }

    private static String bytes(long b) {
        return b >= 1_000_000_000 ? String.format(Locale.US, "%.2f GB", b / 1e9) : b >= 1_000_000 ? String.format(Locale.US, "%.1f MB", b / 1e6)
                : b >= 1000 ? String.format(Locale.US, "%.0f kB", b / 1e3) : b + " bytes";
    }

    private static long size(File f) {
        if (f == null || !f.exists()) {
            return 0;
        }
        if (f.isFile()) {
            return f.length();
        }
        long t = 0;
        File[] kids = java.nio.file.Files.isSymbolicLink(f.toPath()) ? null : f.listFiles(); // a looping link crashed it
        if (kids != null) {
            for (File k : kids) {
                t += size(k);
            }
        }
        return t;
    }
}
