package ai.ibiko.mesh;

import java.util.Locale;

/** What a watching Ibiko reports and when it raises an alert: low battery off the charger, or a hot phone. Pure Java. */
public final class Watch {
    private Watch() {
    }

    static final int LOW = 15;
    static final float HOT = 45f;

    static boolean low(int pct, boolean charging) {
        return pct >= 0 && pct <= LOW && !charging;
    }

    static boolean hot(float celsius) {
        return celsius >= HOT;
    }

    static String reading(int pct, float celsius, boolean charging) {
        return (pct < 0 ? "battery unknown" : "battery " + pct + "%") + (charging ? " charging" : "")
                + String.format(Locale.ROOT, ", %.0f°C", celsius);
    }

    /** The alert to raise now, or null: each is raised once until it clears. */
    static String alert(int pct, float celsius, boolean charging, boolean lowSaid, boolean hotSaid) {
        if (low(pct, charging) && !lowSaid) {
            return "Battery low (" + pct + "%) and not charging. This Ibiko may go quiet soon.";
        }
        if (hot(celsius) && !hotSaid) {
            return String.format(Locale.ROOT, "Running hot (%.0f°C).", celsius);
        }
        return null;
    }
}
