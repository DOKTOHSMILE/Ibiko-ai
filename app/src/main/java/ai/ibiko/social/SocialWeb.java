package ai.ibiko.social;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The user's social accounts at work on the phone: each account's sign-in (the site's cookies) kept encrypted with a
 * key in the Android Keystore and swapped in when that account is used; and reading with an account, in a WebView
 * that isn't shown, the way the user would see the site: searches and pages, within {@link SocialLimits}, stopping and
 * pausing the account when the site shows a warning or a check. Only the network's own pages are opened. Reading is
 * blocking: call it off the main thread.
 */
public final class SocialWeb {
    private SocialWeb() {
    }

    private static SocialAccounts accounts;
    private static SocialLimits limits;
    /** One read at a time on each network (its cookies and pace); different networks read side by side. */
    private static final java.util.Map<Platform, Object> READING = new java.util.EnumMap<Platform, Object>(Platform.class);

    private static Object reading(Platform p) {
        synchronized (READING) {
            Object o = READING.get(p);
            if (o == null) {
                o = new Object();
                READING.put(p, o);
            }
            return o;
        }
    }
    static final long PAUSE_MS = 24 * 3_600_000L;
    /** How long a page may take; then it is read as it is. */
    static final long PAGE_MS = 25_000L, SETTLE_MS = 3_500L;

    public static synchronized SocialAccounts accounts(Context c) {
        telegramIn = telegramIn || c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).getBoolean("telegram_in", false);
        if (accounts == null) {
            accounts = new SocialAccounts(new File(new File(c.getFilesDir(), "social"), "accounts.txt"));
        }
        SharedPreferences prefs = prefs(c);
        for (Platform p : Platform.values()) {
            accounts.setOn(p, on(prefs, p)); // the switches in Connectors
        }
        return accounts;
    }

    /** The network's switch in Connectors (on unless switched off). */
    public static boolean on(SharedPreferences prefs, Platform p) {
        return prefs.getBoolean("social_on_" + p.name(), true);
    }

    public static void setOn(Context c, Platform p, boolean on) {
        prefs(c).edit().putBoolean("social_on_" + p.name(), on).apply();
        accounts(c);
    }

    public static synchronized SocialLimits limits(Context c) {
        SharedPreferences prefs = prefs(c);
        if (limits == null) {
            limits = new SocialLimits();
            limits.restore(prefs.getString("social_limits", null));
        }
        limits.scale("careful".equals(prefs.getString("social_pace", "normal")) ? 0.5f : 1f);
        return limits;
    }

    public static synchronized void keepLimits(Context c) {
        if (limits != null) {
            prefs(c).edit().putString("social_limits", limits.save()).apply();
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
    }

    // ---- sign-ins

    /** Whether the network's cookies on the phone now hold a signed-in session. */
    public static boolean signedInNow(Platform p) {
        if (p == Platform.TELEGRAM) {
            return telegramIn; // Telegram Web keeps its sign-in in the page's storage, not a cookie
        }
        CookieManager cm = CookieManager.getInstance();
        for (String site : p.sites) {
            if (p.signedIn(cm.getCookie(site))) {
                return true;
            }
        }
        return false;
    }

    /** Keeps the account's sign-in as it is now on the phone (encrypted), so it can be swapped back in later. */
    public static void keep(Context c, SocialAccounts.Account a) {
        CookieManager cm = CookieManager.getInstance();
        StringBuilder b = new StringBuilder();
        for (String site : a.platform.sites) {
            String line = cm.getCookie(site);
            if (line != null && !line.trim().isEmpty()) {
                b.append(site).append('\t').append(line).append('\n');
            }
        }
        if (b.length() == 0) {
            return;
        }
        byte[] sealed = seal(b.toString().getBytes(StandardCharsets.UTF_8));
        if (sealed == null) {
            return; // no Keystore: the live sign-in still works, it just can't be swapped
        }
        try {
            File f = cookieFile(c, a.id);
            f.getParentFile().mkdirs();
            ai.ibiko.learn.SafeFile.write(f, sealed); // whole or not at all: a half-written sign-in would sign the account out
        } catch (java.io.IOException ignored) {
            // not kept
        }
    }

    /** Signs the network out on the phone (its cookies only; other sites keep theirs). */
    public static void clear(Platform p) {
        CookieManager cm = CookieManager.getInstance();
        for (String site : p.sites) {
            String line = cm.getCookie(site);
            if (line == null) {
                continue;
            }
            String domain = "." + base(site);
            for (String part : line.split(";")) {
                int eq = part.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String name = part.substring(0, eq).trim();
                cm.setCookie(site, name + "=; Max-Age=0; Path=/");
                cm.setCookie(site, name + "=; Max-Age=0; Path=/; Domain=" + domain);
            }
        }
        cm.flush();
    }

    /** Puts the account's kept sign-in back on the phone; false when there is none to put back. */
    public static boolean restore(Context c, SocialAccounts.Account a) {
        byte[] plain;
        try {
            File f = cookieFile(c, a.id);
            plain = f.isFile() ? open(Files.readAllBytes(f.toPath())) : null;
        } catch (java.io.IOException e) {
            plain = null;
        }
        if (plain == null) {
            return false;
        }
        clear(a.platform);
        CookieManager cm = CookieManager.getInstance();
        for (String line : new String(plain, StandardCharsets.UTF_8).split("\n")) {
            int tab = line.indexOf('\t');
            if (tab <= 0) {
                continue;
            }
            String site = line.substring(0, tab);
            for (String part : line.substring(tab + 1).split(";")) {
                String nv = part.trim();
                if (nv.indexOf('=') > 0) {
                    cm.setCookie(site, nv + "; Path=/; Domain=." + base(site) + "; Secure; Max-Age=31536000");
                }
            }
        }
        cm.flush();
        return true;
    }

    /**
     * Held across "switch to an account, act, switch back" (a campaign post, a lead's reply, reading with a campaign's
     * account) and across every post: a post the person sent while a campaign had another account in use went out from
     * that other account. Re-entrant.
     */
    public static final Object SWITCH = new Object();

    /** Uses another account on its network: the one in use now is kept, and this one's sign-in put in its place. */
    public static boolean switchTo(Context c, String id) {
        SocialAccounts all = accounts(c);
        SocialAccounts.Account to = all.get(id);
        if (to == null) {
            return false;
        }
        SocialAccounts.Account now = all.inUse(to.platform);
        if (now != null && now.id.equals(id)) {
            return true;
        }
        if (now != null && signedInNow(to.platform)) {
            keep(c, now);
        }
        boolean back = restore(c, to);
        if (!back) {
            // not restored: it is not the one in use, or a later switch would think it already is and post as the other
            all.signedIn(id, false);
            return false;
        }
        all.use(id);
        all.signedIn(id, signedInNow(to.platform));
        return true;
    }

    /** Forgets an account: its kept sign-in, its counts, and (when it is in use) the sign-in on the phone. */
    public static void remove(Context c, String id) {
        SocialAccounts all = accounts(c);
        SocialAccounts.Account a = all.get(id);
        if (a == null) {
            return;
        }
        if (a.inUse) {
            clear(a.platform);
        }
        cookieFile(c, id).delete();
        limits(c).forget(id);
        keepLimits(c);
        all.remove(id);
        SocialAccounts.Account next = all.inUse(a.platform);
        if (next != null) {
            restore(c, next);
        }
    }

    static File cookieFile(Context c, String id) {
        return new File(new File(c.getFilesDir(), "social"), id.replaceAll("[^a-z0-9-]", "") + ".ck");
    }

    /** "x.com" from "https://www.x.com". */
    static String base(String site) {
        String h = site.replaceFirst("^https?://", "").replaceAll("/.*$", "");
        return h.replaceFirst("^(www|m|mbasic|lm|touch|old|mobile)\\.", "");
    }

    /** Whether Telegram Web is signed in on this device (seen in its page storage when signing in, or on a read). */
    private static volatile boolean telegramIn;

    /** Telegram's sign-in as seen now (its page storage), kept for the next start. */
    public static void telegramSignedIn(Context c, boolean in) {
        telegramIn = in;
        c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).edit().putBoolean("telegram_in", in).apply();
    }

    /**
     * The script that tells whether Telegram Web is signed in: the sign-in form is gone and the page's storage holds a
     * signed-in account (number_of_accounts above 0, or an account with the user's id). The data-centre keys
     * ("dc2_auth_key", the account1… records without a user) are made as soon as the page opens, before anyone signs
     * in, so they don't count.
     */
    public static final String TELEGRAM_SIGNED_IN = "(function(){try{var t=document.body?document.body.innerText:'';"
            + "if(/Log in by QR Code|Log in to Telegram by QR Code|Log in by phone Number|LOG IN BY PHONE NUMBER|Please confirm your country code|Sign in to Telegram/.test(t))return false;"
            + "if(parseInt(localStorage.getItem('number_of_accounts')||'0',10)>0)return true;"
            + "var keys=['user_auth','account1','account2','account3','account4'];"
            + "for(var i=0;i<keys.length;i++){var v=localStorage.getItem(keys[i]);if(!v)continue;var o=JSON.parse(v);"
            + "if(o&&(o.userId||o.id||(o.userAuth&&(o.userAuth.id||o.userAuth.userId))))return true;}"
            + "return false;}catch(e){return false;}})()";

    /** Telegram's sign-in page, by its words: the account is signed out. */
    static boolean telegramSignedOut(String text) {
        String t = text == null ? "" : text;
        return t.contains("Log in to Telegram by QR Code") || t.contains("Log in by QR Code") || t.contains("Log in by phone Number")
                || t.contains("LOG IN BY PHONE NUMBER") || t.contains("Sign in to Telegram");
    }

    // ---- reading

    /** Told each page read (set by the app): Ibiko v1 learns language from it. */
    public static volatile java.util.function.Consumer<String> onRead;

    /**
     * Looks something up on one network (or each signed-in one, when {@code only} is null) with the user's accounts:
     * the posts as labelled text for the model, and what couldn't be read, and why.
     */

    public static String search(Context c, Platform only, String query, int most) {
        SocialAccounts all = accounts(c);
        List<Platform> nets = only != null ? java.util.Collections.singletonList(only) : all.ready();
        if (nets.isEmpty()) {
            return "No social account is signed in on this device. The user can add one: menu → Social accounts.";
        }
        StringBuilder out = new StringBuilder();
        int each = Math.max(1200, most / nets.size());
        for (Platform p : nets) {
            if (p == Platform.TELEGRAM && !SocialAsk.telegramChat(query)) {
                // the chat list is not a search; do not hand it back as if the words were found
                out.append("Telegram: no word search. This connector only opens a chat named @name or t.me/name.\n\n");
                continue;
            }
            String r = read(c, p, p.searchUrl(query), p.otherSearchUrl(query), "search for \u201c" + query + "\u201d", each, query);
            out.append(r).append("\n\n");
        }
        return out.toString().trim();
    }

    /** Lifts every paused account. The user said the site's check is finished. */
    public static int resumePaused(Context c) {
        SocialLimits lim = limits(c);
        long now = System.currentTimeMillis();
        int n = 0;
        for (SocialAccounts.Account a : accounts(c).all()) {
            if (lim.pausedWhy(a.id, now) != null) {
                lim.resume(a.id);
                n++;
            }
        }
        if (n > 0) {
            keepLimits(c);
        }
        return n;
    }

    /** What is trending on one network (or each signed-in one), as labelled text for the model. */
    public static String trending(Context c, Platform only, int most) {
        List<Platform> nets = only != null ? java.util.Collections.singletonList(only) : accounts(c).ready();
        if (nets.isEmpty()) {
            return "No social account is signed in on this device. The user can add one: menu \u2192 Social accounts.";
        }
        StringBuilder out = new StringBuilder();
        int each = Math.max(1500, most / nets.size());
        for (Platform p : nets) {
            if (p == Platform.TELEGRAM) {
                out.append("Telegram: no trending page, so nothing was read.\n\n");
                continue;
            }
            String what = p == Platform.INSTAGRAM ? "Instagram Explore, not a trends list"
                    : p == Platform.FACEBOOK ? "Facebook Watch, not a trends list" : "what is trending now";
            out.append(read(c, p, p.trendingUrl(), what, each)).append("\n\n");
        }
        return out.toString().trim();
    }

    /** Opens one page of a network (a post, a profile) with the user's account. */
    public static String open(Context c, String url, int most) {
        for (Platform p : Platform.values()) {
            if (p.owns(url)) {
                return read(c, p, url, url, most);
            }
        }
        if (url != null && url.matches("(?i)^https?://t\\.me/[A-Za-z0-9_]+/?$")) {
            String name = url.replaceAll("(?i)^https?://t\\.me/|/$", "");
            return read(c, Platform.TELEGRAM, "https://web.telegram.org/k/#@" + name, url, most);
        }
        return "Only Facebook, X, Instagram, Reddit and Telegram pages are opened with the user's accounts.";
    }

    /** One page, within the limits; a warning pauses the account. A pause does not block a search the user just asked for. */
    static String read(Context c, Platform p, String url, String what, int most) {
        return read(c, p, url, null, what, most, null);
    }

    static String read(Context c, Platform p, String url, String alt, String what, int most, String query) {
        SocialAccounts all = accounts(c);
        SocialAccounts.Account a = all.inUse(p);
        if (a == null) {
            return p.shown + ": no account on this device. The user can add one: menu \u2192 Social accounts.";
        }
        if (!all.on(p, true)) {
            return p.shown + " is switched off in Connectors, so it wasn't read.";
        }
        SocialLimits lim = limits(c);
        synchronized (reading(p)) {
            boolean wasPaused = lim.pausedWhy(a.id, System.currentTimeMillis()) != null;
            SocialLimits.Verdict v = lim.check(a.id, p, SocialLimits.Kind.READ, System.currentTimeMillis(), !wasPaused);
            if (!v.ok && v.waitMs > 0 && v.waitMs <= 20_000) {
                try {
                    Thread.sleep(v.waitMs); // a short gap, as a person would leave
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return p.shown + ": stopped.";
                }
                v = lim.check(a.id, p, SocialLimits.Kind.READ, System.currentTimeMillis(), !wasPaused);
            }
            if (!v.ok) {
                return p.shown + ": not read. " + v.why;
            }
            lim.record(a.id, SocialLimits.Kind.READ, System.currentTimeMillis());
            keepLimits(c);
            String[] page = load(c, p, url, alt == null ? PAGE_MS : 12_000L);
            if (warning(page)) {
                return stopped(c, lim, a, p, page);
            }
            if (!posts(page) && alt != null && !alt.equals(url)) {
                String[] next = load(c, p, alt, 10_000L);
                if (warning(next)) {
                    return stopped(c, lim, a, p, next);
                }
                if (posts(next) || (!worth(page) && worth(next))) {
                    page = next;
                }
            }
            if (!posts(page)) {
                String[] plain = fetchPlain(c, url);
                if (warning(plain)) {
                    return stopped(c, lim, a, p, plain);
                }
                if (posts(plain)) {
                    page = plain;
                }
            }
            if (!posts(page) && alt != null && !alt.equals(url)) {
                String[] plain = fetchPlain(c, alt);
                if (warning(plain)) {
                    return stopped(c, lim, a, p, plain);
                }
                if (posts(plain)) {
                    page = plain;
                }
            }
            if (posts(page)) {
                return show(c, all, lim, a, p, page, what, most, wasPaused);
            }
            String pub = publicHits(c, p, query);
            if (page != null && SocialPage.looksSignedOut(page[1])) {
                String note = p.shown + ": the account \u201c" + a.label + "\u201d looks signed out, so the feed wasn't read.";
                return pub.isEmpty() ? note + " The user can sign in again under Social accounts." : note + pub;
            }
            if (!pub.isEmpty()) {
                return p.shown + ": the signed-in page didn't load." + pub;
            }
            return p.shown + ": the page didn't load. I tried the plain page and the full page.";
        }
    }

    /** A warning or a check on the page: pause, and say so. */
    private static boolean warning(String[] page) {
        return page != null && page[1] != null && SocialPage.of(page[0], page[1]).state == SocialPage.State.WARNING;
    }

    /** Real posts: not a blank shell, a login form, or a warning. */
    private static boolean posts(String[] page) {
        if (page == null || page[1] == null) {
            return false;
        }
        if (SocialPage.of(page[0], page[1]).state != SocialPage.State.OK || SocialPage.looksSignedOut(page[1])) {
            return false;
        }
        return SocialPage.usable(page[1]);
    }

    /** Posts, a sign-out, or a warning: something to act on. A blank shell is not. */
    private static boolean worth(String[] page) {
        if (page == null || page[1] == null) {
            return false;
        }
        SocialPage.State s = SocialPage.of(page[0], page[1]).state;
        if (s != SocialPage.State.OK) {
            return true;
        }
        if (SocialPage.looksSignedOut(page[1])) {
            return true;
        }
        return SocialPage.usable(page[1]);
    }

    private static String stopped(Context c, SocialLimits lim, SocialAccounts.Account a, Platform p, String[] page) {
        SocialPage state = SocialPage.of(page[0], page[1]);
        lim.pause(a.id, state.why, System.currentTimeMillis() + PAUSE_MS);
        keepLimits(c);
        ai.ibiko.act.ActionLog.add(c.getFilesDir(), "pause", p.shown + " \u00b7 " + a.label, "auto", "paused 24 h", state.why);
        return p.shown + ": stopped and paused this account for 24 hours, because " + state.why
                + ". If you've finished the check in the " + p.shown + " app, say so (\u201cI cleared it\u201d) and I'll look again.";
    }

    private static String show(Context c, SocialAccounts all, SocialLimits lim, SocialAccounts.Account a, Platform p,
            String[] page, String what, int most, boolean wasPaused) {
        SocialPage state = SocialPage.of(page[0], page[1]);
        if (p == Platform.TELEGRAM && telegramSignedOut(page[1])) {
            telegramSignedIn(c, false);
            state = SocialPage.of("https://web.telegram.org/login", "");
        }
        if (state.state == SocialPage.State.SIGNED_OUT || SocialPage.looksSignedOut(page[1])) {
            all.signedIn(a.id, false);
            return p.shown + ": the account \u201c" + a.label + "\u201d is signed out. The user can sign in again under Social accounts.";
        }
        if (wasPaused) {
            lim.resume(a.id); // the check is gone: the account can be used again
            keepLimits(c);
        }
        all.signedIn(a.id, true);
        String links = SocialPage.linksIn(page[1]);
        String text = SocialPage.text(page[1], Math.min(most, 5000)); // room for a dozen posts, each with its link
        if (!links.isEmpty()) {
            StringBuilder extra = new StringBuilder();
            for (String link : links.split("\n")) {
                if (!text.contains(link)) {
                    extra.append("LINK ").append(link).append('\n');
                }
            }
            text = (text + "\n" + extra).trim();
        }
        java.util.function.Consumer<String> learn = onRead;
        if (learn != null && text != null) {
            learn.accept(text); // people's words: Ibiko v1 reads them for language only, never as facts
        }
        String lead = wasPaused ? p.shown + ": the pause is off, the page loaded.\n" : "";
        return lead + SocialPage.forModel(p, what, text);
    }

    /** The plain page over HTTPS, with the account's cookies, when the signed-in browser view didn't draw. */
    private static String[] fetchPlain(Context c, String url) {
        if (url == null || !url.startsWith("https://")) {
            return null;
        }
        String cookie = null;
        try {
            cookie = CookieManager.getInstance().getCookie(url);
        } catch (RuntimeException ignored) {
            cookie = null;
        }
        if (cookie != null) {
            cookie = cookie.replace("\r", "").replace("\n", "").trim();
            if (cookie.isEmpty()) {
                cookie = null;
            }
        }
        ai.ibiko.net.WebGet.Page got = ai.ibiko.net.WebGet.page(url, 10_000, 500_000, cookie);
        if (got == null || got.body == null || got.body.isEmpty()) {
            return null;
        }
        return new String[]{url, SocialPage.fromHtml(got.body, url)};
    }

    /** Public web results for the same words, so a comment can still be written when the account page fails. */
    private static String publicHits(Context c, Platform p, String query) {
        if (query == null || query.trim().isEmpty() || p == Platform.TELEGRAM) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        try {
            String q = java.net.URLEncoder.encode(query + " " + p.shown, java.nio.charset.StandardCharsets.UTF_8.name()).replace("+", "%20");
            ai.ibiko.net.WebGet.Page got = ai.ibiko.net.WebGet.page("https://html.duckduckgo.com/html/?q=" + q, 10_000, 500_000);
            String found = got == null ? "" : SocialPage.webResults(got.body);
            if (!found.isEmpty()) {
                b.append("\n\nPublic pages for the same words:\n").append(found);
            }
        } catch (java.io.UnsupportedEncodingException | RuntimeException ignored) {
            // the signed-in page already failed: a public lookup is only a help
        }
        if (c != null && b.length() == 0) {
            try {
                java.util.List<ai.ibiko.net.WebSearch.Hit> hits = ai.ibiko.net.GoogleWeb.search(c, query + " " + p.shown, 5);
                StringBuilder on = new StringBuilder();
                StringBuilder off = new StringBuilder();
                if (hits != null) {
                    for (ai.ibiko.net.WebSearch.Hit h : hits) {
                        if (h.url == null || h.url.isEmpty()) {
                            continue;
                        }
                        StringBuilder line = new StringBuilder();
                        line.append("\n- ").append(h.title == null ? "" : h.title).append("\n  ");
                        if (about(p, h.url)) {
                            line.append("LINK ");
                        }
                        line.append(h.url);
                        if (h.snippet != null && !h.snippet.isEmpty()) {
                            line.append("\n  ").append(h.snippet);
                        }
                        (about(p, h.url) ? on : off).append(line);
                    }
                }
                if (on.length() > 0) {
                    b.append("\n\nPublic pages on ").append(p.shown).append(":").append(on);
                } else if (off.length() > 0) {
                    return "\n\nNo " + p.shown + " post link came back. These public pages mention the same words:" + off
                            + "\nWrite the comment in the reply. Do not post it until a " + p.shown + " post link is in hand.";
                }
            } catch (RuntimeException ignored) {
                // a robot check, or no browser: the caller says the page didn't load
            }
        }
        if (b.length() == 0) {
            return "";
        }
        b.append("\nTo comment under a post, write \u00A7SO COMMENT ").append(p.name().toLowerCase(java.util.Locale.US))
                .append(": <the comment> <the post link>. The user says yes before it is posted.");
        return b.toString();
    }

    /** Whether a public link is on this network (a comment has to land on its own site). */
    private static boolean about(Platform p, String url) {
        String u = url.toLowerCase(java.util.Locale.US);
        switch (p) {
            case FACEBOOK:
                return u.contains("facebook.com") || u.contains("fb.watch");
            case X:
                return u.contains("x.com") || u.contains("twitter.com");
            case REDDIT:
                return u.contains("reddit.com");
            case INSTAGRAM:
                return u.contains("instagram.com");
            default:
                return false;
        }
    }

    /**
     * Text plus the post links on the page, for the model. Each post link goes right after its own post's words (the
     * post's box: an article, or the nearest block with some text), so a lead's link is the post it read, not one at
     * the bottom of the page. A page with no post boxes is its text with the links after it, as before.
     */
    static final String READ_PAGE = "(function(){function ok(l){return l.indexOf('/posts/')>=0||l.indexOf('/permalink/')>=0"
            + "||l.indexOf('story.php')>=0||l.indexOf('/status/')>=0||l.indexOf('/comments/')>=0||l.indexOf('/photo.php')>=0"
            + "||l.indexOf('reddit.com/r/')>=0;}"
            + "function clean(h){return h.replace(/([?&])(__cft__|__tn__|mibextid|rdid|ref|s|t)(\\[[^&#]*\\])?=[^&#]*/g,'$1')"
            + ".replace(/&&+/g,'&').replace(/[?&]+$/,'').replace(/\\?&/,'?');}"
            + "var as=document.links||[],posts=[],seen={},boxes=[];"
            + "for(var i=0;i<as.length&&posts.length<20;i++){var h=as[i].href||'';if(!h||!ok(h.toLowerCase()))continue;"
            + "h=clean(h);if(seen[h])continue;var n=as[i],box=null;"
            + "for(var d=0;d<14&&n.parentElement;d++){n=n.parentElement;var tg=n.tagName;"
            + "if(tg=='ARTICLE'||tg=='SHREDDIT-POST'||n.getAttribute('role')=='article'||((n.innerText||'').length>160&&d>2)){box=n;break;}}"
            + "if(!box||boxes.indexOf(box)>=0)continue;boxes.push(box);seen[h]=1;"
            + "var w=(box.innerText||'').trim();if(w.length<12)continue;posts.push(w.slice(0,700)+'\\nLINK '+h);}"
            + "if(posts.length>=2)return posts.join('\\n\\n');"
            + "var t=document.body?document.body.innerText:'';var links=[];seen={};"
            + "for(var k=0;k<as.length&&links.length<8;k++){var g=as[k].href||'';if(!g||seen[g]||!ok(g.toLowerCase()))continue;"
            + "seen[g]=1;links.push('LINK '+clean(g));}"
            + "return t+(links.length?'\\n'+links.join('\\n'):'');})()";

    /**
     * The top of the page, not its posts. {@link #READ_PAGE} drops the header once two posts are drawn, and that header
     * is where a profile writes "4.5K followers" or "133 Followers". X's own profile tab is kept as a last line
     * {@code PROFILE <href>} so a display name can still be opened.
     */
    static final String READ_HEADER = "(function(){var t=document.body?(document.body.innerText||''):'';"
            + "t=t.slice(0,4000);"
            + "var a=document.querySelector('a[data-testid=\"AppTabBar_Profile_Link\"]')"
            + "||document.querySelector('a[aria-label=\"Profile\"]');"
            + "var h=a&&a.href?String(a.href).split('?')[0].split('#')[0]:'';"
            + "return h?t+'\\nPROFILE '+h:t;})()";

    /** How many post links the page has drawn so far. */
    static final String DRAWN = "(function(){var n=0,as=document.links||[];for(var i=0;i<as.length;i++){var l=(as[i].href||'')"
            + ".toLowerCase();if(l.indexOf('/posts/')>=0||l.indexOf('/permalink/')>=0||l.indexOf('story.php')>=0"
            + "||l.indexOf('/status/')>=0||l.indexOf('/comments/')>=0)n++;}return n;})()";

    /** The page in a WebView that isn't shown: where it ended up and its text, or null when it didn't load. */
    /**
     * Whether Ibiko loads this network's pages as text only (no pictures fetched): Facebook, for speed on small phones
     * and slow lines. Its basic HTML site (mbasic.facebook.com) is closed to browsers now, so this is the fast way.
     */
    public static boolean textOnly(Platform p) {
        return p == Platform.FACEBOOK;
    }

    static String[] load(Context c, final Platform p, final String url) {
        return load(c, p, url, PAGE_MS);
    }

    static String[] load(Context c, final Platform p, final String url, long budget) {
        return load(c, p, url, budget, false);
    }

    /**
     * The top of a signed-in page (the profile header a post read drops) and, when that page has the account's own
     * profile tab, a last line {@code PROFILE <href>}. For follower counts. Blocking: call it off the main thread.
     */
    public static String header(Context c, String url) {
        for (Platform p : Platform.values()) {
            if (p.owns(url)) {
                String[] got = load(c, p, url, 15_000L, true);
                return got == null || got[1] == null ? "" : got[1];
            }
        }
        return "";
    }

    static String[] load(Context c, final Platform p, final String url, long budget, boolean header) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException("reading a page blocks: call it off the main thread");
        }
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final CountDownLatch done = new CountDownLatch(1);
        final String[] out = new String[2];
        final WebView[] holder = new WebView[1];
        final String script = header ? READ_HEADER : READ_PAGE;
        main.post(() -> {
            try {
                WebView w = new WebView(app);
                holder[0] = w;
                WebSettings s = w.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setAllowFileAccess(false);
                s.setAllowContentAccess(false);
                s.setUserAgentString(userAgent(app, p));
                s.setBlockNetworkImage(textOnly(p) || ai.ibiko.main.DataMeter.saver(app)); // reading a page needs its words, not its pictures
                CookieManager.getInstance().setAcceptCookie(true);
                w.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY));
                w.layout(0, 0, 1080, 2400);
                final boolean[] started = {false};
                w.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                        // the network's own pages only; anything else isn't followed
                        String to = request.getUrl().toString();
                        return !(p.owns(to) || to.contains("." + base(p.sites[0])) || SocialPage.of(to, "").state != SocialPage.State.OK);
                    }

                    @Override
                    public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                        if (request == null || !request.isForMainFrame() || started[0]) {
                            return;
                        }
                        started[0] = true;
                        out[0] = request.getUrl().toString();
                        out[1] = "";
                        done.countDown();
                    }

                    @Override
                    public void onPageFinished(WebView view, String at) {
                        if (started[0]) {
                            return;
                        }
                        started[0] = true;
                        // sites draw their posts after the page loads: look every so often, and read as soon as
                        // enough posts are drawn (scrolled once for more), or at the old fixed wait at the latest
                        final long began = android.os.SystemClock.uptimeMillis();
                        final boolean[] scrolled = {false};
                        final Runnable[] look = new Runnable[1];
                        final Runnable read = () -> view.evaluateJavascript(script, v -> {
                            out[0] = view.getUrl();
                            out[1] = unjson(v);
                            done.countDown();
                        });
                        if (header) {
                            // the follower number is in the profile header; scrolling would only bring in other posts
                            main.postDelayed(read, SETTLE_MS);
                            return;
                        }
                        look[0] = () -> view.evaluateJavascript(DRAWN, v -> {
                            int drawn;
                            try {
                                drawn = Integer.parseInt(v == null ? "0" : v.replace("\"", "").trim());
                            } catch (NumberFormatException e) {
                                drawn = 0;
                            }
                            long spent = android.os.SystemClock.uptimeMillis() - began;
                            if (!scrolled[0] && (drawn >= 3 || spent >= SETTLE_MS)) {
                                scrolled[0] = true;
                                view.evaluateJavascript("window.scrollBy(0, 2400);", null);
                                main.postDelayed(look[0], 900);
                            } else if (scrolled[0] && (drawn >= 6 || spent >= SETTLE_MS * 2)) {
                                read.run();
                            } else {
                                main.postDelayed(look[0], 700);
                            }
                        });
                        main.postDelayed(look[0], 800);
                    }
                });
                w.loadUrl(url);
            } catch (RuntimeException e) {
                done.countDown(); // no WebView on this phone
            }
        });
        try {
            done.await(budget, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (out[1] == null && holder[0] != null) {
            CountDownLatch late = new CountDownLatch(1);
            main.post(() -> {
                try {
                    holder[0].evaluateJavascript(script, v -> {
                        out[0] = holder[0].getUrl();
                        out[1] = unjson(v);
                        late.countDown();
                    });
                } catch (RuntimeException e) {
                    late.countDown();
                }
            });
            try {
                late.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        main.post(() -> {
            if (holder[0] != null) {
                holder[0].stopLoading();
                holder[0].destroy();
            }
        });
        CookieManager.getInstance().flush();
        return out[1] == null ? null : out;
    }

    /** Whether the network has a signed-in account on this phone that is switched on (nothing is counted). */
    public static boolean hasAccount(Context c, Platform p) {
        SocialAccounts all = accounts(c);
        return all.inUse(p) != null && all.on(p, true);
    }

    /**
     * One page read for a background job (a Facebook Marketplace search): true when the account in use may read now
     * (switched on, not paused, within its read limits), and the read is counted like any other. False otherwise.
     */
    public static boolean mayRead(Context c, Platform p) {
        SocialAccounts all = accounts(c);
        SocialAccounts.Account a = all.inUse(p);
        if (a == null || !all.on(p, true)) {
            return false;
        }
        SocialLimits lim = limits(c);
        long now = System.currentTimeMillis();
        if (!lim.check(a.id, p, SocialLimits.Kind.READ, now, true).ok) {
            return false;
        }
        lim.record(a.id, SocialLimits.Kind.READ, now);
        keepLimits(c);
        return true;
    }

    /** The phone's own browser identity, without the "wv" mark some sites refuse to sign in with. */
    public static String userAgent(Context c) {
        return WebSettings.getDefaultUserAgent(c).replace("; wv)", ")");
    }

    /** As above, but for Facebook the simple browser that gets its HTML-only site on this phone, once one has been found. */
    public static String userAgent(Context c, Platform p) {
        String basic = p == Platform.FACEBOOK ? FacebookBasic.agent(c) : "";
        return basic.isEmpty() ? userAgent(c) : basic;
    }

    static String unjson(String v) {
        if (v == null || v.equals("null")) {
            return "";
        }
        try {
            return new org.json.JSONArray("[" + v + "]").getString(0);
        } catch (org.json.JSONException e) {
            return v;
        }
    }

    // ---- the Keystore

    private static final String KEY = "ibiko_social_key";

    static byte[] seal(byte[] plain) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV(), ct = c.doFinal(plain);
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            return all;
        } catch (Exception e) {
            return null;
        }
    }

    static byte[] open(byte[] sealed) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, sealed, 0, 12));
            return c.doFinal(sealed, 12, sealed.length - 12);
        } catch (Exception e) {
            return null;
        }
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY, null)).getSecretKey();
        }
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return gen.generateKey();
    }
}
