package ai.ibiko.social.campaign;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialPoster;
import ai.ibiko.social.SocialWeb;
import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/**
 * Runs the approved campaigns: one alarm for the next post due across every running campaign. When it goes off, each
 * due post goes out from its own account (that account is put in use for the post, and the one in use before is put
 * back), with its picture. One post an account a run, the next run a few minutes later, so accounts keep a person's
 * pace; the daily limits ({@code SocialLimits}) still hold. A post that can't go out is not guessed at: it waits (a
 * limit), or it is marked failed with why, and the person is told. The alarm is set again after the phone restarts.
 */
public final class CampaignRunner extends BroadcastReceiver {
    static final String DUE = "ai.ibiko.CAMPAIGN_DUE";
    static final String CHANNEL = "campaigns";
    /** Between two runs while posts are waiting: like a person, never all at once. */
    static final long GAP_MS = 4 * 60_000L;
    /** A post held by a limit is tried again this much later. */
    static final long LIMIT_WAIT_MS = 60 * 60_000L;

    /** The campaigns on this phone. */
    public static CampaignStore store(Context c) {
        return new CampaignStore(new File(c.getFilesDir(), "campaigns"));
    }

    /** How people responded to the campaigns' posts. */
    public static Results results(Context c) {
        return new Results(new File(c.getFilesDir(), "campaigns"));
    }

    private static Funnel funnel;

    /** The campaigns' sales funnel: chats started from their posts, and their stages. One for the app. */
    public static Funnel funnel(Context c) {
        // its own lock, not the class's: a run holds that one for minutes, and WhatsApp messages ask on the main thread
        synchronized (ONES) {
            if (funnel == null) {
                funnel = new Funnel(new File(c.getFilesDir(), "campaigns"));
            }
            return funnel;
        }
    }

    /** Guards the app's single Funnel and PostedLog; never held while anything slow runs. */
    private static final Object ONES = new Object();

    /** The businesses Ibiko markets for, each with its profile. */
    public static Brand.Store brands(Context c) {
        return new Brand.Store(new File(c.getFilesDir(), "brands"));
    }

    /** The sales the owner tapped Sold for. */
    public static Sales sales(Context c) {
        return new Sales(ai.ibiko.marketing.Workspace.file(c, "sales.json"));
    }

    /** The business's products and their photos. */
    public static Catalog catalog(Context c) {
        return new Catalog(ai.ibiko.marketing.Workspace.file(c, "catalog"));
    }

    /** The products of the business a campaign is for (its client's, when it's a client's campaign). */
    public static Catalog catalog(Context c, Campaign camp) {
        String id = camp == null || camp.brief == null ? "" : camp.brief.brandId;
        return new Catalog(ai.ibiko.marketing.Workspace.file(c, ai.ibiko.marketing.Workspace.brand(c, id), "catalog"));
    }

    /** A run is going: an alarm that comes meanwhile steps aside (the run sets the next alarm when it ends). */
    static final java.util.concurrent.atomic.AtomicBoolean RUNNING = new java.util.concurrent.atomic.AtomicBoolean();
    /** If a run is cut off (the app killed mid-post), this alarm comes back for it. */
    static final long SAFETY_MS = 15 * 60_000L;

    @Override
    public void onReceive(Context c, Intent intent) {
        final Context app = c.getApplicationContext();
        if (intent != null && Digest.ACTION.equals(intent.getAction())) {
            final PendingResult pending = goAsync();
            ai.ibiko.Background.job(() -> {
                try {
                    Digest.send(app); // the day's summary
                } catch (RuntimeException ignored) {
                    // tomorrow's comes all the same
                } finally {
                    Digest.arm(app);
                    pending.finish();
                }
            }, "ibiko-digest").start();
            return;
        }
        if (intent != null && HandCheck.ACTION.equals(intent.getAction())) {
            // let go of the alarm at once: the look waits for the profile page, and for any campaign run posting
            // meanwhile (minutes); held open, Android called the app "not responding"
            new Thread(() -> {
                try {
                    HandCheck.run(app); // posts the person shared by hand: looked for on their profile
                } catch (RuntimeException ignored) {
                    // looked for again at the next check, if time is left
                }
            }, "ibiko-hand-check").start();
            return;
        }
        Digest.arm(app); // after a restart too: the daily summary keeps coming
        if (!RUNNING.compareAndSet(false, true)) {
            return; // one run at a time; a second waiting on the first held the alarm open until Android said "not responding"
        }
        // posting waits for pages and for each post to show (minutes): it runs on its own thread, and the alarm's
        // broadcast is let go at once rather than held open for all of it (which froze the app on a long run)
        safety(app, System.currentTimeMillis() + SAFETY_MS);
        new Thread(() -> {
            // kept alive for the run: the phone stays awake, and Ibiko's one running notification (where Android
            // allows it from here) keeps the app from being closed mid-post
            android.os.PowerManager.WakeLock wake = awake(app);
            try {
                ai.ibiko.main.KeepAlive.status(app, KEEP, "Posting campaign posts", "Ibiko is putting out due posts", -1);
            } catch (RuntimeException ignored) {
                // the wake lock still holds the run
            }
            try {
                run(app, System.currentTimeMillis());
                LeadSender.remind(app, System.currentTimeMillis()); // pitches waiting for a follow-up
            } catch (RuntimeException e) {
                // the safety alarm tries again
            } finally {
                try {
                    ai.ibiko.main.KeepAlive.done(app, KEEP);
                } catch (RuntimeException ignored) {
                    // nothing was shown
                }
                if (wake != null && wake.isHeld()) {
                    wake.release();
                }
                RUNNING.set(false);
            }
        }, "ibiko-campaign").start();
    }

    /** The run's key in Ibiko's one running notification. */
    static final String KEEP = "campaign-run";
    /** Longest a run keeps the phone awake: the safety alarm covers a run cut off after that. */
    static final long AWAKE_MS = SAFETY_MS;

