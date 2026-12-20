package ai.ibiko.social;

import ai.ibiko.brain.MiniJson;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Posts through the networks' official APIs, the way Buffer, Hootsuite and Meta Business Suite do: a Facebook Page
 * through the Graph API, X through API v2. Nothing is drawn on screen and the network hands back the post's own id, so
 * its link is exact. The keys are the owner's, typed in Settings and sealed with the phone's Keystore; when they are
 * missing or the network refuses, the caller posts through the web page as before.
 */
public final class ApiPoster {
    static final String PREFS = "ibiko_api_post";
    public static final String FB_PAGE = "fb_page", FB_TOKEN = "fb_token", X_TOKEN = "x_token";
    /** The owner's Meta app (its ID, and its secret sealed): lets a short-lived key become one that doesn't run out. */
    public static final String FB_APP = "fb_app", FB_SECRET = "fb_secret";
    /** Whether the saved Facebook key is known to be the Page's own token. */
    static final String FB_IS_PAGE = "fb_is_page";
    /** The Instagram professional account linked to the Page (found with the Page's key), and its handle. */
    static final String IG_USER = "ig_user", IG_NAME = "ig_name";
    static final String GRAPH_VIDEO = "https://graph-video.facebook.com/v21.0/";
    /** The Threads API's key (from the Meta app's Threads use case) and the account's handle. */
    public static final String THREADS_TOKEN = "threads_token";
    static final String THREADS_NAME = "threads_name", THREADS_API = "https://graph.threads.net/v1.0/";
    static final String GRAPH = "https://graph.facebook.com/v21.0/", X_API = "https://api.x.com/2/";
    /** Chunked upload. A file sent as one photo, or all at once, is what X refuses. */
    static final String X_UPLOAD = "https://api.x.com/2/media/upload";

    /** What the network said: posted (with the post's link), or why not. */
    public static final class Sent {
        public final boolean ok;
        public final String url, why;

        Sent(boolean ok, String url, String why) {
            this.ok = ok;
            this.url = url;
            this.why = why;
        }
    }

    private ApiPoster() {
    }

    /** Saves the owner's keys (a token sealed; an empty value removes it). */
    public static void save(android.content.Context c, String fbPage, String fbToken, String xToken) {
        android.content.SharedPreferences.Editor e = c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit();
        e.putString(FB_PAGE, fbPage == null ? "" : fbPage.trim());
        if (fbToken != null) {
            e.putString(FB_TOKEN, fbToken.trim().isEmpty() ? "" : ai.ibiko.llm.ProviderStore.seal(fbToken.trim()));
            e.putBoolean(FB_IS_PAGE, false); // a new key is checked once: a personal token is swapped for the Page's
        }
        if (xToken != null) {
            e.putString(X_TOKEN, xToken.trim().isEmpty() ? "" : ai.ibiko.llm.ProviderStore.seal(xToken.trim()));
        }
        e.apply();
    }

    /** Saves the Threads key (sealed; null keeps it, "" removes it). */
    public static void saveThreads(android.content.Context c, String token) {
        if (token != null) {
            c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
                    .putString(THREADS_TOKEN, token.trim().isEmpty() ? "" : ai.ibiko.llm.ProviderStore.seal(token.trim())).apply();
        }
    }

    /** Saves the owner's Meta app ID and secret (the secret sealed; null keeps what is saved, "" removes it). */
    public static void saveApp(android.content.Context c, String appId, String secret) {
        android.content.SharedPreferences.Editor e = c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit();
        if (appId != null) {
            e.putString(FB_APP, appId.trim());
        }
        if (secret != null) {
            e.putString(FB_SECRET, secret.trim().isEmpty() ? "" : ai.ibiko.llm.ProviderStore.seal(secret.trim()));
        }
        e.apply();
    }

    public static String app(android.content.Context c) {
        return c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(FB_APP, "");
    }

    /**
     * Makes the saved Facebook key last, right after it is saved (while it still works): with the app's ID and secret
     * a short-lived key (Graph API Explorer's lasts about an hour) becomes a long-lived one, and that is swapped for
     * the Page's own token, which does not run out. Off the main thread.
     */
    public static void prepare(android.content.Context c) {
        facebookToken(c);
        try {
            link(c);
        } catch (IOException | RuntimeException ignored) {
            // offline: linked the next time the keys are checked
        }
        try {
            linkThreads(c);
        } catch (IOException | RuntimeException ignored) {
            // the same
        }
    }

    /**
     * Checks the Threads key, refreshes it (a long-lived key lasts 60 days from each refresh), and puts the Threads
     * account in Social accounts when it isn't there. Returns what was found, in words; "" with no key. Off the main thread.
     */
    public static String linkThreads(android.content.Context c) throws IOException {
        String tok = token(c, THREADS_TOKEN);
        if (tok.isEmpty()) {
            return "";
        }
        String[] fresh = get(THREADS_API.replace("v1.0/", "") + "refresh_access_token?grant_type=th_refresh_token&access_token=" + enc(tok), null);
        String longer = fresh[0].startsWith("2") ? MiniJson.str(json(fresh[1]).get("access_token"), "") : "";
        if (!longer.isEmpty() && !longer.equals(tok)) {
            tok = longer;
            saveThreads(c, tok);
        }
        String[] r = get(THREADS_API + "me?fields=id,username&access_token=" + enc(tok), null);
        String user = MiniJson.str(json(r[1]).get("username"), "").trim();
        if (!r[0].startsWith("2") || user.isEmpty()) {
            return "Threads: " + facebookSaid(r[0], r[1]).why.replace("Facebook said", "Threads said");
        }
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putString(THREADS_NAME, user).apply();
        SocialAccounts accounts = SocialWeb.accounts(c);
        if (accounts.on(Platform.THREADS).isEmpty()) {
            accounts.signedIn(accounts.add(Platform.THREADS, "@" + user, System.currentTimeMillis()).id, false);
        }
        return "Threads: works, posting as @" + user + ".";
    }

