package ai.ibiko.social.campaign;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;

/**
 * A post Ibiko couldn't put out itself, shared by the person by hand: within five minutes Ibiko looks on their
 * profile, and once the post is there it is marked posted, so it isn't brought up again.
 */
public final class HandCheck {
    static final String ACTION = "ai.ibiko.CAMPAIGN_HANDCHECK";
    private static final String KEY = "campaign_hand_checks";
    /** Looks every this long after the share, until {@link #WITHIN_MS} has passed. */
    static final long EVERY_MS = 75_000L, WITHIN_MS = 5 * 60_000L;

    private HandCheck() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("campaigns", Context.MODE_PRIVATE);
    }

    /** One waiting check: "campaign\titem\tsharedAt". */
    static String entry(String campaign, String item, long at) {
        return campaign + "\t" + item + "\t" + at;
    }

    /** Whether a check that started at {@code at} still has time to look again at {@code now}. */
    static boolean stillLooking(long at, long now) {
        return now - at < WITHIN_MS;
    }

    /**
     * The person tapped to share a post that didn't go out (Facebook, X): it is checked for on their profile. Only a
     * post with its own signed-in account can be looked for. Off the main thread.
     */
    public static void sharedByHand(Context c, String campaign, String item) {
        Campaign camp = CampaignRunner.store(c).get(campaign);
        Campaign.Item it = camp == null ? null : CampaignRunner.item(camp, item);
        if (it == null || it.handoff || it.state == Campaign.State.POSTED || it.account == null || it.account.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (HandCheck.class) {
            Set<String> all = new LinkedHashSet<String>(prefs(c).getStringSet(KEY, new LinkedHashSet<String>()));
            all.removeIf(e -> e.startsWith(campaign + "\t" + item + "\t"));
            all.add(entry(campaign, item, now));
            prefs(c).edit().putStringSet(KEY, all).apply();
        }
        it.shared = true; // not offered again while it is looked for
        it.result = "You shared it yourself. Ibiko is checking your profile for it (within 5 minutes).";
        CampaignRunner.keep(c, campaign, it);
        arm(c, now + EVERY_MS);
    }

    static void arm(Context c, long at) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        PendingIntent fire = PendingIntent.getBroadcast(c, 7, new Intent(c, CampaignRunner.class).setAction(ACTION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        CampaignRunner.alarm(am, at, fire);
    }

    /** Looks for each post shared by hand; a found one is marked posted. Off the main thread. */
    static void run(Context c) {
        Set<String> all;
        synchronized (HandCheck.class) {
            all = new LinkedHashSet<String>(prefs(c).getStringSet(KEY, new LinkedHashSet<String>()));
        }
        if (all.isEmpty()) {
            return;
        }
        if (CampaignRunner.RUNNING.get()) {
            arm(c, System.currentTimeMillis() + EVERY_MS); // a campaign run has the accounts: looked for once it's done
            return;
        }
        arm(c, System.currentTimeMillis() + EVERY_MS); // comes back even if the app is closed mid-look
        Set<String> done = new LinkedHashSet<String>();
        long now = System.currentTimeMillis();
        for (String e : all) {
            String[] p = e.split("\t");
            long at;
            try {
                at = p.length == 3 ? Long.parseLong(p[2]) : 0;
            } catch (NumberFormatException bad) {
                at = 0;
            }
            if (at == 0) {
                done.add(e);
                continue;
            }
            Campaign camp = CampaignRunner.store(c).get(p[0]);
            Campaign.Item it = camp == null ? null : CampaignRunner.item(camp, p[1]);
            SocialAccounts.Account a = it == null ? null : SocialWeb.accounts(c).get(it.account);
            if (it == null || it.state == Campaign.State.POSTED || a == null || !a.signedIn) {
                done.add(e);
                continue;
            }
            final String text = it.text;
            PostCheck.Seen seen;
            synchronized (SocialWeb.SWITCH) {
                seen = LeadSender.as(c, a, () -> PostCheck.look(c, a.platform, text), null);
            }
            if (seen != null && seen.yes()) {
                it.state = Campaign.State.POSTED;
                it.checked = 1;
                it.shared = true;
                it.url = seen.url == null ? "" : seen.url;
                it.result = "You posted it yourself, and Ibiko found it on " + a.platform.shown + " (" + a.label + ")"
                        + (it.url.isEmpty() ? "." : ": " + it.url);
                CampaignRunner.keep(c, p[0], it);
                done.add(e);
            } else if (!stillLooking(at, now + EVERY_MS)) {
                it.result = "You shared it yourself, but Ibiko couldn't find it on your " + a.platform.shown
                        + " profile within 5 minutes. If it's there, tap the post and choose \"I posted it myself\".";
                CampaignRunner.keep(c, p[0], it);
                done.add(e);
            }
        }
        boolean more;
        synchronized (HandCheck.class) {
            Set<String> now2 = new LinkedHashSet<String>(prefs(c).getStringSet(KEY, new LinkedHashSet<String>()));
            now2.removeAll(done);
            prefs(c).edit().putStringSet(KEY, now2).apply();
            more = !now2.isEmpty();
        }
        if (more) {
            arm(c, System.currentTimeMillis() + EVERY_MS);
        }
    }
}
