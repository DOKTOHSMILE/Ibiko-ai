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
                return "Adding the picture…";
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