    /**
     * Finds the Page's name and the Instagram professional account linked to it, keeps them, and puts each in Social
     * accounts when it isn't there yet, so campaigns post to both through the API without a web sign-in. Returns
     * what was found, in words. Off the main thread.
     */
    public static String link(android.content.Context c) throws IOException {
        String tok = facebookToken(c);
        if (tok.isEmpty() || page(c).isEmpty()) {
            return "";
        }
        String[] r = get(GRAPH + enc(page(c)) + "?fields=name,instagram_business_account%7Bid,username%7D&access_token=" + enc(tok), null);
        if (!r[0].startsWith("2")) {
            return "";
        }
        Map<String, Object> m = json(r[1]);
        Map<String, Object> ig = MiniJson.obj(m.get("instagram_business_account"));
        String name = MiniJson.str(m.get("name"), "").trim();
        String igId = MiniJson.str(ig.get("id"), "").trim(), igName = MiniJson.str(ig.get("username"), "").trim();
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putString(IG_USER, igId)
                .putString(IG_NAME, igName).apply();
        SocialAccounts accounts = SocialWeb.accounts(c);
        long now = System.currentTimeMillis();
        if (!name.isEmpty() && accounts.on(Platform.FACEBOOK).isEmpty()) {
            accounts.signedIn(accounts.add(Platform.FACEBOOK, name, now).id, false); // posts through the API only
        }
        if (!igId.isEmpty() && accounts.on(Platform.INSTAGRAM).isEmpty()) {
            accounts.signedIn(accounts.add(Platform.INSTAGRAM, igName.isEmpty() ? "Instagram" : "@" + igName, now).id, false);
        }
        return igId.isEmpty() ? "Instagram: no Instagram professional account is linked to this Page (link it in the Page's"
                + " settings, Linked accounts)." : "Instagram: works, posting as @" + igName + ".";
    }

    /** The linked Instagram account's id, or "" (found by {@link #link}). */
    static String instagram(android.content.Context c) {
        return c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(IG_USER, "");
    }

    /** The URL that trades a short-lived key for a long-lived one (about 60 days). */
    static String exchangeUrl(String appId, String secret, String token) {
        return GRAPH + "oauth/access_token?grant_type=fb_exchange_token&client_id=" + enc(appId) + "&client_secret="
                + enc(secret) + "&fb_exchange_token=" + enc(token);
    }

    /** A long-lived key for {@code tok}, or {@code tok} itself when there is no app saved or Facebook says no. */
    static String longLived(android.content.Context c, String tok) {
        String id = app(c), secret = token(c, FB_SECRET);
        if (id.isEmpty() || secret.isEmpty() || tok.isEmpty()) {
            return tok;
        }
        try {
            String[] r = get(exchangeUrl(id, secret, tok), null);
            String longer = pageTokenFrom(r[0], r[1]);
            return longer.isEmpty() ? tok : longer;
        } catch (IOException | RuntimeException e) {
            return tok;
        }
    }

    public static String page(android.content.Context c) {
        return c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(FB_PAGE, "");
    }

    /** Whether a key is kept for this name (never the key itself to a screen). */
    public static boolean has(android.content.Context c, String name) {
        return !c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(name, "").isEmpty();
    }

    private static String token(android.content.Context c, String name) {
        return ai.ibiko.llm.ProviderStore.open(
                c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(name, ""));
    }

    /**
     * The Page's own token. Facebook only lets a Page token post to a Page: a personal (user) token gets error #200
     * about publish_actions. When the saved key is a personal token that manages this Page, it is swapped once for
     * the Page's token (from a long-lived personal token, a Page token that does not expire) and saved instead.
     * Off the main thread.
     */
    static String facebookToken(android.content.Context c) {
        String tok = token(c, FB_TOKEN);
        android.content.SharedPreferences p = c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
        if (tok.isEmpty() || p.getBoolean(FB_IS_PAGE, false) || page(c).isEmpty()) {
            return tok;
        }
        String longer = longLived(c, tok);
        if (!longer.equals(tok)) {
            tok = longer;
            p.edit().putString(FB_TOKEN, ai.ibiko.llm.ProviderStore.seal(tok)).apply();
        }
        try {
            String[] r = get(GRAPH + enc(page(c)) + "?fields=access_token&access_token=" + enc(tok), null);
            String pageTok = pageTokenFrom(r[0], r[1]);
            if (!pageTok.isEmpty()) {
                p.edit().putString(FB_TOKEN, ai.ibiko.llm.ProviderStore.seal(pageTok)).putBoolean(FB_IS_PAGE, true).apply();
                return pageTok;
            }
        } catch (IOException | RuntimeException ignored) {
            // offline: try with the key as saved; the swap is tried again next time
        }
        return tok;
    }

    /** The Page token in Facebook's answer to "?fields=access_token", or "" when there is none. */
    static String pageTokenFrom(String code, String body) {
        return code.startsWith("2") ? MiniJson.str(json(body).get("access_token"), "").trim() : "";
    }

    /** Whether this network can post through its API on this phone. */
    public static boolean ready(android.content.Context c, Platform p) {
        if (p == Platform.FACEBOOK) {
            return !page(c).isEmpty() && has(c, FB_TOKEN);
        }
        if (p == Platform.INSTAGRAM) {
            return !page(c).isEmpty() && has(c, FB_TOKEN) && !instagram(c).isEmpty();
        }
        if (p == Platform.THREADS) {
            return has(c, THREADS_TOKEN);
        }
        return p == Platform.X && has(c, X_TOKEN);
    }

