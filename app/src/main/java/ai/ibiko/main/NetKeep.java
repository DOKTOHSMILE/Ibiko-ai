package ai.ibiko.main;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.os.PowerManager;

/**
 * Keeps Ibiko online while it works minimised: lead finding runs under the one running notification
 * ({@link KeepAlive}), which keeps the app in front of the system's freezing and its network on (Wi-Fi or mobile
 * data) until the work ends. Also tells what on the phone would still cut Ibiko off in the background: Data Saver
 * blocking its background data, or battery saving freezing it.
 */
public final class NetKeep {
    private NetKeep() {
    }

    /** Runs {@code work} kept online: the running notification shows {@code title} while it runs. Not the main thread. */
    public static void run(Context c, String key, String title, Runnable work) {
        Context app = c.getApplicationContext();
        KeepAlive.status(app, key, title, "Ibiko stays online while it is minimised.", -1);
        try {
            work.run();
        } finally {
            KeepAlive.done(app, key);
        }
    }

    /** What would cut Ibiko off in the background now: "data", "battery", or "" when nothing. */
    public static String blocked(Context c) {
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            if (cm != null && cm.getRestrictBackgroundStatus() == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) {
                return "data";
            }
            PowerManager pm = c.getSystemService(PowerManager.class);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(c.getPackageName())) {
                return "battery";
            }
        } catch (RuntimeException ignored) {
            // can't be told: say nothing
        }
        return "";
    }

    /** The card's words for {@link #blocked}. */
    public static String why(String blocked) {
        return "data".equals(blocked)
                ? "Data Saver is blocking Ibiko's data in the background, so lead finding stops when you minimise it. Allow"
                        + " Ibiko unrestricted data to keep it online."
                : "Battery saving can freeze Ibiko when it is minimised and cut its connection. Let Ibiko run in the"
                        + " background to keep lead finding online.";
    }

    /** Opens the phone's screen that lifts {@link #blocked}. */
    public static void fix(Activity a, String blocked) {
        Intent i = "data".equals(blocked)
                ? new Intent(android.provider.Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS)
                : new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        i.setData(android.net.Uri.parse("package:" + a.getPackageName()));
        try {
            a.startActivity(i);
        } catch (RuntimeException e) {
            try {
                a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.parse("package:" + a.getPackageName())));
            } catch (RuntimeException ignored) {
                // no settings screen
            }
        }
    }
}
