package ai.ibiko.marketing;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Sales;

/**
 * Brings in Paystack payments with the owner's secret key, which is kept sealed on the phone and sent only to Paystack.
 * {@link #run} reads the network, so it is called off the main thread.
 */
public final class PaystackSync {
    public static final String PREFS = "ibiko_commerce", KEY = "paystack_key", SEEN = "paystack_seen", LAST = "paystack_last";

    /** Fetches an address with the key; replaced in tests. Returns {status code, body}. */
    public interface Fetch {
        String[] get(String url, String key) throws IOException;
    }

    static Fetch fetch = PaystackSync::http;

    private PaystackSync() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Saves the secret key sealed (empty removes it). */
    public static void save(Context c, String key) {
        String k = key == null ? "" : key.trim();
        prefs(c).edit().putString(KEY, k.isEmpty() ? "" : ai.ibiko.llm.ProviderStore.seal(k)).apply();
    }

    /** Whether a key is kept (never the key itself to a screen). */
    public static boolean has(Context c) {
        return !prefs(c).getString(KEY, "").isEmpty();
    }

    public static long last(Context c) {
        return prefs(c).getLong(LAST, 0);
    }

    /** Imports the new successful payments. Off the main thread; throws with a reason the owner can act on. */
    public static Paystack.Import run(Context c, long now) throws IOException {
        String key = ai.ibiko.llm.ProviderStore.open(prefs(c).getString(KEY, ""));
        if (key.isEmpty()) {
            throw new IllegalStateException("Add your Paystack secret key first.");
        }
        long last = last(c);
        String[] got = fetch.get(Paystack.url(last > 0 ? last - 86_400_000L : 0, now), key);
        if ("401".equals(got[0])) {
            throw new IllegalStateException("Paystack didn't accept the key. Use the secret key (sk_…) from Settings › API Keys.");
        }
        List<Paystack.Payment> payments = Paystack.parse(got[1]);
        CustomerStore store = CustomerStore.of(c);
        Set<String> seen = Paystack.seen(prefs(c).getString(SEEN, ""));
        Paystack.Import r = Paystack.apply(payments, store.all(), seen, now);
        for (Customer x : r.changed) {
            store.put(x);
        }
        Sales sales = CampaignRunner.sales(c);
        for (Paystack.Payment p : r.counted) {
            Sales.Sale s = new Sales.Sale();
            s.at = p.paidAt > 0 ? p.paidAt : now;
            s.amount = p.amount;
            sales.add(s);
        }
        prefs(c).edit().putString(SEEN, Paystack.keep(seen)).putLong(LAST, now).apply();
        return r;
    }

    private static String[] http(String url, String key) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(20_000);
            h.setReadTimeout(30_000);
            h.setRequestProperty("Authorization", "Bearer " + key);
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0 && out.size() < 4_000_000) {
                    out.write(buf, 0, n);
                }
            }
            return new String[] {String.valueOf(code), new String(out.toByteArray(), StandardCharsets.UTF_8)};
        } finally {
            h.disconnect();
        }
    }
}