    /** Keeps the processor awake while a run posts (the screen may be off); null when it can't be had. */
    static android.os.PowerManager.WakeLock awake(Context c) {
        try {
            android.os.PowerManager pm = c.getSystemService(android.os.PowerManager.class);
            if (pm == null) {
                return null;
            }
            android.os.PowerManager.WakeLock w = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "ibiko:campaign");
            w.acquire(AWAKE_MS);
            return w;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The alarm, set for exactly {@code at}: replaced by {@link #arm} when the run ends. */
    static void safety(Context c, long at) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        PendingIntent fire = PendingIntent.getBroadcast(c, 1, new Intent(c, CampaignRunner.class).setAction(DUE),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            alarm(am, at, fire);
        } catch (RuntimeException ignored) {
            // the run's own alarm still comes
        }
    }

    /** One run: every due post that can go now, one an account; then the next alarm. */
    static synchronized void run(Context c, long now) {
        CampaignStore store = store(c);
        Set<String> usedThisRun = new HashSet<String>();
        boolean more = false;
        LatePosts.Found late = new LatePosts.Found();
        Set<String> changed = new HashSet<String>(); // campaigns whose calendar events need taking off or moving
        for (Campaign camp : store.all()) {
            if (camp.status != Campaign.Status.ACTIVE) {
                continue;
            }
            for (Campaign.Item it : camp.planned()) {
                if (it.at > now) {
                    break; // the rest of this snapshot are later; a post moved earlier is caught on the next run
                }
                // the person may have edited this post since the snapshot: post that copy, not the stale one
                Campaign latest = store(c).get(camp.id);
                Campaign.Item fresh = latest == null ? null : item(latest, it.id);
                if (latest == null || latest.status != Campaign.Status.ACTIVE) {
                    break; // deleted or paused meanwhile
                }
                if (fresh == null || fresh.state != Campaign.State.PLANNED || fresh.at > now) {
                    continue;
                }
                if (!LatePosts.go(fresh, LatePosts.mode(latest), now, late)) {
                    keep(c, camp.id, fresh); // skipped, or moved to the next day: the phone had paused Ibiko
                    changed.add(camp.id);
                    continue;
                }
                // a hand-off has no account of its own: each network it is handed to counts on its own
                String account = fresh.handoff ? "share:" + fresh.network : fresh.account == null ? "" : fresh.account;
                if (usedThisRun.contains(account)) {
                    more = true; // this account posted this run: its next one waits for the next run
                    continue;
                }
                usedThisRun.add(account);
                changed.add(camp.id);
                postOne(c, latest, fresh, now);
                keep(c, camp.id, fresh);
                if (fresh.state == Campaign.State.FAILED) {
                    Campaign now2 = store(c).get(camp.id);
                    if (failingInARow(now2, fresh.network) >= FAILS_TO_PAUSE) {
                        // one network broken (signed out, its page changed): only its posts wait, the rest go on
                        holdNetwork(c, latest, fresh.network, fresh.result);
                    } else if (failingInARow(now2) >= FAILS_TO_PAUSE) {
                        pauseFor(c, latest, FAILS_TO_PAUSE + " posts in a row didn't go out (the last: " + fresh.result
                                + "). Check the account, then resume the campaign.");
                    }
                }
                if (latest.whatsappShare && fresh.state == Campaign.State.POSTED && !fresh.handoff) {
                    ai.ibiko.chat.ui.PostShareActivity.offer(c, latest, fresh);
                }
            }
            Campaign latest = store(c).get(camp.id);
            if (latest != null && latest.status == Campaign.Status.ACTIVE && latest.planned().isEmpty()) {
                latest.status = Campaign.Status.DONE;
                try {
                    store(c).put(latest);
                } catch (IOException e) {
                    // marked done next run
                }
                tell(c, camp.id.hashCode(), camp.name + ": the campaign is done", latest.progress()
                        + ". Open it to plan the next one from what worked.");
            }
        }
        LatePosts.tell(c, late, now);
        ai.ibiko.NeedsWidget.refresh(c); // the home screen's today line follows what went out
        for (String id : changed) {
            Campaign after = store(c).get(id);
            if (after != null && after.calendar) {
                CampaignCalendar.sync(c, after); // posts out or moved: the calendar shows what is still to go
            }
        }
        arm(c, more ? now + GAP_MS : 0);
    }

    /**
     * The setting: the network's page is drawn in an invisible window that lets every touch through (needs "Display
     * over other apps"), so composers that never open in a hidden page work, and Ibiko never comes on screen.
     */
    public static final String OPEN_TO_POST = "open_to_post";

    /** Runs now: the due posts go (as when their alarm comes). */
    public static void kick(Context c) {
        c.sendBroadcast(new Intent(c, CampaignRunner.class).setAction(DUE));
    }

    /** Turns the campaign's calendar events on or off, and syncs them; the count, or a CampaignCalendar code. */
    public static int setCalendar(Context c, String id, boolean on) {
        CampaignStore store = store(c);
        Campaign camp = store.get(id);
        if (camp == null) {
            return CampaignCalendar.NO_CALENDAR;
        }
        camp.calendar = on;
        try {
            store.put(camp);
        } catch (IOException e) {
            return CampaignCalendar.NO_CALENDAR;
        }
        return CampaignCalendar.sync(c, camp);
    }

    /** Sets what a late post of the campaign does (LatePosts.POST, SKIP or TOMORROW). */
    public static boolean setLatePosts(Context c, String id, String mode) {
        CampaignStore store = store(c);
        Campaign camp = store.get(id);
        if (camp == null || camp.status == Campaign.Status.DONE || !java.util.Arrays.asList(LatePosts.MODES).contains(mode)) {
            return false;
        }
        camp.latePosts = mode;
        try {
            store.put(camp);
        } catch (IOException e) {
            return false;
        }
        return true;
    }

    static final String OFFLINE_WAITING = "waiting: no internet on the phone";

    /** Posts in running campaigns held back because the phone had no internet: they go out once it is back. */
    public static int waitingForInternet(java.util.List<Campaign> all) {
        int n = 0;
        for (Campaign c : all) {
            if (c.status != Campaign.Status.ACTIVE || c.deletedAt > 0) {
                continue;
            }
            for (Campaign.Item it : c.items) {
                n += it.state != Campaign.State.POSTED && it.result.startsWith(OFFLINE_WAITING) ? 1 : 0;
            }
        }
        return n;
    }

    /** A post due while the phone is offline waits this long, then tries again. */
    static final long OFFLINE_WAIT_MS = 10 * 60_000L;

    /** True when the phone has a working internet connection (or it can't be told: then the post is tried). */
    public static boolean online(Context c) {
        try {
            android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
            if (cm == null) {
                return true;
            }
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * What the check after posting found: seen on the network (posted, checked), not there (said plainly, and not
     * posted again so nothing is doubled), or not known yet (looked for again later).
     */
    static void checked(Context c, Campaign camp, Campaign.Item it, PostCheck.Seen seen, String account, String network, String said) {
        if (seen != null && seen.yes()) {
            it.state = Campaign.State.POSTED;
            it.checked = 1;
            it.url = seen.url == null ? "" : seen.url;
            it.result = "Posted and checked: it's on " + network + " (" + account + ")"
                    + (it.url.isEmpty() ? "." : ": " + it.url);
        } else if (seen != null && seen.no()) {
            it.state = Campaign.State.FAILED;
            it.checked = -1;
            it.result = "Ibiko pressed Post, but the post isn't on your " + network + " profile. Look there; it won't be"
                    + " posted again by itself, so nothing is doubled. Ibiko looks once more later.";
            tell(c, it.id.hashCode(), camp.name + ": a post isn't showing on " + network, it.result + "\n\n" + it.text);
        } else {
            it.state = Campaign.State.POSTED;
            it.checked = 0;
            it.result = "Not confirmed yet: " + said + " Ibiko looks for it on your " + network
                    + " profile at its next round.";
        }
    }

    /**
     * Looks again for posts of {@code camp} not yet seen on their network (posted in the last two days): one found
     * is marked posted and checked; one still missing stays as it is. Switches to each post's account to look.
     * Returns how many changed.
     */
    public static int recheck(Context c, Campaign camp) {
        long now = System.currentTimeMillis();
        int changed = 0;
        for (Campaign.Item it : camp.items) {
            if (!unconfirmed(it) || now - it.at > 2 * 24 * 3_600_000L) {
                continue;
            }
            int before = it.checked;
            lookAgain(c, camp, it);
            if (it.checked != before) {
                changed++;
            }
        }
        return changed;
    }

    /**
     * A post Ibiko tried that the network hasn't shown yet: pressed Post but not seen on the profile, or not found
     * there once (it may still turn up). A post handed to the person is theirs to post, so it isn't looked for.
     */
    public static boolean unconfirmed(Campaign.Item it) {
        return !it.handoff && (it.state == Campaign.State.POSTED && it.checked == 0
                || it.state == Campaign.State.FAILED && it.checked == -1);
    }

    /**
     * Looks on the network for one post now (the person tapped Check). Returns what changed: {@code TRUE} it was found
     * and is marked posted and checked, {@code FALSE} it isn't on the profile, {@code null} nothing could be told
     * (not signed in, no connection, the page didn't load). Runs off the main thread.
     */
    public static Boolean lookAgain(Context c, Campaign camp, Campaign.Item it) {
        if (!unconfirmed(it)) {
            return null;
        }
        final SocialAccounts.Account a = SocialWeb.accounts(c).get(it.account);
        if (a == null || !a.signedIn) {
            return null;
        }
        final String text = it.text;
        PostCheck.Seen seen = LeadSender.as(c, a, () -> PostCheck.look(c, a.platform, text, a.id), null);
        if (seen != null && seen.yes()) {
            it.state = Campaign.State.POSTED;
            it.checked = 1;
            it.url = seen.url == null ? "" : seen.url;
            it.result = "Posted and checked: it's on " + a.platform.shown + " (" + a.label + ")"
                    + (it.url.isEmpty() ? "." : ": " + it.url);
            keep(c, camp.id, it);
            return Boolean.TRUE;
        }
        if (seen != null && seen.no()) {
            if (it.checked == 0) {
                it.checked = -1;
                it.state = Campaign.State.FAILED;
                it.result = "Ibiko pressed Post, but the post isn't on your " + a.platform.shown + " profile. Look there;"
                        + " it won't be posted again by itself, so nothing is doubled.";
                keep(c, camp.id, it);
            }
            return Boolean.FALSE;
        }
        return null;
    }

    /**
     * Finds a posted post's own link on its network (the person asked to open it and none was kept): looks at the
     * account's profile, keeps the link it finds (marking the post checked) and returns it; null when it can't be
     * found now. Runs off the main thread.
     */
    public static String findLink(Context c, Campaign camp, Campaign.Item it) {
        if (!it.url.isEmpty()) {
            return it.url;
        }
        final SocialAccounts.Account a = SocialWeb.accounts(c).get(it.account);
        if (a == null || !a.signedIn || it.state != Campaign.State.POSTED) {
            return null;
        }
        final String text = it.text;
        PostCheck.Seen seen = LeadSender.as(c, a, () -> PostCheck.look(c, a.platform, text, a.id), null);
        if (seen == null || !seen.yes() || seen.url == null || seen.url.isEmpty()) {
            return null;
        }
        it.url = seen.url;
        if (it.checked == 0) {
            it.checked = 1;
            it.result = "Posted and checked: it's on " + a.platform.shown + " (" + a.label + "): " + it.url;
        }
        keep(c, camp.id, it);
        return it.url;
    }

    /** Where to look for a post with no link kept: its account's profile or a search for its words. */
    public static String whereToLook(Context c, Campaign.Item it) {
        SocialAccounts.Account a = SocialWeb.accounts(c).get(it.account);
        Platform p = a != null ? a.platform : "x".equalsIgnoreCase(it.network) ? Platform.X : Platform.FACEBOOK;
        return PostCheck.whereToLook(c, p, it.text, a == null ? null : a.id);
    }

    static Campaign.Item item(Campaign c, String id) {
        for (Campaign.Item i : c.items) {
            if (i.id.equals(id)) {
                return i;
            }
        }
        return null;
    }

    /**
     * What happened to one post, saved into the campaign as it is now (not this run's copy, so the person's edits to
     * other posts made meanwhile are kept).
     */
    static void keep(Context c, String campaign, Campaign.Item done) {
        CampaignStore st = store(c);
        Campaign latest = st.get(campaign);
        Campaign.Item it = latest == null ? null : item(latest, done.id);
        if (it == null) {
            return; // the campaign or the post was removed meanwhile
        }
        it.state = done.state;
        it.result = done.result;
        it.checked = done.checked;
        it.url = done.url;
        it.shared |= done.shared; // a share the person made meanwhile stays
        it.at = done.at;
        it.imagePath = done.imagePath;
        it.own = done.own;
        try {
            st.put(latest);
        } catch (IOException e) {
            // posted all the same; the action log has it
        }
    }

    /** Posts one item from its own account and records what happened. */
    static void postOne(Context c, Campaign camp, Campaign.Item it, long now) {
        if (it.firstAt == 0) {
            it.firstAt = it.at; // its planned time, kept when it waits or is retried (the on-time report)
        }
        String whose = it.handoff ? "share:" + it.network : it.account;
        if (repeat(c, camp, it, whose, now)) {
            return;
        }
        String skip = unreachable(c, it);
        if (skip != null) {
            // not signed in there (and no app for it): this post is skipped, the campaign goes on everywhere else
            it.state = Campaign.State.SKIPPED;
            it.result = "Skipped: " + skip;
            tell(c, (camp.id + whose).hashCode(), camp.name + ": posts for " + shown(it.network) + " are skipped",
                    "Ibiko isn't signed in there (" + skip + "), so those posts are skipped and the rest go out. Sign in"
                            + " under Social accounts and the next ones go out again.");
            return;
        }
        if (it.handoff) {
            // a network Ibiko can't post on itself: the post, its picture drawn, is offered to the person to share
            clipped(c, camp, it, pictures(picture(c, camp, it), it)); // a video campaign's video, made before the tap
            ai.ibiko.chat.ui.PostShareActivity.offerDue(c, camp, it);
            posted(c).add(whose, it.text, it.headline, now);
            it.state = Campaign.State.POSTED;
            it.postedAt = now;
            it.result = "Offered to you to share on " + shown(it.network) + " (you tap Share)";
            return;
        }
        SocialAccounts accounts = SocialWeb.accounts(c);
        SocialAccounts.Account a = accounts.get(it.account);
        Platform net = a.platform;
        if (!online(c)) {
            it.at = now + OFFLINE_WAIT_MS; // everything is ready on the phone: it goes out when the internet is back
            it.result = OFFLINE_WAITING;
            return;
        }
        String paused = SocialWeb.limits(c).pausedWhy(a.id, now);
        if (paused != null) {
            it.at = now + LIMIT_WAIT_MS; // the site asked for a check: this account rests, the post waits
            it.result = "waiting: " + paused;
            return;
        }
        File picture = picture(c, camp, it);
        if (it.own && picture == null) {
            fail(c, camp, it, "your picture for it isn't on the phone any more");
            return;
        }
        // a text-only post on a network that takes text has no picture on purpose: it isn't drawn or failed for it
        boolean textOnly = !it.own && Campaign.FORMAT_TEXT.equals(camp.formatOf(it)) && !needsPicture(it.network);
        if (!textOnly && !it.imageHtml.isEmpty() && picture == null && !it.headline.isEmpty()) {
            // the design couldn't be drawn: the formula's picture, whose layout always draws, takes its place
            it.designed = false;
            it.imageHtml = CampaignPlanner.picture(camp, it, Catalog.photoOf(camp, it));
            it.imagePath = "";
            picture = picture(c, camp, it);
        }
        if (!textOnly && !it.imageHtml.isEmpty() && picture == null) {
            fail(c, camp, it, "its picture couldn't be drawn on this phone");
            return;
        }
        String viaApi = "";
        if (ai.ibiko.social.ApiPoster.ready(c, net)) {
            // the network's official API first (as Buffer and Meta Business Suite post): nothing on screen, and the
            // network hands back the post's own link; refused, the web page below posts it as before
            java.util.List<File> pics = textOnly ? new java.util.ArrayList<File>() : clipped(c, camp, it, pictures(picture, it));
            ai.ibiko.social.ApiPoster.Sent s = ai.ibiko.social.ApiPoster.post(c, net, outgoing(camp, it),
                    pics.isEmpty() ? null : pics.get(0));
            if (s.ok) {
                posted(c).add(a.id, it.text, it.headline, now);
                it.state = Campaign.State.POSTED;
                it.postedAt = now;
                it.checked = 1;
                it.url = s.url;
                it.result = "Posted through the " + net.shown + " API: " + s.url;
                return;
            }
            viaApi = " (The " + net.shown + " API didn't take it first: " + s.why + ")";
            if (!a.signedIn) {
                // no web sign-in to fall back on. A slow upload is tried once more; a refused key is not.
                if (apiAgain(s.why) && !it.result.startsWith("waiting: the ")) {
                    it.at = now + RETRY_MS;
                    it.result = "waiting: the " + net.shown + " API will be tried again (" + s.why + ")";
                    return;
                }
                fail(c, camp, it, "the " + net.shown + " API didn't take it: " + s.why);
                return;
            }
        }
        SocialPoster.Result r;
        PostCheck.Seen seen = null;
        synchronized (SocialWeb.SWITCH) { // switch, post, switch back: nothing else posts or switches meanwhile
            SocialAccounts.Account before = accounts.inUse(net);
            boolean switched = before == null || !before.id.equals(a.id);
            if (switched && !SocialWeb.switchTo(c, a.id)) {
                fail(c, camp, it, "the sign-in for " + a.label + " wasn't kept; sign in again under Social accounts");
                return;
            }
            try {
                String words = outgoing(camp, it);
                // text only means words only: no drawn picture and no stored photos ride along
                r = SocialPoster.post(c, net, words, null, null, textOnly ? new java.util.ArrayList<File>()
                        : clipped(c, camp, it, pictures(picture, it)));
                if (r.posted && !r.url.isEmpty()) {
                    PostCheck.remember(c, a.id, r.url); // the network showed the new post's link: that is proof
                    seen = new PostCheck.Seen(Boolean.TRUE, r.url);
                } else if (r.posted) {
                    seen = PostCheck.verify(c, net, words, a.id); // pressing Post is not proof: it is looked for
                }
            } finally {
                if (switched && before != null) {
                    SocialWeb.switchTo(c, before.id); // the account the person had in use comes back
                }
            }
        }
        if (r.posted) {
            it.postedAt = now;
            posted(c).add(a.id, it.text, it.headline, now); // pressed Post: never put out again on this account
            checked(c, camp, it, seen, a.label, net.shown, r.said);
            return;
        }
        if (!viaApi.isEmpty()) {
            r = SocialPoster.Result.failed(r.said + viaApi);
        }
        if (r.said.startsWith("Not posted:")) {
            it.at = now + LIMIT_WAIT_MS; // a daily or hourly limit: later, not failed
            it.result = "waiting: " + r.said;
            return;
        }
        if (retryLater(it, r.said, now)) {
            return;
        }
        if (handOver(r.said)) {
            // the network's page didn't do its part (its composer, its picture field, its Post button): the post is
            // handed to the person, ready in the app, rather than lost
            it.state = Campaign.State.FAILED;
            it.result = "Handed to you to post (" + r.said + ")";
            if (!ai.ibiko.social.PostWindow.open()) {
                ai.ibiko.chat.ui.PostShareActivity.offerFailed(c, camp, it, r.said); // on screen, the screen offers it
            }
            return;
        }
        if (ladder(it, r.said, now)) {
            return;
        }
        fail(c, camp, it, r.said);
    }

    /** The waits before each retry of a post that failed for a passing reason: 5, 30 and 120 minutes. */
    static final long[] LADDER_MS = {5 * 60_000L, 30 * 60_000L, 120 * 60_000L};

    /** A failure that may pass by itself (the network or its API couldn't be reached, a server error, a time-out). */
    static boolean passing(String why) {
        return why != null && why.matches("(?is).*(couldn't be reached|timed? ?out|HTTP 5\\d\\d|temporar|try again later"
                + "|service unavailable|internal server error|SocketTimeout|UnknownHost|ConnectException).*");
    }

    /**
     * A post that failed for a passing reason waits and is tried again, up to {@link #LADDER_MS} times; it then fails
     * for good with the reason. Whether it was put back to wait.
     */
    static boolean ladder(Campaign.Item it, String why, long now) {
        if (!passing(why) || it.tries >= LADDER_MS.length) {
            return false;
        }
        if (it.firstAt == 0) {
            it.firstAt = it.at;
        }
        long wait = LADDER_MS[it.tries];
        it.tries++;
        it.at = now + wait;
        it.result = "waiting: try " + (it.tries + 1) + " of " + (LADDER_MS.length + 1) + " in " + (wait / 60_000L)
                + " minutes (" + why + ")";
        return true;
    }

    private static final String SEEN = "campaigns_seen_at";

    /**
     * How many posts need the person since they last looked at their campaigns: ones that didn't go out (not the ones
     * skipped as repeats), and ones Ibiko pressed Post on but couldn't find on the profile. Shown as the count on the
     * Campaigns row and a dot on the menu button.
     */
    public static int needsYou(Context c) {
        long seen = c.getSharedPreferences("campaigns", Context.MODE_PRIVATE).getLong(SEEN, 0);
        int n = 0;
        for (Campaign camp : store(c).all()) {
            for (Campaign.Item it : camp.items) {
                boolean failed = it.state == Campaign.State.FAILED || it.checked == -1;
                if (failed && it.at > seen) {
                    n++;
                }
            }
        }
        return n;
    }

    /** The person looked at their campaigns: what needed them so far is counted as seen. */
    public static void seen(Context c) {
        c.getSharedPreferences("campaigns", Context.MODE_PRIVATE).edit().putLong(SEEN, System.currentTimeMillis()).apply();
    }

    /** How a post made on the posting screen went. */
    public static final class OnScreen {
        public final boolean posted;
        public final String said;
        /** The network the post is for ("x", "facebook"), to hand it over by share when it didn't go out. */
        public final String network;

        OnScreen(boolean posted, String said, String network) {
            this.posted = posted;
            this.said = said;
            this.network = network;
        }
    }

    /**
     * One post put out on the posting screen ({@code PostingActivity}, which lends its frame to the page): the same
     * checks and the same steps as a timed post, the page shown while it runs. A post that had failed is tried again;
     * one already out is not (it would be doubled). Off the main thread.
     */
    public static OnScreen postOnScreen(Context c, String campaignId, String itemId, java.util.function.Consumer<String> step) {
        if (RUNNING.get()) {
            step.accept("Waiting for the posts going out now\u2026");
        }
        // the same lock as a timed run: a run started as the app opened can't put this post out at the same moment
        synchronized (CampaignRunner.class) {
            return postOnScreenNow(c, campaignId, itemId, step);
        }
    }

    private static OnScreen postOnScreenNow(Context c, String campaignId, String itemId, java.util.function.Consumer<String> step) {
        Campaign camp = campaignId == null ? null : store(c).get(campaignId);
        Campaign.Item it = camp == null ? null : item(camp, itemId);
        if (it == null) {
            return new OnScreen(false, "That post is no longer in the campaign.", null);
        }
        if (it.state == Campaign.State.POSTED) {
            return new OnScreen(false, "That post already went out: " + it.result, null);
        }
        String net = shown(it.network);
        step.accept("Drawing the picture and opening " + net + "…");
        Campaign.State before = it.state;
        it.state = Campaign.State.PLANNED;
        postOne(c, camp, it, System.currentTimeMillis());
        if (it.state == Campaign.State.PLANNED && it.result != null && it.result.startsWith("waiting")) {
            it.state = before == Campaign.State.FAILED ? Campaign.State.FAILED : Campaign.State.PLANNED;
        }
        keep(c, camp.id, it);
        boolean ok = it.state == Campaign.State.POSTED;
        boolean sure = ok && it.checked == 1;
        return new OnScreen(ok, sure ? "Posted on " + net + ". " + (it.result == null ? "" : it.result)
                : ok ? (it.result == null ? "Not confirmed yet." : it.result)
                : "It didn't go out: " + (it.result == null ? "the page didn't take it." : it.result), it.network);
    }

    private static PostedLog posted;

    /** What every account has put out, across campaigns. */
    static PostedLog posted(Context c) {
        synchronized (ONES) {
            if (posted == null) {
                posted = new PostedLog(new File(new File(c.getFilesDir(), "campaigns"), "posted.tsv"));
            }
            return posted;
        }
    }

    /** The note on a post the owner chose to put out again: the repeat guard lets it through once. */
    public static final String AGAIN_NOTE = "Going out again, as you asked.";

    /**
     * The owner's "Post it again": a failed, skipped or posted post is put back to go out at the next run, with its
     * retries and its check cleared. Posting a posted one again is the owner's own choice, so the store lets it go.
     */
    public static void again(Campaign.Item it, long now) {
        it.repost = it.state == Campaign.State.POSTED; // the owner's own choice: the store lets it go again
        boolean was = it.state == Campaign.State.POSTED || it.state == Campaign.State.SKIPPED;
        it.state = Campaign.State.PLANNED; // it goes out at the next run
        it.result = was ? AGAIN_NOTE : "";
        it.checked = 0;
        it.tries = 0;
        it.at = Math.max(it.at, now);
    }

    /**
     * Strict about repeats: the same words already out on this account (within the window, from any campaign) are not
     * posted again: the post is skipped and says when it went. The same picture headline with new words gets a headline
     * of its own (the post's first words) and a fresh picture, so the page doesn't show the same graphic twice.
     * True when the post was skipped.
     */
    static boolean repeat(Context c, Campaign camp, Campaign.Item it, String whose, long now) {
        PostedLog log = posted(c);
        long same = AGAIN_NOTE.equals(it.result) ? 0 : log.sameWords(whose, it.text, now); // the owner asked for it
        if (same > 0) {
            it.state = Campaign.State.SKIPPED;
            it.result = "Not posted: the same post already went out on this account on "
                    + new java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(new java.util.Date(same))
                    + ", so it isn't doubled.";
            return true;
        }
        if (!it.imageHtml.isEmpty() && !it.headline.isEmpty() && log.sameHeadline(whose, it.headline, now) > 0) {
            String fresh = firstWords(it.text, 6);
            if (!fresh.isEmpty() && log.sameHeadline(whose, fresh, now) == 0) {
                it.headline = fresh;
                it.seed = DesignGen.freshSeed(it.id);
                it.designed = false;
                it.imageHtml = CampaignPlanner.picture(camp, it, Catalog.photoOf(camp, it));
                if (!it.imagePath.isEmpty()) {
                    new File(it.imagePath).delete();
                }
                it.imagePath = "";
            }
        }
        return false;
    }

    /** The first few words of a post, without links or hashtags, for a headline. */
    public static String firstWords(String text, int most) {
        String[] w = (text == null ? "" : text).replaceAll("(?i)https?://\\S+|#\\w+", " ").trim().split("\\s+");
        StringBuilder h = new StringBuilder();
        for (int i = 0; i < w.length && i < most; i++) {
            h.append(i == 0 ? "" : " ").append(w[i]);
        }
        return h.toString().replaceAll("[.,!?:;]+$", "");
    }

    /** A post the network's page stopped is tried once more after this long; then it is handed to the person. */
    static final long RETRY_MS = 15 * 60_000L;
    /** The note on a post waiting for its one more try (it starts "waiting", as any post held back for a while). */
    static final String RETRY_NOTE = "waiting: trying once more in a quarter of an hour (";

    /**
     * The page didn't do its part (slow to load, a box redrawn): the post is tried once more {@link #RETRY_MS} later,
     * before it is handed to the person. True when a retry was set; false the second time, or for another failure.
     */
    static boolean retryLater(Campaign.Item it, String said, long now) {
        if (!handOver(said) || it.result.startsWith(RETRY_NOTE)) {
            return false;
        }
        it.at = now + RETRY_MS;
        it.result = RETRY_NOTE + said + ")";
        return true;
    }

    /** A network that was slow or not ready, rather than a key or a permission it refused. */
    static boolean apiAgain(String why) {
        String w = why == null ? "" : why.toLowerCase(java.util.Locale.ROOT);
        return w.contains("wasn't ready") || w.contains("couldn't be reached") || w.contains("couldn't be read")
                || w.contains("didn't advance") || w.contains("http 5") || w.contains("timed out");
    }

    /** The page, not the account, stopped the post: the person can post it in the app with one tap. */
    static boolean handOver(String said) {
        return said != null && said.matches("(?s).*(composer didn't open|couldn't attach the (?:picture|video)|video didn't finish uploading|Post button wasn't on the page"
                + "|Post button stayed greyed out|words didn't go into its composer|couldn't post on .* myself).*")
                && !said.matches("(?s).*signed out.*");
    }

    /**
     * A new picture for a post still to go out: the same words and the model's design, drawn fresh from a new seed,
     * saved and kept. Off the main thread. The picture's file, or null when it couldn't be drawn.
     */
    public static File redraw(Context c, Campaign camp, Campaign.Item it) {
        return redraw(c, camp, it, null);
    }

    /** A campaign's picture page with its photos put in (as the drawing step does), for showing it on screen. */
    public static String forDrawing(Context c, Campaign camp, String html) {
        return CampaignArt.inline(c, camp, catalog(c, camp).inline(html));
    }

    /** As above, with {@code page} (a picture the model designed) in place of the formula's when given. */
    public static File redraw(Context c, Campaign camp, Campaign.Item it, String page) {
        if (it.headline.isEmpty()) {
            String[] w = it.text.replaceAll("(?i)https?://\\S+|#\\w+", " ").trim().split("\\s+");
            StringBuilder h = new StringBuilder();
            for (int i = 0; i < w.length && i < 5; i++) {
                h.append(i == 0 ? "" : " ").append(w[i]);
            }
            it.headline = h.toString().replaceAll("[.,!?:;]+$", "");
        }
        it.seed = DesignGen.freshSeed(it.id);
        it.designed = page != null && !page.isEmpty();
        it.imageHtml = it.designed ? page : CampaignPlanner.picture(camp, it, Catalog.photoOf(camp, it));
        if (!it.imagePath.isEmpty() && !it.own) {
            new File(it.imagePath).delete(); // a drawn picture; the person's own upload is never deleted
        }
        it.own = false; // a new picture asked for: drawn, in place of their own
        it.imagePath = "";
        File made = picture(c, camp, it);
        CampaignStore st = store(c);
        Campaign latest = st.get(camp.id);
        Campaign.Item kept = latest == null ? null : item(latest, it.id);
        if (kept != null) {
            kept.headline = it.headline;
            kept.seed = it.seed;
            kept.imageHtml = it.imageHtml;
            kept.designed = it.designed;
            kept.imagePath = it.imagePath;
            kept.own = it.own;
            try {
                st.put(latest);
            } catch (IOException ignored) {
                // drawn; kept with the next change
            }
        }
        return made;
    }

    /** Where a post's drawn picture is kept (the file may not be there yet). */
    public static File drawnFile(Context c, Campaign camp, Campaign.Item it) {
        return new File(new File(new File(c.getFilesDir(), "campaigns"), safe(camp.id)), safe(it.id) + ".jpg");
    }

    /** {@link #picture}, for a share from outside this package. */
    public static File pictureOf(Context c, Campaign camp, Campaign.Item it) {
        if (LiveMaking.current() != null) {
            return picture(c, camp, it); // part of a bigger making (a video): it reports there
        }
        LiveMaking.State live = LiveMaking.begin(it.id, "picture");
        File made = null;
        try {
            made = picture(c, camp, it);
            return made;
        } finally {
            LiveMaking.end(live, made != null);
        }
    }

    /** The post's picture, drawn now if it wasn't yet; null when there is none or it couldn't be drawn. */
    static File picture(Context c, Campaign camp, Campaign.Item it) {
        if (it.own) {
            File mine = new File(it.imagePath); // the person's own picture: posted as it is
            return mine.isFile() ? mine : null;
        }
        if (it.imageHtml.isEmpty() || (Campaign.FORMAT_TEXT.equals(camp.formatOf(it)) && !needsPicture(it.network))) {
            return null;
        }
        File kept = it.imagePath.isEmpty() ? null : new File(it.imagePath);
        if (kept != null && kept.isFile()) {
            return kept;
        }
        File out = new File(new File(new File(c.getFilesDir(), "campaigns"), safe(camp.id)), safe(it.id) + ".jpg");
        LiveMaking.stage("Designing the picture");
        int[] wh = CampaignImage.size(camp, it); // the shape of where it goes: tall for Status, TikTok and videos
        if (!it.designed && (camp.posters || CampaignPlanner.realPhoto(it, Catalog.photoOf(camp, it)))) {
            // the poster with the post's photo: made for it by the picture model when one is set up (the campaign's
            // when it can't be), a product's or the person's own; without one, the drawn scene
            it.imageHtml = AdPoster.make(camp, it, CampaignArt.art(c, camp, it), wh[0], wh[1]);
        } else if (!it.designed && !java.util.Arrays.equals(CampaignImage.sizeOf(it.imageHtml), wh)) {
            it.imageHtml = CampaignPlanner.picture(camp, it, Catalog.photoOf(camp, it)); // the formula's, at this shape
        }
        int[] at = CampaignImage.sizeOf(it.imageHtml); // a design the model wrote keeps the size it was laid out for
        LiveMaking.stage("Setting the words, price and colours");
        CampaignImage.Drawn d = CampaignImage.drawn(c, CampaignArt.inline(c, camp, catalog(c, camp).inline(it.imageHtml)), out, at[0], at[1]);
        // strict about the words: a picture whose words still collide or run off it after the layout check is not
        // posted; the formula, whose layout keeps its words clear, draws it again (a few fresh seeds at most)
        for (int tries = 0; d.file != null && d.problem != null && tries < 3; tries++) {
            if (it.headline.isEmpty()) {
                break; // nothing for the formula to set: the checked picture stands
            }
            LiveMaking.stage("Moving words that overlapped, so every word reads clearly");
            it.seed = DesignGen.freshSeed(it.id + tries);
            it.designed = false;
            it.imageHtml = CampaignPlanner.picture(camp, it, Catalog.photoOf(camp, it));
            at = CampaignImage.sizeOf(it.imageHtml);
            d = CampaignImage.drawn(c, CampaignArt.inline(c, camp, catalog(c, camp).inline(it.imageHtml)), out, at[0], at[1]);
        }
        if (d.file == null && it.designed && !it.headline.isEmpty()) {
            // the model's design couldn't be drawn at all (no library, a broken page): Ibiko's own, as the last resort
            it.designed = false;
            it.imageHtml = CampaignPlanner.picture(camp, it, Catalog.photoOf(camp, it));
            at = CampaignImage.sizeOf(it.imageHtml);
            d = CampaignImage.drawn(c, CampaignArt.inline(c, camp, catalog(c, camp).inline(it.imageHtml)), out, at[0], at[1]);
        }
        File made = d.file;
        if (made != null) {
            it.imagePath = made.getPath();
        }
        return made;
    }

    /** The post's pictures in order: its own (drawn or the person's), then the ones the person added that are still there. */
    public static java.util.List<File> pictures(File main, Campaign.Item it) {
        java.util.List<File> out = new java.util.ArrayList<File>();
        if (main != null) {
            out.add(main);
        }
        for (String p : it.photos) {
            File f = new File(p);
            if (f.isFile()) {
                out.add(f);
            }
        }
        return out;
    }

    /** Deleted campaigns whose history is kept. */
    public static CampaignStore archive(Context c) {
        return CampaignStore.archive(new File(c.getFilesDir(), "campaigns"));
    }

    /** What a post that hadn't gone out says once its campaign was deleted. */
    static final String DELETED_NOTE = "Not posted: the campaign was deleted.";

    /**
     * Deletes a campaign but keeps its history: it stops for good (planning too) and leaves the campaigns, and its
     * record (posts, their results), its leads, sales funnel and studio chat stay, under Past, to read or erase later.
     */
    public static void delete(Context c, Campaign camp) {
        final Context app = c.getApplicationContext();
        final String gone = camp.id;
        new Thread(() -> CampaignCalendar.remove(app, gone), "ibiko-calendar").start();
        CampaignDraft.stop(camp.id);
        CampaignDraft.cancel(c, camp.id);
        Campaign latest = store(c).get(camp.id);
        Campaign kept = Campaign.of((latest == null ? camp : latest).json());
        long now = System.currentTimeMillis();
        for (Campaign.Item it : kept.items) {
            if (it.state == Campaign.State.PLANNED) {
                it.state = Campaign.State.SKIPPED;
                it.result = DELETED_NOTE;
            }
        }
        kept.status = Campaign.Status.DONE;
        kept.deletedAt = now;
        try {
            if (!kept.items.isEmpty() || !kept.name.isEmpty()) {
                archive(c).put(kept);
            }
            store(c).remove(camp.id);
        } catch (IOException ignored) {
            // the list shows what was kept
        }
        arm(c, 0);
    }

    /** Deletes a campaign and everything of it for good: its history, results, leads, funnel and studio chat too. */
    public static void erase(Context c, Campaign camp) {
        CampaignDraft.stop(camp.id); // planning it stops at the next post, and what it writes after is refused
        CampaignDraft.cancel(c, camp.id);
        try {
            archive(c).remove(camp.id);
            store(c).remove(camp.id);
            LeadSender.store(c, camp).forget(camp.id);
            Results r = results(c);
            r.forget(camp);
            r.save();
            funnel(c).forget(camp.id);
            funnel(c).save();
            CampaignStudio.chat(c, camp.id).delete();
        } catch (IOException ignored) {
            // the list shows what was kept
        }
        arm(c, 0);
    }

    /** A network's name for the person ("instagram" → "Instagram"). */
    public static String shown(String network) {
        String n = network == null ? "" : network.trim().toLowerCase(java.util.Locale.ROOT);
        switch (n) {
            case "x":
                return "X";
            case "linkedin":
                return "LinkedIn";
            case "whatsapp":
                return "WhatsApp Status";
            case "tiktok":
                return "TikTok";
            default:
                return n.isEmpty() ? "" : Character.toUpperCase(n.charAt(0)) + n.substring(1);
        }
    }

    static String safe(String s) {
        String t = s == null ? "" : s.replaceAll("[^A-Za-z0-9_-]", "_");
        return t.isEmpty() ? "_" : t;
    }

    /** Posts failing one after another that pause the campaign: something is wrong that more tries won't fix. */
    static final int FAILS_TO_PAUSE = 3;

    /** How many of the campaign's latest posts that went or failed, newest first, failed in a row. */
    static int failingInARow(Campaign camp) {
        return failingInARow(camp, null);
    }

    /** The same for one network's posts only ({@code network} null: every network). */
    static int failingInARow(Campaign camp, String network) {
        if (camp == null) {
            return 0;
        }
        java.util.List<Campaign.Item> done = new java.util.ArrayList<Campaign.Item>();
        for (Campaign.Item x : camp.items) {
            if (network != null && !network.equals(x.network)) {
                continue;
            }
            if (x.state == Campaign.State.FAILED || x.state == Campaign.State.POSTED) {
                done.add(x);
            }
        }
        done.sort((p, q) -> Long.compare(q.at, p.at));
        int n = 0;
        for (Campaign.Item x : done) {
            if (x.state != Campaign.State.FAILED) {
                break;
            }
            n++;
        }
        return n;
    }

    /** What a post held because its network kept failing says. */
    static final String HELD_FAILING = "Held: posts on this network kept failing.";

    /**
     * Holds the campaign's planned posts for one network after it failed {@link #FAILS_TO_PAUSE} times in a row, and
     * says so once. They wait as held posts (Today and the calendar let them go); the other networks keep posting.
     */
    static void holdNetwork(Context c, Campaign camp, String network, String last) {
        Campaign latest = store(c).get(camp.id);
        if (latest == null) {
            return;
        }
        int held = 0;
        for (Campaign.Item x : latest.items) {
            if (network.equals(x.network) && x.state == Campaign.State.PLANNED) {
                x.state = Campaign.State.SKIPPED;
                x.result = HELD_FAILING + " Last: " + last;
                held++;
            }
        }
        if (held == 0) {
            return;
        }
        if (latest.planned().isEmpty()) {
            latest.status = Campaign.Status.PAUSED; // nothing left to post elsewhere: it waits for the person
        }
        try {
            store(c).put(latest);
        } catch (IOException e) {
            return;
        }
        camp.status = latest.status;
        tell(c, ("hold-" + camp.id + network).hashCode(), camp.name + ": " + shown(network) + " posts are on hold",
                FAILS_TO_PAUSE + " " + shown(network) + " posts in a row didn't go out (the last: " + last + "). Its "
                        + held + " remaining post" + (held == 1 ? " is" : "s are") + " held; the other networks keep posting."
                        + " Check you're signed in to " + shown(network) + ", then open Today and tap Let it go out.");
    }

    /** Pauses a running campaign and says why (once: a paused campaign isn't paused again). */
    static void pauseFor(Context c, Campaign camp, String why) {
        Campaign latest = store(c).get(camp.id);
        if (latest == null || latest.status != Campaign.Status.ACTIVE) {
            return;
        }
        latest.status = Campaign.Status.PAUSED;
        camp.status = Campaign.Status.PAUSED;
        try {
            store(c).put(latest);
        } catch (IOException e) {
            return;
        }
        tell(c, ("pause-" + camp.id).hashCode(), camp.name + " is paused", why);
    }

    private static void fail(Context c, Campaign camp, Campaign.Item it, String why) {
        it.state = Campaign.State.FAILED;
        it.result = why;
        String fix = Fix.hint(why);
        tell(c, it.id.hashCode(), camp.name + ": a post didn't go out", why + (fix.isEmpty() ? "" : "\n\nTo fix: " + fix)
                + "\n\n" + it.text);
    }

    /** Sets the alarm for the next due post of a running campaign ({@code soonest}, when set, if that is sooner). */
    public static void arm(Context c, long soonest) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        PendingIntent fire = PendingIntent.getBroadcast(c, 1, new Intent(c, CampaignRunner.class).setAction(DUE),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        long first = soonest > 0 ? soonest : Long.MAX_VALUE;
        for (Campaign camp : store(c).all()) {
            if (camp.status == Campaign.Status.ACTIVE) {
                for (Campaign.Item it : camp.planned()) {
                    first = Math.min(first, it.at);
                    break;
                }
            }
        }
        if (first == Long.MAX_VALUE) {
            am.cancel(fire);
            return;
        }
        PostWorker.keep(c); // WorkManager's 15-minute look, should the alarm be dropped
        alarm(am, Math.max(first, System.currentTimeMillis() + 5_000), fire);
    }

    /** On the minute where Android allows it (a post due at 9:09 goes at 9:09), else as close as it lets. */
    static void alarm(AlarmManager am, long at, PendingIntent fire) {
        try {
            if (am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire);
                return;
            }
        } catch (RuntimeException ignored) {
            // not allowed after all: the inexact one below
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire);
    }

    /** The posts of running campaigns whose time has come and which haven't gone out yet. */
    static int overdue(java.util.List<Campaign> all, long now) {
        int n = 0;
        for (Campaign camp : all) {
            if (camp.status != Campaign.Status.ACTIVE) {
                continue;
            }
            for (Campaign.Item it : camp.planned()) {
                if (it.at <= now) {
                    n++;
                }
            }
        }
        return n;
    }

    /**
     * Missed posts go out now: called when the app opens and when the internet comes back. Any post whose time passed
     * while the phone slept, was offline or the alarm came late starts posting at once. Returns how many were due.
     */
    public static int catchUp(Context c) {
        Context app = c.getApplicationContext();
        long now = System.currentTimeMillis();
        if (online(app)) {
            // posts put off because the phone was offline go now that it isn't, not at their retry time
            for (Campaign camp : store(app).all()) {
                int n = backOnline(camp, now);
                n += LatePosts.pullMissedDays(camp, now, java.util.TimeZone.getDefault());
                if (n > 0) {
                    try {
                        store(app).put(camp);
                    } catch (IOException ignored) {
                        // their retry time still comes
                    }
                }
            }
        } else {
            for (Campaign camp : store(app).all()) {
                if (LatePosts.pullMissedDays(camp, now, java.util.TimeZone.getDefault()) > 0) {
                    try {
                        store(app).put(camp);
                    } catch (IOException ignored) {
                        // the next open still finds them
                    }
                }
            }
        }
        int due = overdue(store(app).all(), now);
        if (due > 0) {
            app.sendBroadcast(new Intent(app, CampaignRunner.class).setAction(DUE)); // a run already going steps it aside
        } else {
            arm(app, 0); // the next one's alarm, set again in case Android dropped it
        }
        return due;
    }

    /** Posts waiting for the internet are due now; returns how many. */
    static int backOnline(Campaign camp, long now) {
        int n = 0;
        if (camp.status != Campaign.Status.ACTIVE) {
            return 0;
        }
        for (Campaign.Item it : camp.planned()) {
            if (it.at > now && it.result.startsWith(OFFLINE_WAITING)) {
                it.at = now;
                n++;
            }
        }
        return n;
    }

    /** How long after its time a post the person shares themselves is still offered again when it wasn't shared. */
    public static final long SHARE_GRACE_MS = 24 * 3_600_000L;

    /** Posts for the person to share that came due and weren't shared (they were away): [campaign, item] pairs. */
    public static java.util.List<Object[]> missedShares(java.util.List<Campaign> all, long now) {
        java.util.List<Object[]> out = new java.util.ArrayList<Object[]>();
        for (Campaign camp : all) {
            if (camp.status != Campaign.Status.ACTIVE && camp.status != Campaign.Status.DONE) {
                continue;
            }
            for (Campaign.Item it : camp.items) {
                if (it.handoff && !it.shared && it.state == Campaign.State.POSTED && it.at <= now && now - it.at < SHARE_GRACE_MS) {
                    out.add(new Object[]{camp, it});
                }
            }
        }
        return out;
    }

    /** The person shared a post (or let it go): it isn't offered again. */
    public static void shared(Context c, String campaign, String item, boolean letGo) {
        Campaign camp = store(c).get(campaign);
        Campaign.Item it = camp == null ? null : item(camp, item);
        if (it == null || it.shared) {
            return;
        }
        it.shared = true;
        if (letGo) {
            it.result = "Not shared (you let it go)";
        }
        try {
            store(c).put(camp);
        } catch (IOException ignored) {
            // offered once more next time
        }
    }

    /** Starts an approved campaign: its pictures are drawn as it starts, and the alarm is set. Off the main thread. */
    public static String start(Context c, Campaign camp) {
        camp.status = Campaign.Status.ACTIVE;
        Funnel.track(camp); // each post's WhatsApp link with its own reference, so a chat it starts says which post
        for (Campaign.Item it : camp.items) {
            picture(c, camp, it); // drawn now, so a picture that can't be drawn shows up before its day
        }
        try {
            store(c).put(camp);
        } catch (IOException e) {
            return "The campaign couldn't be saved: " + e.getMessage();
        }
        arm(c, 0);
        videosAhead(c, camp); // its videos made now, ready to play before their day
        java.util.List<String> names = new java.util.ArrayList<String>();
        for (String id : sharedAccounts(store(c).all(), camp)) {
            SocialAccounts.Account a = SocialWeb.accounts(c).get(id);
            names.add(a == null ? id : a.label + " (" + a.platform.shown + ")");
        }
        String shared = String.join(", ", names);
        if (!shared.isEmpty()) {
            tell(c, ("shared-" + camp.id).hashCode(), camp.name + " shares an account",
                    shared + " also posts for another running campaign. Each account posts one at a time with gaps, so"
                    + " posts may come later than planned; pause one of them if that matters.");
        }
        return null;
    }

    /**
     * The post's video as it will go out, made now (and kept, so posting reuses it): for a preview before it posts.
     * Null when the post isn't a video, or it couldn't be made. Off the main thread: making one takes a while.
     */
    public static File videoOf(Context c, Campaign camp, Campaign.Item it) {
        LiveMaking.State live = LiveMaking.begin(it.id, "video");
        File made = null;
        try {
            made = videoNow(c, camp, it);
            return made;
        } finally {
            LiveMaking.end(live, made != null);
        }
    }

    private static File videoNow(Context c, Campaign camp, Campaign.Item it) {
        LiveMaking.stage("Gathering your photos and words");
        LiveMaking.progress(0f, 0.03f, 1f);
        java.util.List<File> files = pictures(picture(c, camp, it), it);
        for (File f : files) {
            if (CampaignMedia.moving(f.getPath())) {
                return f; // the owner's own video: it goes as it is
            }
        }
        if (!clipWanted(camp, it, files)) {
            return null;
        }
        java.util.List<File> out = clipped(c, camp, it, files);
        return out.size() == 1 && out.get(0).getName().endsWith(".mp4") ? out.get(0) : null;
    }

    /** True when the post goes out as a video (made from its pictures, or the owner's own). */
    public static boolean isVideo(Campaign camp, Campaign.Item it) {
        boolean own = false;
        for (String p : it.photos) {
            own |= CampaignMedia.moving(p);
        }
        return own || Campaign.FORMAT_VIDEO.equals(camp.formatOf(it)) || (it.format.isEmpty() && "tiktok".equals(it.network));
    }

    /**
     * Where a post's video is kept: {the plain clip, the video studio's}. The clip is named by its music, so a change of
     * music makes it again; the studio's by what the post says too, so an edited post's video is made again.
     */
    static File[] videoFiles(Context c, Campaign camp, Campaign.Item it) {
        File out = new File(new File(new File(c.getFilesDir(), "campaigns"), safe(camp.id)), safe(it.id) + "-" + safe(camp.music)
                + (camp.explainer ? "-explainer" : "") + ".mp4");
        File studio = new File(out.getParentFile(), out.getName().replace(".mp4", "-studio-"
                + (camp.aiVideo ? "a" : "") + STUDIO_REV + videoKey(it) + ".mp4"));
        return new File[] {out, studio};
    }

    /**
     * Bumped when a studio clip's pictures change, so an older clip (one shared green design for every post) is made
     * again instead of replayed. Hex, so it still matches the old-file name.
     */
    static final String STUDIO_REV = "2";

    /** The post's video if it is made already (the owner's own, the studio's or the clip), else null. Never makes it. */
    public static File madeVideo(Context c, Campaign camp, Campaign.Item it) {
        for (String p : it.photos) {
            if (CampaignMedia.moving(p) && new File(p).isFile()) {
                return new File(p);
            }
        }
        if (CampaignMedia.moving(it.imagePath) && new File(it.imagePath).isFile()) {
            return new File(it.imagePath);
        }
        File[] where = videoFiles(c, camp, it);
        for (File f : new File[] {where[1], where[0]}) {
            if (f.isFile() && f.length() > 0) {
                return f;
            }
        }
        return null;
    }

    /** The posts whose videos are being made ahead, so each is made once. */
    private static final java.util.Set<String> MAKING = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** One video at a time, in the background: making one takes the phone's full effort for up to a minute. */
    private static final java.util.concurrent.ExecutorService VIDEOS = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ibiko-videos-ahead");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** True while the post's video is being made ahead. */
    public static boolean makingVideo(Campaign camp, Campaign.Item it) {
        return MAKING.contains(camp.id + "/" + it.id);
    }

    /**
     * Makes the campaign's videos now, in the background, one after another (soonest post first), so each is ready to
     * play and posts as it is. A video already made, or a post already out, is left alone.
     */
    public static void videosAhead(Context c, Campaign camp) {
        final Context app = c.getApplicationContext();
        java.util.List<Campaign.Item> todo = new java.util.ArrayList<Campaign.Item>();
        for (Campaign.Item it : camp.items) {
            if (it.state != Campaign.State.POSTED && isVideo(camp, it) && madeVideo(app, camp, it) == null) {
                todo.add(it);
            }
        }
        todo.sort((x, y) -> Long.compare(x.at, y.at));
        for (final Campaign.Item it : todo) {
            final String key = camp.id + "/" + it.id;
            if (!MAKING.add(key)) {
                continue;
            }
            VIDEOS.execute(() -> {
                try {
                    videoOf(app, camp, it);
                } catch (RuntimeException ignored) {
                    // made when it posts instead
                } finally {
                    MAKING.remove(key);
                }
            });
        }
    }

    public static java.util.List<File> clippedOf(Context c, Campaign camp, Campaign.Item it, java.util.List<File> files) {
        return clipped(c, camp, it, files);
    }

    static java.util.List<File> clipped(Context c, Campaign camp, Campaign.Item it, java.util.List<File> files) {
        if (!clipWanted(camp, it, files)) {
            return files;
        }
        File[] where = videoFiles(c, camp, it);
        File out = where[0], studio = where[1];
        File clip = out.isFile() && out.length() > 0 ? out : null;
        final String stem = safe(it.id) + "-";
        if (studio.isFile() && studio.length() > 0) {
            return java.util.Collections.singletonList(studio);
        }
        File[] stale = out.getParentFile().listFiles((d, n) -> n.startsWith(stem)
                && n.substring(stem.length()).matches("[^-]+(-explainer)?-studio-[0-9a-f]+\\.mp4"));
        for (File f : stale == null ? new File[0] : stale) {
            f.delete(); // made for the post's old words
        }
        File made = directed(c, camp, it, files, studio, VideoPlan.formatFor(it.network)); // the video studio: scenes, camera moves, words, end card
        if (made != null) {
            if (clip != null) {
                clip.delete(); // the old clip maker's video of this post: the studio's replaces it
            }
            return java.util.Collections.singletonList(made);
        }
        if (clip == null && camp.explainer) {
            clip = ClipVoice.explainer(c, camp, it, files, out); // slides read aloud; the plain clip if it can't be made
        }
        if (clip == null) {
            clip = ClipMaker.make(files, it.headline, out,
                    ClipMusic.forClip(camp.music, camp.song, ClipMaker.seconds(ClipMaker.stills(files).size()), it.id.hashCode()));
        }
        return clip == null ? files : java.util.Collections.singletonList(clip); // couldn't be made: the pictures go
    }

    /**
     * The post's video from the video studio: the storyboard the brain directed for it, else one Ibiko writes from the
     * post. Each directed scene gets its own picture from the picture model when one is set up (kept); otherwise the
     * post's pictures take turns. Read aloud for an explainer campaign. Null when it couldn't be made.
     */
    /** Where a directed scene's picture is kept: named by what it shows, so a scene keeps its picture when moved. */
    static File scenePicture(File dir, Campaign.Item it, String shows) {
        return new File(dir, safe(it.id) + "-scene-" + Integer.toHexString(shows.hashCode()) + ".jpg");
    }

    /** What a post's video is made from: its words and its storyboard; a change to either makes it again. */
    public static String videoKey(Campaign.Item it) {
        return VideoPlan.fingerprint(it) + Integer.toHexString(it.story.hashCode());
    }

    /**
     * With no clean photo, the post's own poster is every scene's picture, including under the end card, so each video
     * looks like that post and not one shared design.
     */
    static java.util.List<File> designedTurns(java.util.List<File> stills, int scenes) {
        java.util.List<File> out = new java.util.ArrayList<File>();
        File poster = stills.get(0);
        for (int i = 0; i < scenes; i++) {
            out.add(poster);
        }
        return out;
    }

    /**
     * The poster already carries its words. A scene that shows that poster does not paint a second headline over it.
     * The end card is left as it is (the brand and the contacts).
     */
    static void quietIfPoster(VideoPlan.Scene sc, File pic, File poster) {
        if (sc.endCard || poster == null || pic == null || !poster.equals(pic)) {
            return;
        }
        sc.text = "";
        sc.voice = "";
        sc.price = "";
        sc.items.clear();
        sc.layout = "full";
    }

    /**
     * What a share sends. A clip among the files is the post: the poster is not sent in its place, or beside it.
     */
    public static java.util.List<File> sharedMedia(java.util.List<File> files) {
        java.util.List<File> clips = new java.util.ArrayList<File>();
        if (files != null) {
            for (File f : files) {
                if (ai.ibiko.social.SocialPoster.isVideo(f)) {
                    clips.add(f);
                }
            }
        }
        return clips.isEmpty() ? (files == null ? new java.util.ArrayList<File>() : files) : clips;
    }

    static File directed(Context c, Campaign camp, Campaign.Item it, java.util.List<File> files, File out, Object[] format) {
        java.util.List<File> stills = ClipMaker.stills(files);
        VideoPlan plan = VideoPlan.forPost(camp.brief, it, Math.max(1, stills.size()), format);
        plan.width = (Integer) format[1];
        plan.height = (Integer) format[2];
        java.util.List<ai.ibiko.llm.ImageMaker.Source> sources = null;
        java.util.List<File> pictures = new java.util.ArrayList<File>();
        // the scenes show clean photos (the studio sets the words on them): the post's added photos, its product's
        // photos, the photo made for it; the poster, words and all, only when there is nothing else
        java.util.List<File> clean = new java.util.ArrayList<File>();
        if (!it.own) {
            for (String p : it.photos) {
                if (!CampaignMedia.moving(p) && new File(p).isFile()) {
                    clean.add(new File(p));
                }
            }
            for (Product p : camp.brief.products) {
                if (p.id.equals(it.product)) {
                    java.util.List<String> ids = new java.util.ArrayList<String>();
                    ids.add(p.id);
                    ids.addAll(p.more);
                    for (String id : ids) {
                        File f = catalog(c, camp).photoFile(id);
                        if (f.isFile()) {
                            clean.add(f);
                        }
                    }
                }
            }
            File cut = CampaignArt.keptCutout(c, camp, it); // made for the posters already: free to reuse
            if (cut != null) {
                clean.add(0, cut); // the product cut out floats over a designed scene first
            }
            if (it.product.isEmpty() && clean.isEmpty()) {
                // the post's photo when the posters made one; a new one only when the owner allowed paid pictures
                File h = camp.aiScenes ? CampaignArt.heroFor(c, camp, it) : CampaignArt.keptHero(c, camp, it);
                if (h != null) {
                    clean.add(h);
                }
            }
        }
        java.util.List<File> base = clean.isEmpty() ? stills : clean;
        boolean posterOnly = clean.isEmpty() && !stills.isEmpty() && !it.own && !camp.aiScenes;
        File poster = stills.isEmpty() ? null : stills.get(0);
        if (posterOnly) {
            base = designedTurns(stills, plan.scenes.size()); // the post's poster, not one shared design
        }
        for (int i = 0; i < plan.scenes.size(); i++) {
            VideoPlan.Scene sc = plan.scenes.get(i);
            LiveMaking.stage(sc.endCard ? "Designing the end card with your phone number"
                    : "Designing scene " + (i + 1) + " of " + plan.scenes.size());
            LiveMaking.progress(0.03f, 0.18f, i / (float) Math.max(1, plan.scenes.size()));
            File pic = base.isEmpty() ? null : base.get(i % base.size());
            if (sc.picture.startsWith(VideoPlan.OWN)) {
                File own = new File(sc.picture.substring(VideoPlan.OWN.length()));
                pic = own.isFile() ? own : pic; // the owner chose this photo for the scene
            } else if (plan.directed && camp.aiScenes && !sc.endCard && !sc.picture.isEmpty()) { // paid: only when allowed
                File home = new File(new File(c.getFilesDir(), "campaigns"), safe(camp.id));
                File kept = scenePicture(home, it, sc.picture);
                if (!kept.isFile()) {
                    if (sources == null) {
                        sources = ai.ibiko.llm.ImageMaker.sources(new ai.ibiko.llm.ProviderStore(c),
                                c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).getString("image_model", ""));
                    }
                    if (!sources.isEmpty()) {
                        LiveMaking.stage("The AI picture model is drawing scene " + (i + 1));
                        ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, sc.picture + "."
                                + (plan.style.isEmpty() ? "" : " " + plan.style + ".")
                                + " Photorealistic, cinematic. No text, no letters, no logos, no watermark.", home,
                                ai.ibiko.llm.ImageMaker.WEB);
                        if (r.file != null && !r.file.renameTo(kept)) {
                            kept = r.file;
                        }
                    }
                }
                if (kept.isFile()) {
                    pic = kept;
                }
            }
            if (posterOnly && sc.endCard) {
                sc.seconds = 3; // the contact card is short: the post's own picture is the video
            }
            if (posterOnly) {
                quietIfPoster(sc, pic, poster);
            }
            pictures.add(posterOnly || !sc.endCard ? pic : null);
        }
        LiveMaking.stage(camp.explainer ? "Recording the voice and mixing the music" : "Mixing the music");
        LiveMaking.progress(0.18f, 0.2f, 1f);
        File voice = null;
        if (camp.explainer) {
            voice = new File(c.getCacheDir(), "studio-voice-" + System.nanoTime());
            voice.mkdirs();
        } else {
            for (VideoPlan.Scene sc : plan.scenes) {
                sc.voice = ""; // no narrator: the words on screen carry it
            }
        }
        try {
            java.util.List<File> clips = camp.aiVideo ? VideoStudio.animate(c, plan, pictures,
                    new File(new File(c.getFilesDir(), "campaigns"), safe(camp.id)), safe(it.id), null) : null;
            return VideoStudio.make(c, plan, pictures, clips, VideoStudio.Card.of(c, camp), voice, out, camp.music, camp.song,
                    it.id.hashCode());
        } catch (RuntimeException e) {
            return null;
        } finally {
            if (voice != null) {
                File[] left = voice.listFiles();
                for (File f : left == null ? new File[0] : left) {
                    f.delete();
                }
                voice.delete();
            }
        }
    }

