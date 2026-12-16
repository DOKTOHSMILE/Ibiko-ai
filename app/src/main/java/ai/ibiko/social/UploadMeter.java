package ai.ibiko.social;

/**
 * How a video's upload is going, from the bytes this app has sent since it started (Android counts them per app, so the
 * page's upload shows up here): how much of the file is up, how fast, and about how long is left. The network's own
 * sign that it is up is its Post button turning on; this says how far along it is while that waits.
 */
public final class UploadMeter {
    /** The video's size in bytes. */
    public final long total;
    /** The bytes the app had sent when the upload started, and when it started. */
    final long startBytes, startAt;
    private volatile long sent, at, lastMove;

    UploadMeter(long total, long startBytes, long startAt) {
        this.total = Math.max(1, total);
        this.startBytes = startBytes;
        this.startAt = startAt;
        this.at = startAt;
        this.lastMove = startAt;
    }

    /** The app's sent-bytes count now (from TrafficStats), at time {@code now}. */
    void read(long appSent, long now) {
        long s = Math.max(0, appSent - startBytes);
        if (s > sent) {
            lastMove = now;
        }
        sent = Math.max(sent, s);
        at = now;
    }

    /** The bytes sent so far (a little more than the file: the page's other traffic counts too). */
    public long sent() {
        return sent;
    }

    /** How much of the video is up, 0 to 1 (kept under 1 until the network says it is done). */
    public float done() {
        return Math.min(0.99f, sent / (float) total);
    }

    /** The speed in bytes a second, over the whole upload so far. */
    public long speed() {
        long ms = Math.max(1, at - startAt);
        return sent * 1000 / ms;
    }

    /** Nothing has been sent for {@code ms}: the line is stuck. */
    public boolean stalled(long now, long ms) {
        return now - lastMove > ms;
    }

    /** "Uploading the video: 4.2 of 12 MB (35%) · 130 KB/s · about 1 minute left". */
    public String words() {
        StringBuilder s = new StringBuilder("Uploading the video: ").append(mb(Math.min(sent, total))).append(" of ")
                .append(mb(total)).append(" (").append(Math.round(done() * 100)).append("%)");
        long v = speed();
        if (v > 0 && at - startAt >= 2000) {
            s.append(" \u00B7 ").append(v >= 1024 * 1024 ? String.format(java.util.Locale.ROOT, "%.1f MB/s", v / 1048576.0)
                    : Math.max(1, v / 1024) + " KB/s");
            long left = Math.max(0, total - sent) / Math.max(1, v);
            if (sent < total) {
                s.append(" \u00B7 ").append(left < 60 ? "about " + Math.max(5, Math.round(left / 5.0) * 5) + " seconds left"
                        : "about " + Math.round(left / 60.0) + (Math.round(left / 60.0) == 1 ? " minute left" : " minutes left"));
            } else {
                s.append(" \u00B7 waiting for ").append("the network to finish it");
            }
        }
        return s.toString();
    }

    static String mb(long bytes) {
        double m = bytes / 1048576.0;
        return m < 10 ? String.format(java.util.Locale.ROOT, "%.1f MB", m) : Math.round(m) + " MB";
    }

    // ------------------------------------------------------------ the upload going on now

    private static volatile UploadMeter now;

    /** The video upload going on now, or null. */
    public static UploadMeter current() {
        UploadMeter m = now;
        if (m != null) {
            m.read(appSent(), System.currentTimeMillis());
        }
        return m;
    }

    /** Starts measuring a video upload of {@code bytes}. */
    static UploadMeter start(long bytes) {
        UploadMeter m = new UploadMeter(bytes, appSent(), System.currentTimeMillis());
        now = m;
        return m;
    }

    static void stop() {
        now = null;
    }

    /** The bytes this app has sent since the phone started (0 where the phone doesn't count them). */
    static long appSent() {
        try {
            long b = android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid());
            return b < 0 ? 0 : b;
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
