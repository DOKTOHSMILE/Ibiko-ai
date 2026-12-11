package ai.ibiko.main;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import java.util.HashSet;
import java.util.Set;

/**
 * Asks for permission to show notifications: once when the app is first opened, and again whenever something that
 * needs them starts (a campaign, a download) while they are off. Each ask says why. When Android won't show its own
 * prompt any more (declined twice, or turned off in Settings), the ask opens Ibiko's notification settings instead.
 */
public final class NotifyAsk {
    public static final int REQUEST = 22;
    private static final String ASKED = "notify_asked", FIRST = "notify_first_asked";
    /** Reasons already asked about while the app runs: the same thing doesn't ask twice in a row. */
    private static final Set<String> SHOWN = new HashSet<String>();

    private NotifyAsk() {
    }

    private static boolean granted(Context c) {
        return c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Whether Ibiko can show notifications now (the permission, and not switched off in Settings). */
    public static boolean allowed(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        return granted(c) && (nm == null || nm.areNotificationsEnabled());
    }

    /** The first time the app opens (a new install): the ask, with what notifications are for. */
    public static void onFirstStart(Activity a) {
        if (a == null || "robolectric".equals(android.os.Build.FINGERPRINT)) {
            return;
        }
        SharedPreferences p = a.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        if (p.getBoolean(FIRST, false)) {
            return;
        }
        p.edit().putBoolean(FIRST, true).apply();
        ask(a, "Ibiko tells you when a campaign post goes out or needs you, when a download finishes, and when a reply is"
                + " ready while you're in another app.");
    }

    /** Something that needs notifications is starting: asked when they are off, saying {@code why}. */
    public static void ask(Activity a, String why) {
        if (a == null || a.isFinishing() || a.isDestroyed() || allowed(a) || "robolectric".equals(android.os.Build.FINGERPRINT)) {
            return;
        }
        synchronized (SHOWN) {
            if (!SHOWN.add(why)) {
                return;
            }
        }
        final SharedPreferences p = a.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        boolean askedBefore = p.getBoolean(ASKED, false);
        boolean prompt = !granted(a) && (!askedBefore || a.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS));
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(a)
                .setTitle(prompt ? "Allow notifications?" : "Notifications are off")
                .setNegativeButton("Not now", null);
        if (prompt) {
            b.setMessage(why).setPositiveButton("Allow", (d, w) -> {
                p.edit().putBoolean(ASKED, true).apply();
                a.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST);
            });
        } else {
            // Android no longer shows its own prompt: the switch is in Ibiko's notification settings
            b.setMessage(why + "\n\nTurn them on in Settings › Notifications for Ibiko.").setPositiveButton("Open settings", (d, w) -> {
                try {
                    a.startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
                } catch (RuntimeException e) {
                    a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", a.getPackageName(), null)));
                }
            });
        }
        try {
            b.show();
        } catch (RuntimeException e) {
            // the screen went away meanwhile: asked again next time
            synchronized (SHOWN) {
                SHOWN.remove(why);
            }
        }
    }
}
