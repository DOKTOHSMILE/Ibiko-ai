package ai.ibiko.social;

import ai.ibiko.brain.MiniJson;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
            r = multipart(GRAPH_VIDEO + enc(pageId) + "/videos", null, new String[][]{{"description", words}, {"access_token", token}},
                    "source", picture);
            Sent v = facebookSaid(r[0], r[1]);
            return v.ok ? new Sent(true, v.url.replace("facebook.com/", "facebook.com/watch/?v="), "") : v;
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

    /** Whether the file is a video (a campaign's clip) rather than a picture. */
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
        String[] up = clip
                ? multipart(GRAPH_VIDEO + enc(pageId) + "/videos", null, new String[][]{{"published", "false"}, {"access_token", token}}, "source", picture)
                : multipart(GRAPH + enc(pageId) + "/photos", null, new String[][]{{"published", "false"}, {"access_token", token}}, "source", picture);
        String held = MiniJson.str(json(up[1]).get("id"), "");
        if (!up[0].startsWith("2") || held.isEmpty()) {
            return new Sent(false, "", "Instagram: " + facebookSaid(up[0], up[1]).why);
        }
        try {
            String[] at = get(GRAPH + enc(held) + "?fields=" + (clip ? "source" : "images") + "&access_token=" + enc(token), null);
            String url = clip ? MiniJson.str(json(at[1]).get("source"), "") : imageUrl(at[1]);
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
        if (media) {
            String[] up = clip
                    ? multipart(GRAPH_VIDEO + enc(pageId) + "/videos", null, new String[][]{{"published", "false"}, {"access_token", fbToken}}, "source", picture)
                    : multipart(GRAPH + enc(pageId) + "/photos", null, new String[][]{{"published", "false"}, {"access_token", fbToken}}, "source", picture);
            held = MiniJson.str(json(up[1]).get("id"), "");
            if (up[0].startsWith("2") && !held.isEmpty()) {
                String[] at = get(GRAPH + enc(held) + "?fields=" + (clip ? "source" : "images") + "&access_token=" + enc(fbToken), null);
                url = clip ? MiniJson.str(json(at[1]).get("source"), "") : imageUrl(at[1]);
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
            String[] up = multipart(X_API + "media/upload", auth, new String[][]{{"media_category", "tweet_image"}}, "media", picture);
            media = MiniJson.str(MiniJson.obj(json(up[1]).get("data")).get("id"), "");
            if (media.isEmpty()) {
                return xSaid(up[0], up[1]);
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
            why = errs.isEmpty() ? "" : MiniJson.str(MiniJson.obj(errs.get(0)).get("message"), "");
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
        String b = "ibiko" + Long.toHexString(System.nanoTime());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String[] f : fields) {
            out.write(("--" + b + "\r\nContent-Disposition: form-data; name=\"" + f[0] + "\"\r\n\r\n" + f[1] + "\r\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        String mime = name.endsWith(".png") ? "image/png" : name.endsWith(".mp4") ? "video/mp4" : "image/jpeg";
        out.write(("--" + b + "\r\nContent-Disposition: form-data; name=\"" + fileField + "\"; filename=\"" + file.getName()
                + "\"\r\nContent-Type: " + mime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(Files.readAllBytes(file.toPath()));
        out.write(("\r\n--" + b + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return send("POST", url, auth, "multipart/form-data; boundary=" + b, out.toByteArray());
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
