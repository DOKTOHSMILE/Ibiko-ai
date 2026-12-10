package ai.ibiko.main;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;

/**
 * What a phone maker's own power saving needs so Ibiko keeps working with the screen off: scheduled posts, WhatsApp
 * replies, long replies. Some makers (Tecno, Infinix, itel and others) freeze apps in the background whatever the app
 * does; only the phone's settings undo that, so Ibiko shows the steps and opens the screens it can.
 */
public final class StayAwake {
    private StayAwake() {
    }

    /** The maker's family, as Ibiko gives steps for it: "transsion" (Tecno, Infinix, itel), "xiaomi", "samsung", or "other". */
    public static String family(String maker) {
        String m = maker == null ? "" : maker.toLowerCase(java.util.Locale.ROOT);
        if (m.contains("tecno") || m.contains("infinix") || m.contains("itel") || m.contains("transsion")) {
            return "transsion";
        }
        if (m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")) {
            return "xiaomi";
        }
        if (m.contains("samsung")) {
            return "samsung";
        }
        return "other";
    }

    /** This phone's family. */
    public static String family() {
        return family(Build.MANUFACTURER);
    }

    /** The steps for the family, one a line, in the order they matter. */
    public static String[] steps(String family) {
        switch (family) {
            case "transsion":
                return new String[]{
                        "Settings › Battery (or Battery Lab) › Battery saving settings: turn off power saving management for Ibiko.",
                        "Phone Master › Toolbox › Auto-start management: allow Ibiko to run in the background.",
                        "Recent apps: pull Ibiko's card down (or tap its arrow) and tap the lock, so clearing recents leaves it.",
                        "Phone Master › Power Marathon: turn off Power Boost.",
                        "Battery › More settings: turn off Screen-off push block, Screen-off sleep and Screen-off scheduled push.",
                        "Turn off Sleep Mode optimization if campaigns post at night: it turns on airplane mode."};
            case "xiaomi":
                return new String[]{
                        "Settings › Apps › Ibiko › Autostart: on.",
                        "Settings › Apps › Ibiko › Battery saver: No restrictions.",
                        "Recent apps: hold Ibiko's card and tap the lock."};
            case "samsung":
                return new String[]{
                        "Settings › Apps › Ibiko › Battery: Unrestricted.",
                        "Settings › Battery › Background usage limits: take Ibiko out of Sleeping and Deep sleeping apps."};
            default:
                return new String[]{
                        "Settings › Apps › Ibiko › Battery: Unrestricted (or not optimized).",
                        "If your phone has its own power saver or auto-start list, allow Ibiko there too."};
        }
    }

    /** True when Android already leaves Ibiko out of battery optimization. */
    public static boolean exempt(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    /** Android's own ask to leave Ibiko out of battery optimization. */
    public static Intent askExempt(Context c) {
        return new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(Uri.parse("package:" + c.getPackageName()));
    }

    /** Ibiko's own page in the phone's app settings (battery, auto-start on some phones). */
    public static Intent appPage(Context c) {
        return new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:" + c.getPackageName()));
    }

    /** The packages of the maker's own power manager, tried in order. */
    static final String[] MANAGERS = {"com.transsion.phonemaster", "com.miui.securitycenter", "com.samsung.android.lool",
            "com.samsung.android.sm"};

    /** The maker's power manager app (Phone Master on Tecno), or null when the phone has none Ibiko knows. */
    public static Intent manager(Context c) {
        for (String p : MANAGERS) {
            try {
                Intent i = c.getPackageManager().getLaunchIntentForPackage(p);
                if (i != null) {
                    return i;
                }
            } catch (RuntimeException ignored) {
                // not visible to Ibiko: try the next
            }
        }
        return null;
    }
}