    /**
     * Whether the saved keys work, in words, without posting anything: the Page's name for Facebook, the account's
     * handle for X. Off the main thread.
     */
    public static String check(android.content.Context c) {
        StringBuilder out = new StringBuilder();
        try {
            if (has(c, FB_TOKEN) && !page(c).isEmpty()) {
                String[] r = get(GRAPH + enc(page(c)) + "?fields=name&access_token=" + enc(facebookToken(c)), null);
                Map<String, Object> m = json(r[1]);
                String name = MiniJson.str(m.get("name"), "");
                out.append(r[0].startsWith("2") && !name.isEmpty() ? "Facebook: works, posting as the Page \u201C" + name + "\u201D."
                        : "Facebook: " + facebookSaid(r[0], r[1]).why);
                if (r[0].startsWith("2")) {
                    String ig = link(c);
                    out.append(ig.isEmpty() ? "" : "\n" + ig);
                }
            } else {
                out.append("Facebook: no Page ID and token saved.");
            }
        } catch (IOException | RuntimeException e) {
            out.append("Facebook: couldn't be reached.");
        }
        out.append('\n');
        try {
            String th = linkThreads(c);
            out.append(th.isEmpty() ? "Threads: no key saved." : th).append('\n');
        } catch (IOException | RuntimeException e) {
            out.append("Threads: couldn't be reached.\n");
        }
        try {
            if (has(c, X_TOKEN)) {
                String[] r = get(X_API + "users/me", "Bearer " + token(c, X_TOKEN));
                String user = MiniJson.str(MiniJson.obj(json(r[1]).get("data")).get("username"), "");
                out.append(r[0].startsWith("2") && !user.isEmpty() ? "X: works, posting as @" + user + "."
                        : xSaid(r[0], r[1]).why);
            } else {
                out.append("X: no token saved.");
            }
        } catch (IOException | RuntimeException e) {
            out.append("X: couldn't be reached.");
        }
        return out.toString();
    }

