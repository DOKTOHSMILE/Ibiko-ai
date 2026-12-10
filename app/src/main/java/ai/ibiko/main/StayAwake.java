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

    /** The maker's family, as Ibiko gives steps for it: "transsion" (Tecno, Infinix, itel), "xiaomi", "samsung", etc., or "other". */
    public static String family(String maker) {
        String m = maker == null ? "" : maker.toLowerCase(java.util.Locale.ROOT);
        String[][] names = {
                {"transsion", "tecno", "infinix", "itel", "transsion"},
                {"xiaomi", "xiaomi", "redmi", "poco"},
                {"samsung", "samsung"},
                {"oneplus", "oneplus"},
                {"oppo", "oppo", "realme"},
                {"vivo", "vivo", "iqoo"},
                {"huawei", "huawei", "honor"},
                {"motorola", "motorola", "lenovo"},
                {"asus", "asus"},
                {"sony", "sony"},
                {"meizu", "meizu"},
                {"rugged", "ulefone", "rugone", "blackview", "oukitel", "doogee", "unihertz", "wiko"},
                {"nokia", "nokia", "hmd"},
                {"pixel", "google"}};
        for (String[] f : names) {
            for (int i = 1; i < f.length; i++) {
                if (m.contains(f[i])) {
                    return f[0];
                }
            }
        }
        return "other";
    }

    /** This phone's family. */
    public static String family() {
        return family(Build.MANUFACTURER);
    }

    /** What to call the phone's family in the steps' heading. */
    public static String label(String family) {
        switch (family) {
            case "transsion": return "Tecno, Infinix and itel phones";
            case "xiaomi": return "Xiaomi, Redmi and POCO phones";
            case "samsung": return "Samsung phones";
            case "oneplus": return "OnePlus phones";
            case "oppo": return "Oppo and realme phones";
            case "vivo": return "Vivo and iQOO phones";
            case "huawei": return "Huawei and Honor phones";
            case "motorola": return "Motorola and Lenovo phones";
            case "asus": return "Asus phones";
            case "sony": return "Sony phones";
            case "meizu": return "Meizu phones";
            case "rugged": return "This phone";
            case "nokia": return "Nokia phones";
            case "pixel": return "Pixel phones";
            default: return "This phone";
        }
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
                        "Settings › Apps › Manage apps › Ibiko › Autostart: on.",
                        "Settings › Apps › Manage apps › Ibiko › Battery saver: No restrictions.",
                        "Recent apps: hold Ibiko's card and tap the lock.",
                        "Security app › Battery › App battery saver: Ibiko on No restrictions."};
            case "samsung":
                return new String[]{
                        "Settings › Apps › Ibiko › Battery: Unrestricted.",
                        "Settings › Battery › Background usage limits: take Ibiko out of Sleeping apps and Deep sleeping apps, and add it to Never sleeping apps.",
                        "Turn off Put unused apps to sleep there too.",
                        "Recent apps: tap Ibiko's icon › Keep open."};
            case "oneplus":
                return new String[]{
                        "Settings › Apps › Ibiko › Battery usage: Allow background activity on, or Optimize battery use off.",
                        "Settings › Battery › Battery optimization › Ibiko: Don't optimize.",
                        "Turn off Advanced optimization / Sleep standby optimization in Battery settings.",
                        "Recent apps: tap Ibiko's menu › Lock."};
            case "oppo":
                return new String[]{
                        "Settings › Apps › Ibiko › Battery usage: Allow background activity and Allow auto launch on.",
                        "Settings › Battery › More settings: turn off Optimize battery use for Ibiko and Sleep standby optimization.",
                        "Phone Manager › Privacy permissions › Startup manager: allow Ibiko.",
                        "Recent apps: tap Ibiko's menu › Lock."};
            case "vivo":
                return new String[]{
                        "Settings › Battery › Background power consumption management (or High background power consumption): allow Ibiko.",
                        "i Manager › App manager › Autostart manager: allow Ibiko.",
                        "Recent apps: pull Ibiko's card down to lock it."};
            case "huawei":
                return new String[]{
                        "Settings › Battery › App launch › Ibiko: Manage manually, and turn on Auto-launch, Secondary launch and Run in background.",
                        "Settings › Apps › Ibiko › Battery: turn off Power-intensive prompt; Keep running after screen off: on.",
                        "Recent apps: pull Ibiko's card down to lock it."};
            case "motorola":
                return new String[]{
                        "Settings › Apps › Ibiko › Battery: Unrestricted (or Optimize off).",
                        "Settings › Apps › Ibiko › Mobile data: Background data on.",
                        "Turn off Adaptive battery under Settings › Battery if posts still stop."};
            case "asus":
                return new String[]{
                        "Mobile Manager › PowerMaster › Auto-start manager: allow Ibiko.",
                        "Settings › Battery › PowerMaster: turn off Auto-deny apps from auto starting and Clean up in suspend.",
                        "Settings › Apps › Ibiko › Battery: Unrestricted."};
            case "sony":
                return new String[]{
                        "Settings › Battery › STAMINA mode: off, or add Ibiko to its exceptions.",
                        "Settings › Apps › Ibiko › Battery: Unrestricted."};
            case "meizu":
                return new String[]{
                        "Security › Permissions › Background management: Ibiko on Allow background running.",
                        "Settings › Battery › Power saving: take Ibiko out of Sleep / App freezing."};
            case "rugged":
                return new String[]{
                        "Settings › Apps › Ibiko › Battery: Unrestricted.",
                        "System manager or Intelligent assistant › Background management or Auto-start: allow Ibiko.",
                        "Turn off Duraspeed (if your phone has it) or add Ibiko to its list.",
                        "Recent apps: lock Ibiko's card."};
            case "nokia":
            case "pixel":
                return new String[]{
                        "Settings › Apps › Ibiko › App battery usage: Unrestricted.",
                        "Settings › Battery › Adaptive Battery: off, if posts still stop with the screen off."};
            default:
                return new String[]{
                        "Settings › Apps › Ibiko › Battery: Unrestricted (or not optimized).",
                        "If your phone has its own power saver, auto-start or background app list, allow Ibiko there too.",
                        "Recent apps: lock Ibiko's card if your phone offers a lock."};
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
            "com.samsung.android.sm", "com.coloros.safecenter", "com.oplus.safecenter", "com.iqoo.secure",
            "com.vivo.permissionmanager", "com.huawei.systemmanager", "com.hihonor.systemmanager", "com.asus.mobilemanager",
            "com.meizu.safe"};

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

    /** Makers whose own power saving pauses apps beyond Android's battery optimization. */
    static final java.util.Set<String> STRICT = new java.util.HashSet<String>(java.util.Arrays.asList("transsion", "xiaomi",
            "samsung", "oneplus", "oppo", "vivo", "huawei", "asus", "meizu", "rugged"));

    /** Whether the maker pauses apps beyond Android's battery optimization. */
    public static boolean strict(String family) {
        return STRICT.contains(family);
    }

    /**
     * Whether to ask when a campaign starts: Android still holds Ibiko back, or the maker has its own saver and Ibiko
     * hasn't asked yet, or posts came late since it last asked.
     */
    public static boolean shouldAsk(boolean exempt, String family, long askedAt, long lateToldAt) {
        if (askedAt == 0) {
            return !exempt || STRICT.contains(family);
        }
        return lateToldAt > askedAt;
    }

    /** When a campaign starts: says the phone may pause its posts, and offers the steps for this phone. */
    public static void askOnStart(final android.app.Activity a) {
        android.content.SharedPreferences p = a.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        String family = family();
        if (!shouldAsk(exempt(a), family, p.getLong("stay_asked", 0), p.getLong("late_told", 0))) {
            return;
        }
        p.edit().putLong("stay_asked", System.currentTimeMillis()).apply();
        String who = "other".equals(family) ? "Your phone" : label(family);
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("Keep posts on time")
                .setMessage(who + " can pause Ibiko in the background, and then posts and WhatsApp replies wait until you"
                        + " open Ibiko again. A few settings stop that.")
                .setPositiveButton("Show me how", (d, w) -> a.startActivity(
                        new Intent(a, ai.ibiko.chat.ui.SettingsWorkActivity.class)))
                .setNegativeButton("Later", null)
                .show();
    }
}