    /**
     * The post's video made in every format ({@link VideoPlan#FORMATS}: vertical, landscape, feed, square), each from
     * the same storyboard and pictures. The files made; off the main thread.
     */
    public static java.util.List<File> videoSizes(Context c, Campaign camp, Campaign.Item it) {
        java.util.List<File> files = pictures(picture(c, camp, it), it);
        File dir = new File(new File(new File(c.getFilesDir(), "campaigns"), safe(camp.id)), "sizes");
        dir.mkdirs();
        java.util.List<File> made = new java.util.ArrayList<File>();
        for (Object[] f : VideoPlan.FORMATS) {
            File out = new File(dir, safe(it.id) + "-" + f[1] + "x" + f[2] + "-" + STUDIO_REV + videoKey(it) + ".mp4");
            File v = out.isFile() && out.length() > 0 ? out : directed(c, camp, it, files, out, f);
            if (v != null) {
                made.add(v);
            }
        }
        return made;
    }

    /** A clip is made when the campaign wants videos and the post has pictures but no video of its own. */
    static boolean clipWanted(Campaign camp, java.util.List<File> files) {
        return clipWanted(camp, null, files);
    }

    /** As above, for one post: its own format (a video, a picture) wins over the campaign's. */
    static boolean clipWanted(Campaign camp, Campaign.Item it, java.util.List<File> files) {
        // TikTok takes videos: its posts go as one unless the owner chose otherwise for that post
        boolean video = Campaign.FORMAT_VIDEO.equals(camp.formatOf(it)) || (it != null && it.format.isEmpty() && "tiktok".equals(it.network));
        if (!video || files.isEmpty()) {
            return false;
        }
        for (File f : files) {
            if (CampaignMedia.moving(f.getPath())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Why a post can't go where it is planned, or null when it can: the account it posts from is signed in; a post the
     * person shares goes to a network they're signed in to here or whose app is on the phone.
     */
    static String unreachable(Context c, Campaign.Item it) {
        if (it.handoff) {
            Platform p = Platform.named(it.network);
            if (p != null) {
                for (SocialAccounts.Account a : SocialWeb.accounts(c).on(p)) {
                    if (a.signedIn) {
                        return null;
                    }
                }
            }
            return ai.ibiko.chat.ui.PostShareActivity.canShare(c, it.network) ? null
                    : "not signed in to " + shown(it.network) + " and its app isn't on this phone";
        }
        SocialAccounts.Account a = SocialWeb.accounts(c).get(it.account);
        if (a == null) {
            return "the account it posts from was removed";
        }
        // the official API's key posts without the web sign-in: a signed-out page doesn't hold the post back
        return a.signedIn || ai.ibiko.social.ApiPoster.ready(c, a.platform) ? null : a.label + " is signed out";
    }

    /** The line an AI-made post ends with when the campaign asks for it. */
    static final String AI_LABEL = "(Made with AI)";

    /** The words as they go out: the owner's link tagged for their site statistics, and the AI label when set. */
    public static String outgoing(Campaign camp, Campaign.Item it) {
        String text = Funnel.shorten(it.text);
        if (!WhatsApp.hasLink(text)) {
            // the chat link always goes: on X words make room for it (X counts it as 23 whatever its length); elsewhere
            // when it fits the network (a post planned before the number was given, or with no room then)
            String link = Funnel.link(camp, Funnel.ref(camp, it));
            String with = text.trim() + "\n\n" + WhatsApp.lead(link) + link;
            if (!link.isEmpty() && ("x".equals(it.network) || with.length() <= CampaignPlanner.maxChars(it.network))) {
                text = with;
            }
        }
        String out = labelled(camp, Utm.tag(text, camp.brief.link, it.network, camp.name));
        return "x".equals(it.network) ? fitX(out, X_MOST) : out;
    }

    static final int X_MOST = 280;

    /** A link as X sees one (with or without https://), counted as 23 characters whatever its length. */
    private static final java.util.regex.Pattern X_LINK = java.util.regex.Pattern.compile(
            "(?i)\\b(?:https?://\\S+|(?:wa\\.me|chat\\.whatsapp\\.com|t\\.me|bit\\.ly)/\\S+|[a-z0-9-]+\\.(?:com|ng|net|org|co|io|shop|store)(?:/\\S*)?)");

    /**
     * X's own count: each link 23, and every character outside X's light ranges (Latin, common punctuation) 2: an
     * emoji, ✅ ✨ ⭐, the naira sign, a bullet, the "…". Over 280 by X's count, its Post button stays greyed out.
     */
    public static int xLength(String text) {
        java.util.regex.Matcher m = X_LINK.matcher(text);
        StringBuilder rest = new StringBuilder();
        int at = 0, n = 0;
        while (m.find()) {
            rest.append(text, at, m.start());
            n += 23;
            at = m.end();
        }
        rest.append(text.substring(at));
        for (int i = 0; i < rest.length(); ) {
            int cp = rest.codePointAt(i);
            i += Character.charCount(cp);
            boolean light = cp <= 4351 || cp >= 8192 && cp <= 8205 || cp >= 8208 && cp <= 8223 || cp >= 8242 && cp <= 8247;
            n += light ? 1 : 2;
        }
        return n;
    }

    /**
     * The post within X's limit: words before the AI label (hashtags at the end first) go until it fits; links and
     * the label stay. A post already within it is unchanged.
     */
    static String fitX(String text, int most) {
        if (xLength(text) <= most) {
            return text;
        }
        String tail = "";
        String body = text;
        int at = text.lastIndexOf(AI_LABEL);
        if (at >= 0) {
            tail = text.substring(at);
            body = text.substring(0, at);
        }
        java.util.List<String> words = new java.util.ArrayList<String>(java.util.Arrays.asList(body.trim().split(" ")));
        while (!words.isEmpty() && xLength(String.join(" ", words) + "\u2026" + (tail.isEmpty() ? "" : "\n\n" + tail)) > most) {
            int drop = -1;
            for (int i = words.size() - 1; i >= 0 && drop < 0; i--) {
                if (!words.get(i).matches("(?s).*(https?://|wa\\.me/|chat\\.whatsapp\\.com/).*") && !words.get(i).endsWith("WhatsApp:")) {
                    drop = i;
                }
            }
            if (drop < 0) {
                break;
            }
            words.remove(drop);
        }
        return String.join(" ", words).trim() + "\u2026" + (tail.isEmpty() ? "" : "\n\n" + tail);
    }

    static String labelled(Campaign camp, String text) {
        if (!camp.aiLabel || text.contains(AI_LABEL)) {
            return text;
        }
        return text.trim() + "\n\n" + AI_LABEL;
    }

    /** The accounts this campaign posts from that another running campaign also posts from. */
    static java.util.Set<String> sharedAccounts(java.util.List<Campaign> all, Campaign camp) {
        java.util.Set<String> mine = new java.util.LinkedHashSet<String>();
        for (Campaign.Item it : camp.planned()) {
            if (!it.handoff) {
                mine.add(it.account);
            }
        }
        java.util.Set<String> both = new java.util.LinkedHashSet<String>();
        for (Campaign other : all) {
            if (other.id.equals(camp.id) || other.status != Campaign.Status.ACTIVE) {
                continue;
            }
            for (Campaign.Item it : other.planned()) {
                if (mine.contains(it.account)) {
                    both.add(it.account);
                }
            }
        }
        return both;
    }

    /** Networks that take no post without a picture or video. */
    public static boolean needsPictureOn(String network) {
        return needsPicture(network);
    }

    /** False for a text-only post: no picture is drawn, shown or attached (the person's own picture still goes). */
    public static boolean showsPicture(Campaign camp, Campaign.Item it) {
        return it.own || !Campaign.FORMAT_TEXT.equals(camp.formatOf(it)) || needsPicture(it.network);
    }

    static boolean needsPicture(String network) {
        return "instagram".equals(network) || "tiktok".equals(network);
    }

    /**
     * Remakes a campaign's posts still to go as {@link Campaign#FORMAT_PICTURE}, {@link Campaign#FORMAT_VIDEO} or
     * {@link Campaign#FORMAT_TEXT}; posts already out stay as they went. False when it can't change (gone or done).
     */
    public static boolean setFormat(Context c, String id, String format) {
        CampaignStore store = store(c);
        Campaign camp = store.get(id);
        if (camp == null || camp.status == Campaign.Status.DONE) {
            return false;
        }
        camp.mixed = Campaign.FORMAT_MIX.equals(format);
        camp.clips = Campaign.FORMAT_VIDEO.equals(format) || camp.mixed;
        camp.textOnly = Campaign.FORMAT_TEXT.equals(format);
        if (camp.clips && ClipMusic.NONE.equals(camp.music) && camp.song.isEmpty()) {
            camp.music = "upbeat";
        }
        try {
            store.put(camp);
        } catch (IOException e) {
            return false;
        }
        return true;
    }

    /** How the campaign answers comments: "off", or a reply mode ("ask", "simple", "all"). */
    public static boolean setReplies(Context c, String id, String mode) {
        CampaignStore store = store(c);
        Campaign camp = store.get(id);
        if (camp == null || camp.status == Campaign.Status.DONE) {
            return false;
        }
        camp.engage = !"off".equals(mode);
        if (camp.engage) {
            camp.replyMode = mode;
        }
        try {
            store.put(camp);
        } catch (IOException e) {
            return false;
        }
        return true;
    }

    /** Pauses or resumes a campaign. */
    public static void setRunning(Context c, String id, boolean running) {
        CampaignStore store = store(c);
        Campaign camp = store.get(id);
        if (camp == null || camp.status == Campaign.Status.DONE) {
            return;
        }
        camp.status = running ? Campaign.Status.ACTIVE : Campaign.Status.PAUSED;
        try {
            store.put(camp);
        } catch (IOException ignored) {
            // the screen shows what was kept
        }
        arm(c, 0);
        if (camp.calendar) {
            final Context app = c.getApplicationContext();
            final Campaign now = camp;
            // paused: its events leave the calendar; resumed: they come back (off the main thread: many to write)
            new Thread(() -> CampaignCalendar.sync(app, now), "ibiko-calendar").start();
        }
    }

    private static void tell(Context c, int id, String title, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Campaigns", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("How your social media campaigns are going");
            nm.createNotificationChannel(ch);
        }
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(ai.ibiko.R.drawable.ic_send)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .build();
        try {
            ai.ibiko.main.Notices.log(c, id, n);
            nm.notify(id, n);
        } catch (SecurityException noPermission) {
            // notifications off: the campaign screen shows it
        }
    }
}
