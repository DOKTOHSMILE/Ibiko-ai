package ai.ibiko.chat.ui;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import ai.ibiko.marketing.Paystack;
import ai.ibiko.marketing.PaystackSync;

/**
 * Payments: the owner's Paystack secret key (kept sealed on the phone, sent only to Paystack) and a button that brings
 * in the new successful payments, marking customers paid and counting the sales. Opened from Settings.
 */
public final class PaymentsActivity extends AppCompatActivity implements Refreshable {
    /** Dragged down: redrawn from what is saved now. */
    @Override
    public void refresh() {
        draw();
    }

    private LinearLayout body;
    private TextView status;
    private boolean busy;
    private String said = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 4));
        ImageView close = Ui.icon(this, ai.ibiko.R.drawable.ic_arrow_back, Ui.ACCENT, ai.ibiko.IconSize.STANDARD);
        close.setContentDescription("Back");
        int cp = Ui.dp(this, 12);
        close.setPadding(cp, cp, cp, cp);
        close.setOnClickListener(v -> finish());
        Ui.press(close);
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        head.addView(Ui.text(this, "Payments", 19, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        body.setPadding(pad, 0, pad, Ui.dp(this, 24));
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this); // scrolls inside drag-to-refresh
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TabBar.attach(this, root, "");
        setContentView(root);
        Ui.fitInsets(root);
        said = state == null ? "" : state.getString("said", "");
        draw();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("said", said);
    }

    void draw() {
        body.removeAllViews();
        LinearLayout card = Cards.box(this);
        card.setTag("payments_paystack");
        card.addView(Cards.label(this, "Paystack"));
        card.addView(Ui.text(this, "Ibiko brings in your successful Paystack payments: the customer with that phone or email"
                + " is marked paid (or added), and the sale counts in Results. Get your secret key in the Paystack"
                + " dashboard under Settings › API Keys & Webhooks. It stays sealed on this phone and goes only to Paystack.",
                13, Ui.SUB, false), Ui.wide(this, 4));
        final EditText key = Ui.field(this, PaystackSync.has(this) ? "Key saved (type a new one to replace it)" : "Secret key (sk_live_…)",
                "", false, false);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setTag("payments_key");
        card.addView(key, Ui.wide(this, 8));
        TextView save = Ui.button(this, "Save the key", false);
        save.setTag("payments_save");
        save.setOnClickListener(v -> {
            String k = key.getText().toString().trim();
            if (!k.isEmpty() && !k.startsWith("sk_")) {
                Toast.makeText(this, "That isn't a secret key: it starts with sk_.", Toast.LENGTH_SHORT).show();
                return;
            }
            PaystackSync.save(this, k);
            said = k.isEmpty() ? "Key removed." : "Key saved.";
            draw();
        });
        card.addView(save, Ui.wide(this, 8));
        if (PaystackSync.has(this)) {
            TextView go = Ui.button(this, busy ? "Bringing them in…" : "Bring in payments now", true);
            go.setTag("payments_sync");
            go.setEnabled(!busy);
            go.setOnClickListener(v -> sync());
            card.addView(go, Ui.wide(this, 8));
        }
        long last = PaystackSync.last(this);
        String line = said.isEmpty() ? (last > 0 ? "Last brought in " + android.text.format.DateUtils.getRelativeTimeSpanString(last) + "." : "")
                : said;
        status = Ui.text(this, line, 14, Ui.TEXT, false);
        status.setTag("payments_status");
        card.addView(status, Ui.wide(this, 8));
        body.addView(card, Ui.wide(this, 4));
    }

    void sync() {
        busy = true;
        draw();
        final android.content.Context app = getApplicationContext();
        ai.ibiko.Background.job(() -> {
            String out;
            try {
                Paystack.Import r = PaystackSync.run(app, System.currentTimeMillis());
                out = r.said();
            } catch (IllegalStateException e) {
                out = e.getMessage();
            } catch (java.io.IOException | RuntimeException e) {
                out = "Couldn't reach Paystack. Check the connection and try again.";
            }
            final String result = out;
            runOnUiThread(() -> {
                busy = false;
                said = result;
                if (!isFinishing() && !isDestroyed()) {
                    draw();
                }
            });
        }, "ibiko-paystack").start();
    }
}
