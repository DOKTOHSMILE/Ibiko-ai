package ai.ibiko.social;

import android.view.ViewGroup;

/**
 * Where a post can be made on screen: the posting screen ({@code PostingActivity}) lends its frame while it is shown,
 * and {@link SocialPoster} puts the network's page in it instead of a hidden one. A page on screen is the page as the
 * person sees it: drawn and run at full speed, so composers that never open in a hidden page open there, and the
 * person watches every step. Nothing posts on screen unless that screen is open.
 */
public final class PostWindow {
    private static volatile ViewGroup frame;

    private PostWindow() {
    }

    /** The posting screen is showing: posts go in this frame. Main thread. */
    public static void attach(ViewGroup g) {
        frame = g;
    }

    /** The posting screen went away: posts are made in a hidden page again. Main thread. */
    public static void detach(ViewGroup g) {
        if (frame == g) {
            frame = null;
        }
    }

    /** The frame a post is shown in, or null (hidden). */
    static ViewGroup frame() {
        return frame;
    }

    /** True while the posting screen is open. */
    public static boolean open() {
        return frame != null;
    }

    /**
     * An invisible window over the screen for a background post, or null when the person hasn't allowed it. The page is
     * drawn and run as if on screen (composers that wait to be seen open), but it is fully see-through and takes no
     * touch or key, so the person carries on in whatever app they are using. Main thread.
     */
    static ViewGroup ghost(android.content.Context app) {
        try {
            if (!app.getSharedPreferences("ibiko", android.content.Context.MODE_PRIVATE)
                    .getBoolean(ai.ibiko.social.campaign.CampaignRunner.OPEN_TO_POST, false)
                    || !android.provider.Settings.canDrawOverlays(app)) {
                return null;
            }
            android.view.WindowManager wm = app.getSystemService(android.view.WindowManager.class);
            if (wm == null) {
                return null;
            }
            android.util.DisplayMetrics dm = app.getResources().getDisplayMetrics();
            android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(
                    Math.max(720, dm.widthPixels), Math.max(1280, dm.heightPixels),
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
            lp.alpha = 0f; // nothing shows, and Android lets touches pass an overlay this clear
            android.widget.FrameLayout host = new android.widget.FrameLayout(app);
            wm.addView(host, lp);
            return host;
        } catch (RuntimeException e) {
            return null; // not allowed after all: a hidden page, as before
        }
    }

    /** Takes the invisible window away. Main thread. */
    static void unghost(android.content.Context app, ViewGroup host) {
        try {
            android.view.WindowManager wm = app.getSystemService(android.view.WindowManager.class);
            if (wm != null && host != null) {
                wm.removeViewImmediate(host);
            }
        } catch (RuntimeException ignored) {
            // already gone
        }
    }

    private static volatile java.util.function.Consumer<String> watcher;

    /** The posting screen follows each stage of the page (main thread); null to stop. */
    public static void watch(java.util.function.Consumer<String> w) {
        watcher = w;
    }

    /** A stage of the page, for the posting screen's steps. Main thread. */
    static void report(String stage) {
        java.util.function.Consumer<String> w = watcher;
        if (w != null) {
            w.accept(stage);
        }
    }

    /** The steps shown while posting. */
    public static final String[] STEPS = {"Opening", "Picture", "Words in", "Posted"};

    /** The post going out now carries a video (it uploads, and can take minutes on slow data). */
    public static volatile boolean video;

    /** Step {@code i}'s name: "Video" in place of "Picture" for a video post. */
    public static String step(int i) {
        return i == 1 && video ? "Video" : STEPS[i];
    }

    /** How many of {@link #STEPS} are done at a stage of the page. */
    public static int done(String stage) {
        String s = stage == null ? "" : stage;
        switch (s) {
            case "done":
                return 4;
            case "clicked": case "checking": case "disabled": case "nobutton":
                return 3;
            case "imgopen": case "imgwait": case "imgset": case "imgload": case "imgcheck":
                return 1; // the picture going in (or gone missing): the words come after it
            case "imgready": case "typing":
                return 2;
            case "": case "waiting": case "opening": case "offline": case "signedout": case "nowebview":
                return 0;
            default:
                return 3; // the picture and the words are in; tags or Post next
        }
    }

    /** What to say while a stage is under way, or null to leave the line that is already there. */
    public static String saying(String stage) {
        String s = stage == null ? "" : stage;
        switch (s) {
            case "imgopen": case "imgwait": case "imgset": case "imgload": case "imgcheck":
                return video ? "Adding the video…" : "Adding the picture…";
            case "disabled":
                return video ? "Uploading the video… this takes longer on slow data; keep the app open." : null;
            case "imgready": case "typing": case "retyped": case "typed": case "tagging": case "tagsdone":
                return "Putting the words in…";
            case "clicked": case "checking":
                return "Pressing Post…";
            case "done":
                return "Posted.";
            default:
                return null;
        }
    }
}
