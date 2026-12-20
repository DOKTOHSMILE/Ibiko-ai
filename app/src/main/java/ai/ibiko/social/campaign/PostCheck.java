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
     * The post's words, in order, as runs split where a link or a mention was: pages show those differently (a short
     * link, a person's name), so the words between them are compared word for word and a short gap is allowed there.
     * Hashtags stay as words (pages show "#gas" as "gas" once plain).
     */
    static java.util.List<String[]> runs(String text) {
        java.util.List<String[]> out = new java.util.ArrayList<String[]>();
        for (String part : (text == null ? "" : text).split("(?i)(?:\\b(?:https?://|www\\.)\\S+|@\\w+)")) {
            String w = Results.plain(part);
            if (!w.isEmpty()) {
                out.add(w.split(" "));
            }
        }
        return out;
    }

    /**
     * Where a post's box ends on the page: the reader closes each post's text with its LINK line, and keeps at most
     * 700 characters of it, so a long post's words stop there and the next post's begin.
     */
    static final String END = "\u2063end";

    /** The page's words, a LINK line marking where one post's box ends ({@link #END}). */
    static String[] pageWords(String page) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (String line : page.split("\n")) {
            if (line.trim().regionMatches(true, 0, "LINK ", 0, 5)) {
                out.add(END);
                continue;
            }
            String w = Results.plain(line);
            if (!w.isEmpty()) {
                java.util.Collections.addAll(out, w.split(" "));
            }
        }
        return out.toArray(new String[0]);
    }

    /** At most this many words of the page between two runs, where a link or mention stood. */
    static final int GAP = 8;
    /** A page that cuts a post short ("… See more") must still show this many of its words, word for word. */
    static final int CUT_AT_LEAST = 5;

    /** Where a page cuts a post short: "see more", "show more", "read more", "more", the end of its box, or the page's end. */
    static boolean cut(String[] shown, int j) {
        if (j >= shown.length) {
            return true;
        }
        String w = shown[j];
        if ("more".equals(w) || END.equals(w)) {
            return true;
        }
        return ("see".equals(w) || "show".equals(w) || "read".equals(w)) && j + 1 < shown.length && "more".equals(shown[j + 1]);
    }

    /**
     * Whether the post is on the page word for word, starting at {@code at}: every word of every run in order, a run
     * following the one before within {@link #GAP} words. A page that cuts the post short counts when all it shows
     * matches (a last word may be cut mid-way) and it shows at least {@link #CUT_AT_LEAST} words.
     */
    static boolean matchesAt(String[] shown, int at, java.util.List<String[]> runs) {
        int j = at, matched = 0;
        for (int r = 0; r < runs.size(); r++) {
            String[] run = runs.get(r);
            if (r > 0) {
                // the next run starts within the gap a link or mention left
                int start = -1;
                for (int g = j; g <= Math.min(shown.length - 1, j + GAP); g++) {
                    if (shown[g].equals(run[0]) || run.length == 1 && cutWord(shown, g, run[0])) {
                        start = g;
                        break;
                    }
                }
                if (start < 0) {
                    return matched >= CUT_AT_LEAST && cut(shown, j);
                }
                j = start;
            }
            for (String w : run) {
                if (j < shown.length && shown[j].equals(w)) {
                    j++;
                    matched++;
                    continue;
                }
                if (matched >= CUT_AT_LEAST && (cut(shown, j) || cutWord(shown, j, w))) {
                    return true; // the page cut the post here; everything it showed matched
                }
                return false; // a different word: another post, or this one changed
            }
        }
        return true;
    }

    /** A word cut mid-way by the page ("deliv" for "delivered"), with the page's "see more" (or its end) after it. */
    static boolean cutWord(String[] shown, int j, String want) {
        return j < shown.length && shown[j].length() < want.length() && want.startsWith(shown[j]) && cut(shown, j + 1);
    }

    /**
     * Whether a page shows the post, compared word for word with the whole post (not just its opening, so a post that
     * starts like another isn't taken for it): TRUE when it's there, FALSE when the page was read and it isn't, null
     * when the page wasn't really read (a refusal, a sign-in wall, next to nothing) or the post is too short to tell.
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
        java.util.List<String[]> runs = runs(text);
        int letters = 0;
        for (String[] r : runs) {
            letters += String.join(" ", r).length();
        }
        if (runs.isEmpty() || letters < 12) {
            return null; // too few words to tell this post from any other
        }
        return at(pageWords(p), runs) >= 0 ? Boolean.TRUE : Boolean.FALSE;
    }

    /** Where on the page's words the post starts, word for word; -1 when it isn't there. */
    static int at(String[] shown, java.util.List<String[]> runs) {
        String first = runs.get(0)[0];
        for (int i = 0; i < shown.length; i++) {
            if (shown[i].equals(first) && matchesAt(shown, i, runs)) {
                return i;
            }
        }
        return -1;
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
        int at = line(lines, runs(text));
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

    /** The line on which the post (matched word for word) starts; -1 when it isn't on the page. */
    static int line(String[] lines, java.util.List<String[]> runs) {
        if (runs.isEmpty()) {
            return -1;
        }
        java.util.List<Integer> owner = new java.util.ArrayList<Integer>();
        java.util.List<String> words = new java.util.ArrayList<String>();
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().regionMatches(true, 0, "LINK ", 0, 5)) {
                words.add(END);
                owner.add(i);
                continue;
            }
            String w = Results.plain(lines[i]);
            if (w.isEmpty()) {
                continue;
            }
            for (String x : w.split(" ")) {
                words.add(x);
                owner.add(i);
            }
        }
        int start = at(words.toArray(new String[0]), runs);
        return start < 0 ? -1 : owner.get(start);
    }

    static final String PREFS = "ibiko_post_check";

    /**
     * Keeps the profile a post's link names (the X handle in "https://x.com/handle/status/1", the Facebook profile in
     * "story.php?story_fbid=1&id=7" or "facebook.com/name/posts/1"), so later checks read that account's own profile.
     */
    public static void remember(Context c, String accountId, String url) {
        if (c == null || accountId == null) {
            return;
        }
        String h = handle(url), fb = facebookProfile(url);
        android.content.SharedPreferences.Editor e = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (!h.isEmpty()) {
            e.putString("x_" + accountId, h);
        }
        if (fb != null) {
            e.putString("fb_" + accountId, fb);
        }
        e.apply();
    }

    static final String FACEBOOK_ME = "https://m.facebook.com/me";
    private static final java.util.Set<String> NOT_PROFILES = new java.util.HashSet<String>(java.util.Arrays.asList(
            "story.php", "permalink.php", "photo.php", "profile.php", "groups", "watch", "reel", "share", "events",
            "marketplace", "home.php", "login", "me", "pages", "hashtag", "photo", "video", "videos"));

    /** The Facebook profile a post link names, as an m.facebook.com address; null when it names none. */
    static String facebookProfile(String url) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^https://(?:[a-z]+\\.)?facebook\\.com/(?:story|permalink)\\.php\\?(?:.*&)?id=(\\d+)").matcher(url == null ? "" : url);
        if (m.find()) {
            return "https://m.facebook.com/profile.php?id=" + m.group(1);
        }
        m = java.util.regex.Pattern.compile("^https://(?:[a-z]+\\.)?facebook\\.com/([A-Za-z0-9.]{3,50})/(?:posts|videos|photos)/")
                .matcher(url == null ? "" : url);
        return m.find() && !NOT_PROFILES.contains(m.group(1).toLowerCase(java.util.Locale.ROOT))
                ? "https://m.facebook.com/" + m.group(1) : null;
    }

    /**
     * The account's own profile link, where its posts show newest first: on X the handle from an earlier post's link
     * or the account's username; on Facebook the profile an earlier post's link named, the account's username, or the
     * network's own "my profile" page. Null on X when no handle is known (then its words are searched for).
     */
    static String profile(Context c, Platform p, String accountId) {
        String label = "";
        if (c != null && accountId != null) {
            ai.ibiko.social.SocialAccounts.Account a = SocialWeb.accounts(c).get(accountId);
            label = a == null || a.label == null ? "" : a.label.trim();
        }
        if (p == Platform.X) {
            String h = handleOf(c, accountId);
            if (h.isEmpty() && label.matches("@?[A-Za-z0-9_]{1,15}")) {
                h = label.replaceFirst("^@", "");
            }
            return h.isEmpty() ? null : "https://x.com/" + h;
        }
        String kept = c == null || accountId == null ? ""
                : c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("fb_" + accountId, "");
        if (!kept.isEmpty()) {
            return kept;
        }
        if (label.matches("[A-Za-z0-9.]{5,50}") && !NOT_PROFILES.contains(label.toLowerCase(java.util.Locale.ROOT))) {
            return "https://m.facebook.com/" + label;
        }
        return FACEBOOK_ME;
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
        String profile = profile(c, p, accountId);
        if (profile != null) {
            return profile.replace("https://m.facebook.com/", "https://www.facebook.com/");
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
     * Looks once, on the account's own profile link, comparing the whole post word for word. On Facebook a username or
     * remembered profile that doesn't show it is followed by the "my profile" page (a post can land on either). On X
     * with no handle known, an exact-words search; missing from that search is not proof (X shows new posts there
     * late, some not at all).
     */
    static Seen look(Context c, Platform p, String text, String accountId) {
        String net = p == Platform.X ? "x" : "facebook";
        String profile = profile(c, p, accountId);
        if (profile != null) {
            Seen s = seen(SocialWeb.open(c, profile, 12000), text, net);
            if (s.yes()) {
                if (s.url != null) {
                    remember(c, accountId, s.url);
                }
                return s;
            }
            if (p == Platform.X || FACEBOOK_ME.equals(profile)) {
                return s;
            }
            Seen me = seen(SocialWeb.open(c, FACEBOOK_ME, 12000), text, net);
            if (me.yes()) {
                if (me.url != null) {
                    remember(c, accountId, me.url);
                }
                return me;
            }
            return s.no() && me.no() ? s : new Seen(null, null); // missing only where it was read is no proof
        }
        Seen s = seen(SocialWeb.search(c, Platform.X, "\"" + words(text) + "\"", 9000), text, net);
        if (s.yes() && s.url != null) {
            remember(c, accountId, s.url);
        }
        return s.no() ? new Seen(null, null) : s;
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
