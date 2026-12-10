package ai.ibiko.social.campaign;

import android.content.Context;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import ai.ibiko.social.SocialAccounts;

/**
 * Before a campaign starts (and on its page while it runs): what would stop a post from going out, each with its fix.
 * Accounts signed out or removed, pictures not drawn, posts already past their time, and the phone's own settings
 * (battery saving, notifications, exact alarms). Problems come first; tips after.
 */
public final class CampaignHealth {
    private CampaignHealth() {
    }

    public enum Fix { ACCOUNTS, PICTURES, KEEP_RUNNING, NOTIFICATIONS, ALARMS, CAMPAIGN, CALENDAR }

    public static final class Issue {
        public final boolean problem;
        public final String text;
        public final Fix fix;

        Issue(boolean problem, String text, Fix fix) {
            this.problem = problem;
            this.text = text;
            this.fix = fix;
        }

        /** The fix's button. */
        public String button() {
            switch (fix) {
                case ACCOUNTS: return "Open accounts";
                case PICTURES: return "Draw them now";
                case KEEP_RUNNING: return "Keep Ibiko running";
                case NOTIFICATIONS: return "Turn on notifications";
                case ALARMS: return "Allow alarms";
                case CALENDAR: return "Add to calendar";
                default: return "Open the campaign";
            }
        }
    }

    /** What the phone says, gathered once (so the check itself can be tested off a phone). */
    public static final class Phone {
        public boolean batteryExempt = true, notifications = true, exactAlarms = true, strictMaker;
        public String maker = "This phone";
    }

    /** How Ibiko finds an account: null when it isn't there any more. */
    public interface Accounts {
        SocialAccounts.Account get(String id);
    }

    /** The posts still to go that need a picture and have none drawn yet. */
    static int undrawn(Campaign c) {
        int n = 0;
        for (Campaign.Item it : c.planned()) {
            if (it.own || it.imageHtml.isEmpty()) {
                continue;
            }
            if (it.imagePath.isEmpty() || !new File(it.imagePath).isFile()) {
                n++;
            }
        }
        return n;
    }

    /** Everything that would hold the campaign's posts back, problems first. */
    public static List<Issue> check(Campaign c, Accounts accounts, Phone phone, long now) {
        List<Issue> out = new ArrayList<Issue>();
        Map<String, Integer> uses = new LinkedHashMap<String, Integer>();
        int past = 0;
        for (Campaign.Item it : c.planned()) {
            if (!it.handoff && it.account != null && !it.account.isEmpty()) {
                uses.merge(it.account, 1, Integer::sum);
            }
            past += it.at < now - LatePosts.LATE_MS ? 1 : 0;
        }
        for (Map.Entry<String, Integer> e : uses.entrySet()) {
            SocialAccounts.Account a = accounts == null ? null : accounts.get(e.getKey());
            String n = e.getValue() + (e.getValue() == 1 ? " post uses it" : " posts use it");
            if (a == null) {
                out.add(new Issue(true, "An account this campaign posts from was removed: " + n + ".", Fix.ACCOUNTS));
            } else if (!a.signedIn) {
                out.add(new Issue(true, a.platform.shown + " (" + a.label + ") is signed out: " + n + ".", Fix.ACCOUNTS));
            }
        }
        int undrawn = undrawn(c);
        if (undrawn > 0) {
            out.add(new Issue(true, undrawn + (undrawn == 1 ? " picture isn't" : " pictures aren't") + " drawn yet.",
                    Fix.PICTURES));
        }
        if (past > 0) {
            out.add(new Issue(true, past + (past == 1 ? " post is" : " posts are") + " already past their time: move"
                    + (past == 1 ? " it" : " them") + " or let " + (past == 1 ? "it" : "them") + " go out now.", Fix.CAMPAIGN));
        }
        if (!phone.batteryExempt) {
            out.add(new Issue(true, "Battery saving can pause Ibiko, and posts wait until you open it.", Fix.KEEP_RUNNING));
        }
        if (!phone.notifications) {
            out.add(new Issue(true, "Notifications are off: Ibiko can't tell you when a post fails or a lead writes.",
                    Fix.NOTIFICATIONS));
        }
        if (!phone.exactAlarms) {
            out.add(new Issue(false, "Exact alarms are off: posts may go out a few minutes after their time.", Fix.ALARMS));
        }
        if (phone.strictMaker && phone.batteryExempt) {
            out.add(new Issue(false, phone.maker + " can pause apps on top of Android: allow Ibiko in auto-start.",
                    Fix.KEEP_RUNNING));
        }
        if (!c.calendar && !c.planned().isEmpty()) {
            out.add(new Issue(false, "Put its posts in your calendar: a reminder comes even if the phone pauses Ibiko.",
                    Fix.CALENDAR));
        }
        return out;
    }

    /** The check on this phone. */
    public static List<Issue> check(Context ctx, Campaign c) {
        Phone p = new Phone();
        p.batteryExempt = ai.ibiko.main.StayAwake.exempt(ctx);
        String family = ai.ibiko.main.StayAwake.family();
        p.strictMaker = ai.ibiko.main.StayAwake.strict(family);
        p.maker = ai.ibiko.main.StayAwake.label(family);
        try {
            android.app.NotificationManager nm = ctx.getSystemService(android.app.NotificationManager.class);
            p.notifications = nm == null || nm.areNotificationsEnabled();
            android.app.AlarmManager am = ctx.getSystemService(android.app.AlarmManager.class);
            p.exactAlarms = am == null || am.canScheduleExactAlarms();
        } catch (RuntimeException ignored) {
            // can't be told: no problem shown
        }
        final SocialAccounts all = ai.ibiko.social.SocialWeb.accounts(ctx);
        return check(c, all::get, p, System.currentTimeMillis());
    }

    /** How many of the issues are problems (not tips). */
    public static int problems(List<Issue> issues) {
        int n = 0;
        for (Issue i : issues) {
            n += i.problem ? 1 : 0;
        }
        return n;
    }

    /** Draws the pictures still missing (slow: off the main thread). How many were drawn. */
    public static int draw(Context ctx, String campaignId) {
        Campaign c = CampaignRunner.store(ctx).get(campaignId);
        if (c == null) {
            return 0;
        }
        int n = 0;
        for (Campaign.Item it : c.planned()) {
            if (!it.own && !it.imageHtml.isEmpty() && (it.imagePath.isEmpty() || !new File(it.imagePath).isFile())
                    && CampaignRunner.pictureOf(ctx, c, it) != null) {
                CampaignRunner.keep(ctx, c.id, it); // the drawn picture's file, saved with the post
                n++;
            }
        }
        return n;
    }
}
