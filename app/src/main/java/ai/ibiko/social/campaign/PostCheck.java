package ai.ibiko.social.campaign;

import android.content.Context;
import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialWeb;

/**
 * Checks that a post really is on the network after Ibiko pressed Post: the composer going quiet is not proof, so
 * the post is looked for where the world sees it (the account's own Facebook timeline; an exact-words search on
 * X). Found, not found, or not known (the page couldn't be read). Call it with the posting account in use, off the
 * main thread.
 */
public final class PostCheck {
    /** First look after this long (a new post takes a moment to show), then once more after {@link #AGAIN_MS}. */
    static final long FIRST_MS = 20_000, AGAIN_MS = 40_000;

    private PostCheck() {
    }

    /** The words to look for: the post's opening, without links, tags or mentions (pages show those differently). */
    static String words(String text) {
        String t = (text == null ? "" : text).replaceAll("(?i)\\b(?:https?://|www\\.)\\S+", " ")
                .replaceAll("[#@]\\w+", " ").replaceAll("\\s+", " ").trim();
        String[] w = t.split(" ");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < w.length && i < 8; i++) {
            s.append(i == 0 ? "" : " ").append(w[i]);
        }
        return s.toString();
    }

    /**
     * Whether a page shows the post: TRUE when its opening words are there, FALSE when the page was read and they
     * aren't, null when the page wasn't really read (a refusal, a sign-in wall, next to nothing).
     */
    static Boolean found(String page, String text, String network) {
        if (page == null) {
            return null;
        }
        String p = page.trim();
        String net = "x".equals(network) ? "X" : "Facebook";
        if (p.length() < 200 || p.startsWith(net + ":") || p.startsWith(net + " is switched off")) {
            return null; // not read: nothing to say either way
        }
        String want = Results.plain(words(text));
        if (want.length() < 12) {
            return null; // too few words to tell this post from any other
        }
        String shown = Results.plain(p);
        if (shown.contains(want)) {
            return Boolean.TRUE;
        }
        // a page may cut a long opening: the first five words are still telling
        String[] w = want.split(" ");
        if (w.length > 5) {
            StringBuilder five = new StringBuilder();
            for (int i = 0; i < 5; i++) {
                five.append(i == 0 ? "" : " ").append(w[i]);
            }
            if (five.length() >= 16 && shown.contains(five.toString())) {
                return Boolean.TRUE;
            }
        }
        return Boolean.FALSE;
    }

    /** What a look found: whether the post is there (null: not known), and its address when the page showed one. */
    public static final class Seen {
        public final Boolean found;
        public final String url;

        public Seen(Boolean found, String url) {
            this.found = found;
            this.url = url;
        }

        public boolean yes() {
            return Boolean.TRUE.equals(found);
        }

        public boolean no() {
            return Boolean.FALSE.equals(found);
        }
    }

    /** As {@link #found}, with the post's own address: the post link on the page nearest after its words. */
    static Seen seen(String page, String text, String network) {
        Boolean f = found(page, text, network);
        return new Seen(f, Boolean.TRUE.equals(f) ? link(page, text, network) : null);
    }

    /** The address of the post whose words are {@code text}, from the page's {@code LINK} lines; null when none. */
    static String link(String page, String text, String network) {
        String[] lines = page.split("\n");
        String[] w = Results.plain(words(text)).split(" ");
        StringBuilder head = new StringBuilder();
        for (int i = 0; i < w.length && i < 4; i++) {
            head.append(i == 0 ? "" : " ").append(w[i]);
        }
        String want = head.toString();
        int at = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].trim().regionMatches(true, 0, "LINK ", 0, 5) && Results.plain(lines[i]).contains(want)) {
                at = i;
                break;
            }
        }
        if (at < 0) {
            return null;
        }
        boolean x = "x".equals(network);
        String best = null;
        // the post's own link comes with it, usually just after its words (its time stamp), sometimes before
        for (int d = 0; d <= 14 && best == null; d++) {
            for (int i : new int[]{at + d, at - d}) {
                if (i < 0 || i >= lines.length) {
                    continue;
                }
                String l = lines[i].trim();
                if (!l.regionMatches(true, 0, "LINK ", 0, 5)) {
                    continue;
                }
                String u = l.substring(5).trim().replaceAll("[).,]+$", "");
                boolean post = x ? u.matches("https://(?:x|twitter|mobile\\.twitter)\\.com/[^/]+/status/\\d+.*")
                        : ai.ibiko.social.SocialPage.postLink(u);
                if (post && u.startsWith("https://")) {
                    best = x ? u.replaceAll("(/status/\\d+).*$", "$1").replace("mobile.twitter.com", "x.com")
                            .replace("twitter.com", "x.com") : u;
                    break;
                }
            }
        }
        return best;
    }

    static final String PREFS = "ibiko_post_check";

    /** Keeps the X handle in a post's link ("https://x.com/handle/status/1"), so later checks read that profile. */
    public static void remember(Context c, String accountId, String url) {
        String h = handle(url);
        if (c != null && accountId != null && !h.isEmpty()) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("x_" + accountId, h).apply();
        }
    }

    /** The handle in an X post link, or "". */
    static String handle(String url) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^https://(?:x|twitter|mobile\\.twitter)\\.com/([A-Za-z0-9_]{1,15})/status/\\d+").matcher(url == null ? "" : url);
        return m.find() && !"i".equals(m.group(1)) ? m.group(1) : "";
    }

    static String handleOf(Context c, String accountId) {
        return c == null || accountId == null ? "" : c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("x_" + accountId, "");
    }

    /**
     * Where to look for a post whose own link isn't known: the X profile when its handle is known, else an X search
     * for its words (newest first); on Facebook the person's own timeline.
     */
    public static String whereToLook(Context c, Platform p, String text, String accountId) {
        if (p != Platform.X) {
            return "https://www.facebook.com/me";
        }
        String handle = handleOf(c, accountId);
        if (!handle.isEmpty()) {
            return "https://x.com/" + handle;
        }
        try {
            return "https://x.com/search?f=live&q=" + java.net.URLEncoder.encode("\"" + words(text) + "\"", "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return "https://x.com/home";
        }
    }

    /** Looks once without knowing the account: as {@link #look(Context, Platform, String, String)}. */
    static Seen look(Context c, Platform p, String text) {
        return look(c, p, text, null);
    }

    /**
     * Looks once: the account's timeline (Facebook); on X the account's own profile when its handle is known (a post
     * missing there is really missing), else an exact-words search.
     */
    static Seen look(Context c, Platform p, String text, String accountId) {
        String handle = p == Platform.X ? handleOf(c, accountId) : "";
        if (!handle.isEmpty()) {
            return seen(SocialWeb.open(c, "https://x.com/" + handle, 12000), text, "x");
        }
        String page = p == Platform.X
                ? SocialWeb.search(c, Platform.X, "\"" + words(text) + "\"", 9000)
                : SocialWeb.open(c, "https://m.facebook.com/me", 12000);
        Seen s = seen(page, text, p == Platform.X ? "x" : "facebook");
        if (p == Platform.X && s.yes() && s.url != null) {
            remember(c, accountId, s.url);
        }
        if (p == Platform.X && s.no()) {
            // X's search shows a new post minutes later, and some accounts' posts not at all: missing from it is not
            // proof the post didn't go; it stays "posted, not checked yet" and is looked for again later
            return new Seen(null, null);
        }
        return s;
    }

    /** Looks after a short wait, and once more if it wasn't there yet. */
    public static Seen verify(Context c, Platform p, String text) {
        return verify(c, p, text, null);
    }

    /** As above, for the account that posted. */
    public static Seen verify(Context c, Platform p, String text, String accountId) {
        Seen seen = new Seen(null, null);
        long[] waits = {FIRST_MS, AGAIN_MS};
        for (long w : waits) {
            try {
                Thread.sleep(w);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return seen;
            }
            Seen now = look(c, p, text, accountId);
            if (now.yes()) {
                return now;
            }
            seen = now.found == null ? seen : now;
        }
        return seen;
    }
}