    private static String[] get(String url, String auth) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(20_000);
            h.setReadTimeout(30_000);
            if (auth != null) {
                h.setRequestProperty("Authorization", auth);
            }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            return new String[]{String.valueOf(code), in == null ? "" : read(in)};
        } finally {
            h.disconnect();
        }
    }

    /** What Facebook says of the saved key: whether it works and when it runs out (0: it doesn't). */
    public static final class Health {
        public final boolean known, valid;
        public final long expiresAt;
        public final String why;

        Health(boolean known, boolean valid, long expiresAt, String why) {
            this.known = known;
            this.valid = valid;
            this.expiresAt = expiresAt;
            this.why = why;
        }
    }

    /** Asks Facebook about the saved Page key, without posting. Off the main thread. */
    public static Health facebookHealth(android.content.Context c) {
        String tok = token(c, FB_TOKEN);
        if (tok.isEmpty()) {
            return new Health(false, false, 0, "no Facebook key saved");
        }
        try {
            String[] r = get(GRAPH + "debug_token?input_token=" + enc(tok) + "&access_token=" + enc(tok), null);
            return health(r[0], r[1]);
        } catch (IOException | RuntimeException e) {
            return new Health(false, false, 0, "Facebook couldn't be reached");
        }
    }

    /** Reads Facebook's answer about a key: is_valid and expires_at (seconds; 0 when it never runs out). */
    static Health health(String code, String body) {
        java.util.Map<String, Object> m = json(body);
        java.util.Map<String, Object> d = MiniJson.obj(m.get("data"));
        if (code.startsWith("2") && !d.isEmpty()) {
            boolean valid = Boolean.TRUE.equals(d.get("is_valid"));
            Object at = d.get("expires_at");
            long exp = at instanceof Number ? ((Number) at).longValue() * 1000L : 0L;
            String why = MiniJson.str(MiniJson.obj(d.get("error")).get("message"), "");
            return new Health(true, valid, exp, valid ? "" : why.isEmpty() ? "the key no longer works" : why);
        }
        String msg = MiniJson.str(MiniJson.obj(m.get("error")).get("message"), "");
        boolean dead = msg.toLowerCase(java.util.Locale.ROOT).contains("expired")
                || msg.toLowerCase(java.util.Locale.ROOT).contains("invalid") || code.equals("190");
        return new Health(dead, false, 0, msg.isEmpty() ? "Facebook said " + code : msg);
    }

    /** Posts the words, with the picture when given. Off the main thread. */
    public static Sent post(android.content.Context c, Platform p, String words, File picture) {
        try {
            if (p == Platform.FACEBOOK) {
                String tok = facebookToken(c);
                if (tok.isEmpty()) {
                    return new Sent(false, "", "the Facebook key couldn't be opened on this phone; enter it again in Settings");
                }
                return facebook(page(c), tok, words, picture);
            }
            if (p == Platform.INSTAGRAM) {
                String tok = facebookToken(c);
                if (tok.isEmpty()) {
                    return new Sent(false, "", "the Facebook key couldn't be opened on this phone; enter it again in Settings");
                }
                return instagram(page(c), instagram(c), tok, words, picture);
            }
            if (p == Platform.THREADS) {
                String tok = token(c, THREADS_TOKEN);
                if (tok.isEmpty()) {
                    return new Sent(false, "", "the Threads key couldn't be opened on this phone; enter it again in Settings");
                }
                String fb = has(c, FB_TOKEN) && !page(c).isEmpty() ? facebookToken(c) : "";
                return threads(tok, page(c), fb, words, picture);
            }
            if (p == Platform.X) {
                String tok = token(c, X_TOKEN);
                if (tok.isEmpty()) {
                    return new Sent(false, "", "the X key couldn't be opened on this phone; enter it again in Settings");
                }
                return x(tok, words, picture);
            }
            return new Sent(false, "", "no API for " + p.shown);
        } catch (IOException | RuntimeException e) {
            return new Sent(false, "", "the " + p.shown + " API couldn't be reached (" + e.getClass().getSimpleName() + ")");
        }
    }

    static Sent facebook(String pageId, String token, String words, File picture) throws IOException {
        String[] r;
        if (video(picture)) {
            Sent streamed = facebookVideo(pageId, token, words, picture, true);
            if (streamed != null) {
                return streamed;
            }
            r = multipart(GRAPH_VIDEO + enc(pageId) + "/videos", null, new String[][]{{"description", words}, {"access_token", token}},
                    "source", picture);
            Sent v = facebookSaid(r[0], r[1]);
            return v.ok ? new Sent(true, watchUrl(v.url), "") : v;
        }
        if (picture != null && picture.isFile()) {
            r = multipart(GRAPH + enc(pageId) + "/photos", null, new String[][]{{"caption", words}, {"access_token", token}},
                    "source", picture);
        } else {
            r = send("POST", GRAPH + enc(pageId) + "/feed", null, "application/x-www-form-urlencoded",
                    ("message=" + enc(words) + "&access_token=" + enc(token)).getBytes(StandardCharsets.UTF_8));
        }
        return facebookSaid(r[0], r[1]);
    }

    /** A video's watch page. The id is the last part of the Graph link, not a string replace of "facebook.com/". */
    static String watchUrl(String pageUrl) {
        String id = pageUrl == null ? "" : pageUrl;
        int slash = id.lastIndexOf('/');
        if (slash >= 0) {
            id = id.substring(slash + 1);
        }
        int q = id.indexOf('?');
        if (q >= 0) {
            id = id.substring(0, q);
        }
        return "https://www.facebook.com/watch/?v=" + id;
    }

    /** The id at the end of a Graph link, including a watch link's v= parameter. */
    static String graphId(String pageUrl) {
        String id = pageUrl == null ? "" : pageUrl;
        int v = id.indexOf("v=");
        if (v >= 0) {
            id = id.substring(v + 2);
        } else {
            int slash = id.lastIndexOf('/');
            if (slash >= 0) {
                id = id.substring(slash + 1);
            }
        }
        int cut = id.indexOf('&');
        if (cut < 0) {
            cut = id.indexOf('?');
        }
        return cut >= 0 ? id.substring(0, cut) : id;
    }

    /**
     * A video in pieces (start, transfer, finish). One request with the whole file is what times out on a phone.
     * Null when this Page doesn't offer that upload, so the caller can try the single request.
     */
    static Sent facebookVideo(String pageId, String token, String words, File picture, boolean publish) throws IOException {
        String[] start = send("POST", GRAPH_VIDEO + enc(pageId) + "/videos", null, "application/x-www-form-urlencoded",
                ("upload_phase=start&file_size=" + picture.length() + "&access_token=" + enc(token)).getBytes(StandardCharsets.UTF_8));
        Map<String, Object> began = json(start[1]);
        String session = MiniJson.str(began.get("upload_session_id"), "");
        String videoId = MiniJson.str(began.get("video_id"), "");
        if (!start[0].startsWith("2") || session.isEmpty()) {
            return null;
        }
        long offset = longOf(began.get("start_offset"));
        long end = longOf(began.get("end_offset"));
        String url = GRAPH_VIDEO + enc(pageId) + "/videos";
        int guard = 0;
        while (offset < end && guard++ < 10000) {
            long next = offset;
            String[] moved = multipartRegion(url, null, new String[][]{
                    {"upload_phase", "transfer"}, {"upload_session_id", session},
                    {"start_offset", String.valueOf(offset)}, {"access_token", token}},
                    "video_file_chunk", picture, offset, end - offset);
            Map<String, Object> step = json(moved[1]);
            if (!moved[0].startsWith("2")) {
                return facebookSaid(moved[0], moved[1]);
            }
            offset = longOf(step.get("start_offset"));
            end = longOf(step.get("end_offset"));
            if (offset == next && offset < end) {
                return new Sent(false, "", "Facebook said: the video upload didn't advance");
            }
        }
        String finish = "upload_phase=finish&upload_session_id=" + enc(session) + "&description=" + enc(words)
                + (publish ? "" : "&published=false") + "&access_token=" + enc(token);
        String[] fin = send("POST", url, null, "application/x-www-form-urlencoded", finish.getBytes(StandardCharsets.UTF_8));
        Sent done = facebookSaid(fin[0], fin[1]);
        if (done.ok) {
            return new Sent(true, publish ? watchUrl(done.url) : done.url, "");
        }
        if (fin[0].startsWith("2") && !videoId.isEmpty()) {
            return new Sent(true, publish ? watchUrl("https://www.facebook.com/" + videoId) : "https://www.facebook.com/" + videoId, "");
        }
        return done;
    }

    private static long longOf(Object v) {
        if (v instanceof Number) {
            return ((Number) v).longValue();
        }
        try {
            return Long.parseLong(MiniJson.str(v, "0"));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
    static boolean video(File f) {
        return f != null && f.isFile() && f.getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.(mp4|m4v|mov|webm|3gp)$");
    }

    /**
     * Posts to Instagram through the Graph API. Instagram fetches the picture from a web address, so it is first put on
     * the Page unpublished (seen by no one), its address handed to Instagram, and removed once the post is up.
     */
    static Sent instagram(String pageId, String igId, String token, String words, File picture) throws IOException {
        if (picture == null || !picture.isFile()) {
            return new Sent(false, "", "Instagram posts need a picture or a video");
        }
        boolean clip = video(picture);
        if (clip) {
            Sent reel = instagramReel(igId, token, words, picture);
            if (reel != null) {
                return reel;
            }
        }
        String[] up;
        String held;
        if (clip) {
            Sent hosted = facebookVideo(pageId, token, "", picture, false);
            if (hosted != null && !hosted.ok) {
                return new Sent(false, "", "Instagram: " + hosted.why);
            }
            if (hosted != null) {
                held = graphId(hosted.url);
                up = new String[]{"200", ""};
            } else {
                up = multipart(GRAPH_VIDEO + enc(pageId) + "/videos", null,
                        new String[][]{{"published", "false"}, {"access_token", token}}, "source", picture);
                held = MiniJson.str(json(up[1]).get("id"), "");
            }
        } else {
            up = multipart(GRAPH + enc(pageId) + "/photos", null,
                    new String[][]{{"published", "false"}, {"access_token", token}}, "source", picture);
            held = MiniJson.str(json(up[1]).get("id"), "");
        }
        if (!up[0].startsWith("2") || held.isEmpty()) {
            return new Sent(false, "", "Instagram: " + facebookSaid(up[0], up[1]).why);
        }
        try {
            String url = hostedUrl(held, token, clip);
            if (url.isEmpty()) {
                return new Sent(false, "", "Instagram: the picture's web address couldn't be read from Facebook");
            }
            String form = (clip ? "media_type=REELS&video_url=" : "image_url=") + enc(url) + "&caption=" + enc(words)
                    + "&access_token=" + enc(token);
            String[] made = send("POST", GRAPH + enc(igId) + "/media", null, "application/x-www-form-urlencoded",
                    form.getBytes(StandardCharsets.UTF_8));
            String box = MiniJson.str(json(made[1]).get("id"), "");
            if (!made[0].startsWith("2") || box.isEmpty()) {
                return new Sent(false, "", "Instagram: " + facebookSaid(made[0], made[1]).why);
            }
            if (clip && !ready(box, token)) {
                return new Sent(false, "", "Instagram: the video wasn't ready after two minutes; it is tried again later");
            }
            String[] pub = send("POST", GRAPH + enc(igId) + "/media_publish", null, "application/x-www-form-urlencoded",
                    ("creation_id=" + enc(box) + "&access_token=" + enc(token)).getBytes(StandardCharsets.UTF_8));
            String media = MiniJson.str(json(pub[1]).get("id"), "");
            if (!pub[0].startsWith("2") || media.isEmpty()) {
                return new Sent(false, "", "Instagram: " + facebookSaid(pub[0], pub[1]).why);
            }
            String link = "";
            try {
                link = MiniJson.str(json(get(GRAPH + enc(media) + "?fields=permalink&access_token=" + enc(token), null)[1]).get("permalink"), "");
            } catch (IOException ignored) {
                // posted; the link is looked for later
            }
            return new Sent(true, link.isEmpty() ? "https://www.instagram.com/" : link, "");
        } finally {
            try {
                send("POST", GRAPH + enc(held), null, "application/x-www-form-urlencoded",
                        ("method=delete&access_token=" + enc(token)).getBytes(StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException ignored) {
                // an unpublished copy left on the Page is seen by no one
            }
        }
    }

    /**
     * Posts to Threads through its API. Words alone go straight out; a picture or video needs a web address, so it is
     * put on the Facebook Page unpublished first (when a Page key is saved), as for Instagram, and removed after.
     */
    static Sent threads(String token, String pageId, String fbToken, String words, File picture) throws IOException {
        String text = words.length() > 500 ? words.substring(0, 499).trim() + "\u2026" : words;
        boolean media = picture != null && picture.isFile() && !fbToken.isEmpty() && !pageId.isEmpty();
        boolean clip = media && video(picture);
        String held = "", url = "";
        if (media && clip) {
            Sent hosted = facebookVideo(pageId, fbToken, "", picture, false);
            if (hosted != null && hosted.ok) {
                held = graphId(hosted.url);
            } else if (hosted == null) {
                String[] up = multipart(GRAPH_VIDEO + enc(pageId) + "/videos", null,
                        new String[][]{{"published", "false"}, {"access_token", fbToken}}, "source", picture);
                held = up[0].startsWith("2") ? MiniJson.str(json(up[1]).get("id"), "") : "";
            }
            if (!held.isEmpty()) {
                url = hostedUrl(held, fbToken, true);
            }
        } else if (media) {
            String[] up = multipart(GRAPH + enc(pageId) + "/photos", null,
                    new String[][]{{"published", "false"}, {"access_token", fbToken}}, "source", picture);
            held = MiniJson.str(json(up[1]).get("id"), "");
            if (up[0].startsWith("2") && !held.isEmpty()) {
                url = hostedUrl(held, fbToken, false);
            }
        }
        try {
            String form = (url.isEmpty() ? "media_type=TEXT" : clip ? "media_type=VIDEO&video_url=" + enc(url) : "media_type=IMAGE&image_url=" + enc(url))
                    + "&text=" + enc(text) + "&access_token=" + enc(token);
            String[] made = send("POST", THREADS_API + "me/threads", null, "application/x-www-form-urlencoded", form.getBytes(StandardCharsets.UTF_8));
            String box = MiniJson.str(json(made[1]).get("id"), "");
            if (!made[0].startsWith("2") || box.isEmpty()) {
                return new Sent(false, "", "Threads: " + facebookSaid(made[0], made[1]).why.replace("Facebook said: ", ""));
            }
            String[] pub = new String[]{"", ""};
            for (int i = 0; i < (clip ? 24 : 4); i++) { // Threads takes a moment with the media: tried again after a pause
                pub = send("POST", THREADS_API + "me/threads_publish", null, "application/x-www-form-urlencoded",
                        ("creation_id=" + enc(box) + "&access_token=" + enc(token)).getBytes(StandardCharsets.UTF_8));
                if (pub[0].startsWith("2") || url.isEmpty()) {
                    break;
                }
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            String id = MiniJson.str(json(pub[1]).get("id"), "");
            if (!pub[0].startsWith("2") || id.isEmpty()) {
                return new Sent(false, "", "Threads: " + facebookSaid(pub[0], pub[1]).why.replace("Facebook said: ", ""));
            }
            String link = "";
            try {
                link = MiniJson.str(json(get(THREADS_API + enc(id) + "?fields=permalink&access_token=" + enc(token), null)[1]).get("permalink"), "");
            } catch (IOException ignored) {
                // posted; the link is looked for later
            }
            return new Sent(true, link.isEmpty() ? "https://www.threads.com/" : link, "");
        } finally {
            if (!held.isEmpty()) {
                try {
                    send("POST", GRAPH + enc(held), null, "application/x-www-form-urlencoded",
                            ("method=delete&access_token=" + enc(fbToken)).getBytes(StandardCharsets.UTF_8));
                } catch (IOException | RuntimeException ignored) {
                    // an unpublished copy left on the Page is seen by no one
                }
            }
        }
    }

    /**
     * A Reel uploaded straight to Instagram. Instagram often cannot fetch a video that only lives on the Page, so the
     * bytes go to the address Instagram hands back. Null when this key doesn't offer that upload.
     */
    static Sent instagramReel(String igId, String token, String words, File picture) throws IOException {
        String form = "media_type=REELS&upload_type=resumable&caption=" + enc(words) + "&access_token=" + enc(token);
        String[] made = send("POST", GRAPH + enc(igId) + "/media", null, "application/x-www-form-urlencoded",
                form.getBytes(StandardCharsets.UTF_8));
        String box = MiniJson.str(json(made[1]).get("id"), "");
        String uri = MiniJson.str(json(made[1]).get("uri"), "");
        if (!made[0].startsWith("2") || box.isEmpty() || uri.isEmpty()) {
            String why = facebookSaid(made[0], made[1]).why.toLowerCase(java.util.Locale.ROOT);
            if (uri.isEmpty() || why.contains("upload_type") || made[0].startsWith("5")) {
                return null;
            }
            return new Sent(false, "", "Instagram: " + facebookSaid(made[0], made[1]).why);
        }
        String[] put = stream(uri, "OAuth " + token, picture.length(), picture);
        if (!put[0].startsWith("2")) {
            return new Sent(false, "", "Instagram: " + facebookSaid(put[0], put[1]).why);
        }
        if (!ready(box, token)) {
            return new Sent(false, "", "Instagram: the video wasn't ready after two minutes; it is tried again later");
        }
        String[] pub = send("POST", GRAPH + enc(igId) + "/media_publish", null, "application/x-www-form-urlencoded",
                ("creation_id=" + enc(box) + "&access_token=" + enc(token)).getBytes(StandardCharsets.UTF_8));
        String media = MiniJson.str(json(pub[1]).get("id"), "");
        if (!pub[0].startsWith("2") || media.isEmpty()) {
            return new Sent(false, "", "Instagram: " + facebookSaid(pub[0], pub[1]).why);
        }
        String link = "";
        try {
            link = MiniJson.str(json(get(GRAPH + enc(media) + "?fields=permalink&access_token=" + enc(token), null)[1]).get("permalink"), "");
        } catch (IOException ignored) {
            // posted; the link is looked for later
        }
        return new Sent(true, link.isEmpty() ? "https://www.instagram.com/" : link, "");
    }

    /** Facebook often has no public address until the upload has settled. Tried for a few seconds. */
    static String hostedUrl(String held, String token, boolean clip) throws IOException {
        String url = "";
        for (int i = 0; i < 8 && url.isEmpty(); i++) {
            if (i > 0) {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            String[] at = get(GRAPH + enc(held) + "?fields=" + (clip ? "source" : "images") + "&access_token=" + enc(token), null);
            url = clip ? MiniJson.str(json(at[1]).get("source"), "") : imageUrl(at[1]);
        }
        return url;
    }

    /** The largest picture's address in Facebook's answer to "?fields=images". */
    static String imageUrl(String body) {
        Object list = json(body).get("images");
        if (list instanceof java.util.List && !((java.util.List<?>) list).isEmpty()) {
            return MiniJson.str(MiniJson.obj(((java.util.List<?>) list).get(0)).get("source"), "");
        }
        return "";
    }

    /** Waits (up to two minutes) for Instagram to finish a video; false when it isn't ready or failed. */
    private static boolean ready(String box, String token) throws IOException {
        for (int i = 0; i < 24; i++) {
            String st = MiniJson.str(json(get(GRAPH + enc(box) + "?fields=status_code&access_token=" + enc(token), null)[1]).get("status_code"), "");
            if ("FINISHED".equals(st)) {
                return true;
            }
            if ("ERROR".equals(st) || "EXPIRED".equals(st)) {
                return false;
            }
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    /** What to do when Facebook refuses a personal token for a Page post. */
    static final String PERSONAL_TOKEN = "the key saved is a personal (user) token, and Facebook only takes the Page's"
            + " own token for Page posts. Ibiko couldn't swap it: in Graph API Explorer pick your app, add pages_show_list,"
            + " pages_manage_posts and pages_read_engagement, Generate Access Token and tick your Page, then paste the"
            + " new token here and tap Check the keys.";

    /** What to do when the Facebook key has run out. */
    static final String EXPIRED = "the Facebook key has run out. Keys from Graph API Explorer last about an hour. Make a new one,"
            + " and add your Meta app's App ID and App secret (Meta for Developers › your app › App settings › Basic) in"
            + " Settings › Social media and campaigns: Ibiko then turns the key into a Page token that doesn't run out.";

    static boolean expired(String why) {
        String w = why == null ? "" : why.toLowerCase(java.util.Locale.ROOT);
        return w.contains("session has expired") || w.contains("has expired") || w.contains("access token has expired");
    }

    /** The Graph API's answer read: a post id (its link) or its error message. */
    static Sent facebookSaid(String code, String body) {
        Map<String, Object> m = json(body);
        String id = MiniJson.str(m.get("post_id"), MiniJson.str(m.get("id"), ""));
        if (code.startsWith("2") && !id.isEmpty()) {
            return new Sent(true, "https://www.facebook.com/" + id, "");
        }
        String why = MiniJson.str(MiniJson.obj(m.get("error")).get("message"), "");
        if (why.contains("publish_actions")) {
            return new Sent(false, "", PERSONAL_TOKEN);
        }
        if (expired(why)) {
            return new Sent(false, "", EXPIRED);
        }
        return new Sent(false, "", "Facebook said: " + (why.isEmpty() ? "HTTP " + code : why));
    }

    static Sent x(String token, String words, File picture) throws IOException {
        String auth = "Bearer " + token;
        String media = "";
        if (picture != null && picture.isFile()) {
            String[] up = xMedia(token, picture);
            media = up[0];
            if (media.isEmpty()) {
                return new Sent(false, "", up[1].isEmpty() ? "X said: the upload failed" : up[1]);
            }
        }
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<String, Object>();
        body.put("text", words);
        if (!media.isEmpty()) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
            m.put("media_ids", java.util.Collections.singletonList(media));
            body.put("media", m);
        }
        String[] r = send("POST", X_API + "tweets", auth, "application/json",
                MiniJson.write(body).getBytes(StandardCharsets.UTF_8));
        return xSaid(r[0], r[1]);
    }

    /** X's answer read: the new post's id (its link) or what X said was wrong. */
    static Sent xSaid(String code, String body) {
        Map<String, Object> m = json(body);
        String id = MiniJson.str(MiniJson.obj(m.get("data")).get("id"), "");
        if (code.startsWith("2") && !id.isEmpty()) {
            return new Sent(true, "https://x.com/i/web/status/" + id, "");
        }
        String why = MiniJson.str(m.get("detail"), MiniJson.str(m.get("title"), ""));
        if (why.isEmpty()) {
            java.util.List<Object> errs = MiniJson.list(m.get("errors"));
            if (!errs.isEmpty()) {
                Map<String, Object> e = MiniJson.obj(errs.get(0));
                why = MiniJson.str(e.get("message"), MiniJson.str(e.get("detail"), MiniJson.str(e.get("title"), "")));
            }
        }
        return new Sent(false, "", "X said: " + (why.isEmpty() ? "HTTP " + code : why));
    }

    /** A reply's JSON object; empty when it isn't JSON (a proxy's HTML page, a cut-off reply). */
    static Map<String, Object> json(String body) {
        try {
            return MiniJson.obj(MiniJson.parse(body == null || body.isEmpty() ? "{}" : body));
        } catch (RuntimeException e) {
            return new java.util.LinkedHashMap<String, Object>();
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {HTTP code, body}. */
    private static String[] send(String method, String url, String auth, String type, byte[] body) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setRequestMethod(method);
            h.setConnectTimeout(20_000);
            h.setReadTimeout(60_000);
            if (auth != null) {
                h.setRequestProperty("Authorization", auth);
            }
            h.setRequestProperty("Content-Type", type);
            h.setDoOutput(true);
            try (OutputStream o = h.getOutputStream()) {
                o.write(body);
            }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            return new String[]{String.valueOf(code), in == null ? "" : read(in)};
        } finally {
            h.disconnect();
        }
    }

    private static String[] multipart(String url, String auth, String[][] fields, String fileField, File file) throws IOException {
        return multipartRegion(url, auth, fields, fileField, file, 0, file.length());
    }

    /** The type a file is, so a video is not sent as a JPEG. */
    static String mimeOf(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".png")) {
            return "image/png";
        }
        if (n.endsWith(".webp")) {
            return "image/webp";
        }
        if (n.endsWith(".gif")) {
            return "image/gif";
        }
        if (n.endsWith(".mp4") || n.endsWith(".m4v")) {
            return "video/mp4";
        }
        if (n.endsWith(".mov")) {
            return "video/quicktime";
        }
        if (n.endsWith(".webm")) {
            return "video/webm";
        }
        if (n.endsWith(".3gp")) {
            return "video/3gpp";
        }
        return "image/jpeg";
    }

    /** One region of a file, streamed, so a video is not held whole in memory. */
    private static String[] multipartRegion(String url, String auth, String[][] fields, String fileField, File file,
            long offset, long length) throws IOException {
        String b = "ibiko" + Long.toHexString(System.nanoTime());
        String mime = mimeOf(file.getName());
        byte[] head = head(b, fields, fileField, file.getName(), mime);
        byte[] tail = ("\r\n--" + b + "--\r\n").getBytes(StandardCharsets.UTF_8);
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setRequestMethod("POST");
            h.setConnectTimeout(20_000);
            h.setReadTimeout(length > 1_000_000 ? 180_000 : 60_000);
            if (auth != null) {
                h.setRequestProperty("Authorization", auth);
            }
            h.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + b);
            h.setFixedLengthStreamingMode(head.length + length + tail.length);
            h.setDoOutput(true);
            try (OutputStream o = h.getOutputStream(); InputStream in = new FileInputStream(file)) {
                o.write(head);
                long skip = offset;
                while (skip > 0) {
                    long s = in.skip(skip);
                    if (s <= 0) {
                        if (in.read() < 0) {
                            break;
                        }
                        s = 1;
                    }
                    skip -= s;
                }
                byte[] buf = new byte[65536];
                long left = length;
                while (left > 0) {
                    int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n < 0) {
                        break;
                    }
                    o.write(buf, 0, n);
                    left -= n;
                }
                o.write(tail);
            }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            return new String[]{String.valueOf(code), in == null ? "" : read(in)};
        } finally {
            h.disconnect();
        }
    }

    private static byte[] head(String boundary, String[][] fields, String fileField, String filename, String mime) {
        StringBuilder s = new StringBuilder();
        for (String[] f : fields) {
            s.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"").append(f[0])
                    .append("\"\r\n\r\n").append(f[1]).append("\r\n");
        }
        s.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"").append(fileField)
                .append("\"; filename=\"").append(filename).append("\"\r\nContent-Type: ").append(mime).append("\r\n\r\n");
        return s.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** The raw video, for Instagram's resumable address. */
    private static String[] stream(String url, String auth, long length, File file) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setRequestMethod("POST");
            h.setConnectTimeout(20_000);
            h.setReadTimeout(180_000);
            h.setRequestProperty("Authorization", auth);
            h.setRequestProperty("offset", "0");
            h.setRequestProperty("file_size", String.valueOf(length));
            h.setRequestProperty("Content-Type", "application/octet-stream");
            h.setFixedLengthStreamingMode(length);
            h.setDoOutput(true);
            try (OutputStream o = h.getOutputStream(); InputStream in = new FileInputStream(file)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    o.write(buf, 0, n);
                }
            }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            return new String[]{String.valueOf(code), in == null ? "" : read(in)};
        } finally {
            h.disconnect();
        }
    }

    /** Where an X upload starts, continues, finishes and is checked. The old command=INIT form is refused. */
    static String xInitUrl() {
        return X_UPLOAD + "/initialize";
    }

    static String xAppendUrl(String id) {
        return X_UPLOAD + "/" + id + "/append";
    }

    static String xFinalizeUrl(String id) {
        return X_UPLOAD + "/" + id + "/finalize";
    }

    static String xStatusUrl(String id) {
        return X_UPLOAD + "?command=STATUS&media_id=" + enc(id);
    }

    /** The JSON body that opens an upload. */
    static String xInitBody(String mime, long bytes, String category) {
        return "{\"media_type\":\"" + mime + "\",\"total_bytes\":" + bytes + ",\"media_category\":\"" + category + "\"}";
    }

    /** A video initialize body: the type, the size, and tweet_video. */
    static String xInit(long bytes, String mime) {
        return xInitBody(mime, bytes, "tweet_video");
    }

    /** tweet_video, tweet_gif or tweet_image, from the file's name. */
    static String xCategory(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".gif")) {
            return "tweet_gif";
        }
        if (n.matches(".*\\.(mp4|m4v|mov|webm|3gp)$")) {
            return "tweet_video";
        }
        return "tweet_image";
    }

    /** Why a file cannot be uploaded to X, or "" when it can. */
    static String xTooBig(String category, long bytes) {
        if ("tweet_image".equals(category) && bytes > 5L * 1024 * 1024) {
            return "X said: an image must be under 5 MB. This one is larger, so it was not uploaded.";
        }
        if ("tweet_gif".equals(category) && bytes > 15L * 1024 * 1024) {
            return "X said: a GIF must be under 15 MB. This one is larger, so it was not uploaded.";
        }
        return "";
    }

    /** The media id in an initialize or finalize reply. */
    static String mediaId(String body) {
        Map<String, Object> m = json(body);
        Map<String, Object> data = MiniJson.obj(m.get("data"));
        String id = MiniJson.str(data.get("id"), MiniJson.str(data.get("media_id_string"), ""));
        if (id.isEmpty()) {
            id = MiniJson.str(m.get("media_id_string"), MiniJson.str(m.get("id"), ""));
        }
        return id.matches("[0-9]{1,19}") ? id : "";
    }

    /**
     * What a status reply says. "" when the file is ready, a reason when X refused it, null while it is still processing.
     */
    static String xProcess(String body) {
        Map<String, Object> m = json(body);
        Map<String, Object> info = MiniJson.obj(MiniJson.obj(m.get("data")).get("processing_info"));
        if (info.isEmpty()) {
            info = MiniJson.obj(m.get("processing_info"));
        }
        String st = MiniJson.str(info.get("state"), "");
        if (info.isEmpty() || "succeeded".equals(st)) {
            return "";
        }
        if ("failed".equals(st)) {
            return "X said: " + MiniJson.str(MiniJson.obj(info.get("error")).get("message"), "the upload was refused");
        }
        return null;
    }

    /** How many seconds X asked us to wait before the next status check. */
    static int xWait(String body) {
        Map<String, Object> info = MiniJson.obj(MiniJson.obj(json(body).get("data")).get("processing_info"));
        if (info.isEmpty()) {
            info = MiniJson.obj(json(body).get("processing_info"));
        }
        Object sec = info.get("check_after_secs");
        if (sec instanceof Number) {
            return Math.max(1, Math.min(15, ((Number) sec).intValue()));
        }
        return 2;
    }

    /**
     * Uploads a picture, GIF or video the way X takes one now: initialize, append each piece, finalize, then wait
     * until it is processed. {media id, why}. The old single call, and the v1.1 command form, are what X refuses.
     */
    private static String[] xMedia(String token, File picture) throws IOException {
        String category = xCategory(picture.getName());
        String too = xTooBig(category, picture.length());
        if (!too.isEmpty()) {
            return new String[]{"", too};
        }
        String auth = "Bearer " + token;
        String mime = mimeOf(picture.getName());
        String[] init = send("POST", xInitUrl(), auth, "application/json",
                xInitBody(mime, picture.length(), category).getBytes(StandardCharsets.UTF_8));
        String id = mediaId(init[1]);
        if (!init[0].startsWith("2") || id.isEmpty()) {
            Sent no = xSaid(init[0], init[1]);
            return new String[]{"", no.why};
        }
        int index = 0;
        long offset = 0;
        int chunk = 4 * 1024 * 1024;
        while (offset < picture.length()) {
            long len = Math.min(chunk, picture.length() - offset);
            String[] app = multipartRegion(xAppendUrl(id), auth, new String[][]{{"segment_index", String.valueOf(index)}},
                    "media", picture, offset, len);
            if (!app[0].startsWith("2")) {
                return new String[]{"", xSaid(app[0], app[1]).why};
            }
            offset += len;
            index++;
        }
        String[] fin = postEmpty(xFinalizeUrl(id), auth);
        if (!fin[0].startsWith("2")) {
            return new String[]{"", xSaid(fin[0], fin[1]).why};
        }
        String ready = xProcess(fin[1]);
        String watched = fin[1];
        for (int i = 0; ready == null && i < 24; i++) {
            try {
                Thread.sleep(xWait(watched) * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new String[]{"", "X said: the upload was interrupted"};
            }
            String[] st = get(xStatusUrl(id), auth);
            if (!st[0].startsWith("2")) {
                return new String[]{"", xSaid(st[0], st[1]).why};
            }
            watched = st[1];
            ready = xProcess(watched);
        }
        if (ready == null) {
            return new String[]{"", "X said: the video was still being processed; it is tried again later"};
        }
        if (!ready.isEmpty()) {
            return new String[]{"", ready};
        }
        return new String[]{id, ""};
    }

    /** POST with no body: finalize takes none. */
    private static String[] postEmpty(String url, String auth) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setRequestMethod("POST");
            h.setConnectTimeout(20_000);
            h.setReadTimeout(60_000);
            if (auth != null) {
                h.setRequestProperty("Authorization", auth);
            }
            h.setFixedLengthStreamingMode(0);
            h.setDoOutput(true);
            h.getOutputStream().close();
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            return new String[]{String.valueOf(code), in == null ? "" : read(in)};
        } finally {
            h.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0 && o.size() < 1_000_000) {
                o.write(buf, 0, n);
            }
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
