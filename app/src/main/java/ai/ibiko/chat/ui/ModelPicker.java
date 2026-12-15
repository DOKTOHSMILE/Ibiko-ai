package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ai.ibiko.llm.ProviderStore;
import ai.ibiko.llm.Providers;
import ai.ibiko.llm.RemoteBrain;

/**
 * The AI model that plans the marketing, picked where the planning starts: a small pill with the model's name; a tap
 * lists the models set up (each API model kept, and Ibiko's own) with the one in use checked. It is the same choice as
 * the chat's: one brain for the whole app.
 */
public final class ModelPicker {
    static final String PREFS = "ibiko", PICK = "brain_pick";

    private ModelPicker() {
    }

    /** The pill: the model in use and a chevron. {@code host} shows the list. */
    public static TextView pill(final Context c, final Activity host) {
        final TextView t = Ui.text(c, label(c), 13, Ui.TEXT, true);
        t.setTag("model_pick");
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMaxWidth(Ui.dp(c, 104));
        t.setMinWidth(Ui.dp(c, 48));
        t.setMinHeight(Ui.dp(c, 48));
        t.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 10), 0);
        t.setBackground(new android.graphics.drawable.InsetDrawable(Ui.round(c, Ui.SURFACE, Ui.LINE, 20), 0,
                Ui.dp(c, 4), 0, Ui.dp(c, 4))); // a 40dp pill inside the 48dp tap target
        android.graphics.drawable.Drawable chevron = c.getDrawable(ai.ibiko.R.drawable.ic_chevron_down).mutate();
        chevron.setTint(Ui.SUB);
        chevron.setBounds(0, 0, Ui.dp(c, 16), Ui.dp(c, 16));
        t.setCompoundDrawablesRelative(null, null, chevron, null);
        t.setCompoundDrawablePadding(Ui.dp(c, 4));
        t.setContentDescription("AI model: " + label(c) + ". Change");
        t.setOnClickListener(v -> show(host, () -> {
            t.setText(label(c));
            t.setContentDescription("AI model: " + label(c) + ". Change");
        }));
        Ui.press(t);
        // a model picked in Settings or the chat shows here on return
        t.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(android.view.View v) {
                t.setText(label(c));
            }

            @Override
            public void onViewDetachedFromWindow(android.view.View v) {
            }
        });
        return t;
    }

    /** The model in use, in a few words. */
    static String label(Context c) {
        String pick = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PICK, "api");
        ProviderStore providers = new ProviderStore(c);
        List<Providers> apis = providers.usable();
        if ("api".equals(pick) && !apis.isEmpty()) {
            return providers.model(apis.get(0));
        }
        if ("device".equals(pick)) {
            return "On this device";
        }
        return "Ibiko v1";
    }

    /** The list of models: one tap uses it for planning and for the chat. */
    static void show(final Activity a, final Runnable changed) {
        final ProviderStore providers = new ProviderStore(a);
        final String pick = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PICK, "api");
        final List<Providers> apis = providers.usable();
        final List<String> names = new ArrayList<String>();
        final List<Runnable> picks = new ArrayList<Runnable>();
        int on = -1;
        for (int i = 0; i < apis.size(); i++) {
            final Providers p = apis.get(i);
            String now = providers.model(p);
            for (final String m : providers.models(p)) {
                if ("api".equals(pick) && i == 0 && m.equals(now)) {
                    on = names.size();
                }
                names.add(m + " · " + p.title);
                picks.add(() -> {
                    providers.useModel(p, m);
                    providers.setActive(p);
                    use(a, "api");
                });
            }
        }
        if ("ibiko".equals(pick) || (apis.isEmpty() && !"device".equals(pick))) {
            on = names.size();
        }
        names.add("Ibiko v1 · built in");
        picks.add(() -> use(a, "ibiko"));
        names.add("+ Add an AI model (your API key)");
        picks.add(() -> a.startActivity(new Intent(a, ProvidersActivity.class)));
        final int current = on;
        android.widget.ArrayAdapter<String> rows = new android.widget.ArrayAdapter<String>(a,
                android.R.layout.simple_list_item_1, names) {
            @Override
            public android.view.View getView(int i, android.view.View old, android.view.ViewGroup parent) {
                TextView t = (TextView) super.getView(i, old, parent);
                return Ui.mark(t, i == current ? Boolean.TRUE : null);
            }
        };
        new androidx.appcompat.app.AlertDialog.Builder(a).setTitle("AI model").setAdapter(rows, (d, w) -> {
            picks.get(w).run();
            if (changed != null) {
                changed.run();
            }
        }).show();
    }

    /** Saves the choice and points the app's brain at it now, so the next plan uses it. */
    static void use(Context c, String pick) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PICK, pick).apply();
        apply(c, pick);
    }

    /** The app's one model asks the API models in the new order (none for Ibiko's own), as the chat screen does. */
    static void apply(Context c, String pick) {
        ai.ibiko.llm.LocalModel model = ai.ibiko.llm.ModelHub.get(c.getApplicationContext()).model;
        if (model == null) {
            return; // the chat screen applies the choice when it opens
        }
        ProviderStore providers = new ProviderStore(c);
        List<RemoteBrain> brains = new ArrayList<RemoteBrain>();
        List<RemoteBrain> fasts = new ArrayList<RemoteBrain>();
        List<String> names = new ArrayList<String>();
        List<Integer> windows = new ArrayList<Integer>();
        if ("api".equals(pick)) {
            for (Providers p : providers.usable()) {
                RemoteBrain b = providers.brain(p);
                if (b != null) {
                    brains.add(b);
                    fasts.add(providers.fastBrain(p));
                    names.add(p.title);
                    windows.add(providers.window(p));
                }
            }
        }
        final android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
        model.useRemotes(brains, fasts, names, windows, () -> cm == null || cm.getActiveNetwork() != null);
    }
}
