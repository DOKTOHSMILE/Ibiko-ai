package ai.ibiko.social.campaign;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import ai.ibiko.social.SocialAccounts;

/**
 * What a screen shows, as a chat reply: "/today", "/leads", "/campaigns", "/products" and "/accounts" typed in the chat
 * answer in words instead of opening the screen (the screens are still a tap away on the campaign pages). Pure Java.
 */
public final class ScreenReport {
    private ScreenReport() {
    }

    public static final String TODAY = "today", LEADS = "leads", CAMPAIGNS = "campaigns", PRODUCTS = "products", ACCOUNTS = "accounts";

    /** The report a slash message asks for ("/today"), or null when it isn't one. */
    public static String which(String text) {
        String t = text == null ? "" : text.trim().toLowerCase(Locale.US);
        if (!t.startsWith("/")) {
            return null;
        }
        t = t.substring(1).trim();
        if (t.equals("social accounts")) {
            return ACCOUNTS;
        }
        for (String k : new String[]{TODAY, LEADS, CAMPAIGNS, PRODUCTS, ACCOUNTS}) {
            if (t.equals(k)) {
                return k;
            }
        }
        return null;
    }

    private static DateFormat time(TimeZone zone) {
        DateFormat f = new SimpleDateFormat("h:mm a", Locale.US);
        f.setTimeZone(zone);
        return f;
    }

    private static DateFormat day(TimeZone zone) {
        DateFormat f = new SimpleDateFormat("EEE d MMM, h:mm a", Locale.US);
        f.setTimeZone(zone);
        return f;
    }

    private static String cut(String s, int most) {
        String t = s == null ? "" : s.replaceAll("\\s+", " ").trim();
        return t.length() <= most ? t : t.substring(0, most - 1).trim() + "…";
    }

    private static String state(Campaign.State s) {
        switch (s) {
            case POSTED: return "Posted";
            case FAILED: return "Didn't go out";
            case SKIPPED: return "Skipped";
            default: return "To go";
        }
    }

    private static String name(Campaign c) {
        return c.name == null || c.name.trim().isEmpty() ? "Untitled campaign" : c.name.trim();
    }

    /** Today's posts across the running campaigns, in time order, with what happened to each. */
    public static String today(List<Campaign> all, long now, TimeZone zone) {
        TodaySummary s = TodaySummary.of(all, now, zone);
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long start = cal.getTimeInMillis(), end = start + 24 * 3_600_000L;
        List<Object[]> rows = new ArrayList<Object[]>();
        for (Campaign c : all) {
            if (c.status != Campaign.Status.ACTIVE) {
                continue;
            }
            for (Campaign.Item it : c.items) {
                boolean late = it.state == Campaign.State.PLANNED && it.at < now - LatePosts.LATE_MS;
                if (it.at >= start && it.at < end || late) {
                    rows.add(new Object[]{it.at, c, it, late});
                }
            }
        }
        Collections.sort(rows, (x, y) -> Long.compare((Long) x[0], (Long) y[0]));
        StringBuilder b = new StringBuilder("**Today's posts**\n");
        b.append(s.posted).append(" posted · ").append(s.toGo).append(" to go · ").append(s.late).append(" late · ")
                .append(s.failed).append(" didn't go out\n").append(s.headline(time(zone))).append('.');
        if (rows.isEmpty()) {
            return b.append("\n\nNo posts are planned for today.").toString();
        }
        DateFormat t = time(zone), d = day(zone);
        for (Object[] r : rows) {
            Campaign c = (Campaign) r[1];
            Campaign.Item it = (Campaign.Item) r[2];
            boolean late = (Boolean) r[3];
            b.append("\n\n• ").append(it.at >= start ? t.format(new Date(it.at)) : d.format(new Date(it.at)))
                    .append(" · ").append(CampaignRunner.shown(it.network)).append(" · ")
                    .append(late ? "Late" : state(it.state)).append(" · ").append(name(c))
                    .append("\n  ").append(cut(it.text, 140));
            if (it.state == Campaign.State.FAILED && it.result != null && !it.result.isEmpty()) {
                b.append("\n  Why: ").append(cut(it.result, 120));
            }
            if (it.url != null && !it.url.isEmpty()) {
                b.append("\n  ").append(it.url);
            }
        }
        if (s.late > 0 || s.failed > 0) {
            b.append("\n\nSay “post the late ones now” or “try again”, or open Today from the campaign page.");
        }
        return b.toString();
    }

    /** Every campaign: where it stands, its posts so far and the next one. */
    public static String campaigns(List<Campaign> all, long now, TimeZone zone) {
        if (all.isEmpty()) {
            return "You have no campaigns yet. Say “start a campaign for …” and I'll plan one.";
        }
        DateFormat d = day(zone);
        StringBuilder b = new StringBuilder("**Your campaigns** (" + all.size() + ")");
        for (Campaign c : all) {
            int posted = 0, toGo = 0, failed = 0;
            long next = 0;
            java.util.Set<String> nets = new java.util.LinkedHashSet<String>();
            for (Campaign.Item it : c.items) {
                nets.add(CampaignRunner.shown(it.network));
                if (it.state == Campaign.State.POSTED) {
                    posted++;
                } else if (it.state == Campaign.State.FAILED) {
                    failed++;
                } else if (it.state == Campaign.State.PLANNED) {
                    toGo++;
                    if (it.at >= now && (next == 0 || it.at < next)) {
                        next = it.at;
                    }
                }
            }
            String status = c.status == Campaign.Status.ACTIVE ? "Running" : c.status == Campaign.Status.PAUSED ? "Paused"
                    : c.status == Campaign.Status.DONE ? "Finished" : "Draft (waiting for your approval)";
            b.append("\n\n**").append(name(c)).append("** · ").append(status)
                    .append("\n").append(c.days).append(" days, ").append(c.perDay).append(c.perDay == 1 ? " post" : " posts").append(" a day");
            if (!nets.isEmpty()) {
                b.append(" on ").append(String.join(", ", nets));
            }
            b.append("\nPosts: ").append(posted).append(" posted, ").append(toGo).append(" to go")
                    .append(failed > 0 ? ", " + failed + " didn't go out" : "");
            if (next > 0 && c.status == Campaign.Status.ACTIVE) {
                b.append("\nNext post: ").append(d.format(new Date(next)));
            }
            if (c.brief != null && !c.brief.goal.isEmpty()) {
                b.append("\nGoal: ").append(cut(c.brief.goal, 100));
            }
        }
        return b.toString();
    }

    /** The people found and contacted, by stage, newest first. */
    public static String leads(List<Lead> all, List<Campaign> campaigns, long now, TimeZone zone) {
        List<Lead> leads = new ArrayList<Lead>();
        for (Lead l : all) {
            if (l.kind == Lead.Kind.LEAD && l.state != Lead.State.DISMISSED) {
                leads.add(l);
            }
        }
        if (leads.isEmpty()) {
            return "No leads yet. A running campaign with “find people” on looks for people asking about what you offer.";
        }
        Collections.sort(leads, (x, y) -> Long.compare(y.at, x.at));
        int fresh = 0, contacted = 0, talking = 0, bought = 0, no = 0, due = 0;
        for (Lead l : leads) {
            if (l.state == Lead.State.NEW) {
                fresh++;
            } else if (l.state == Lead.State.SENT) {
                switch (l.stage) {
                    case TALKING: talking++; break;
                    case BOUGHT: bought++; break;
                    case NOT_INTERESTED: no++; break;
                    default: contacted++;
                }
            }
            if (l.dueFollowUp(now)) {
                due++;
            }
        }
        StringBuilder b = new StringBuilder("**Your leads** (" + leads.size() + ")\n");
        b.append(fresh).append(" new · ").append(contacted).append(" contacted · ").append(talking).append(" talking · ")
                .append(bought).append(" bought · ").append(no).append(" not interested");
        if (due > 0) {
            b.append("\n").append(due).append(due == 1 ? " needs" : " need").append(" a follow-up now.");
        }
        DateFormat d = day(zone);
        int shown = Math.min(10, leads.size());
        for (int i = 0; i < shown; i++) {
            Lead l = leads.get(i);
            String camp = "";
            for (Campaign c : campaigns) {
                if (c.id.equals(l.campaign)) {
                    camp = name(c);
                }
            }
            b.append("\n\n• ").append(CampaignRunner.shown(l.network)).append(" · ")
                    .append(l.state == Lead.State.NEW ? "New" : l.state == Lead.State.FAILED ? "Message didn't go" : l.stageShown())
                    .append(" · ").append(d.format(new Date(l.at))).append(camp.isEmpty() ? "" : " · " + camp);
            if (!l.snippet.isEmpty()) {
                b.append("\n  “").append(cut(l.snippet, 120)).append("”");
            }
            if (!l.why.isEmpty()) {
                b.append("\n  Why: ").append(cut(l.why, 100));
            }
            if (!l.url.isEmpty()) {
                b.append("\n  ").append(l.url);
            }
        }
        if (leads.size() > shown) {
            b.append("\n\n…and ").append(leads.size() - shown).append(" more on the Leads page.");
        }
        return b.toString();
    }

    /** The products in the catalog, with price and description. */
    public static String products(List<Product> all) {
        if (all.isEmpty()) {
            return "Your product list is empty. Add products (name, price, photo) from the campaign page, and campaigns will post about them.";
        }
        StringBuilder b = new StringBuilder("**Your products** (" + all.size() + ")");
        for (Product p : all) {
            b.append("\n\n• **").append(cut(p.name, 80)).append("**");
            if (!p.price.isEmpty()) {
                b.append(" · ").append(p.price);
            }
            if (!p.about.isEmpty()) {
                b.append("\n  ").append(cut(p.about, 160));
            }
            if (!p.photo.isEmpty()) {
                b.append("\n  Has a photo");
            }
        }
        return b.toString();
    }

    /** The social accounts on this phone: signed in or not, and which one is in use on each network. */
    public static String accounts(List<SocialAccounts.Account> all) {
        if (all.isEmpty()) {
            return "No social accounts are added yet. Add one under Social accounts, sign in once, and I can post for you.";
        }
        StringBuilder b = new StringBuilder("**Your social accounts** (" + all.size() + ")");
        int out = 0;
        for (SocialAccounts.Account a : all) {
            boolean self = a.platform == ai.ibiko.social.Platform.FACEBOOK || a.platform == ai.ibiko.social.Platform.X;
            b.append("\n\n• ").append(a.platform.shown).append(" · ").append(cut(a.label, 60))
                    .append("\n  ").append(a.signedIn ? "Signed in" : "Signed out: sign in again under Social accounts")
                    .append(a.inUse ? " · the one in use" : "")
                    .append("\n  ").append(self ? "I post for you here." : "I prepare the post and you share it from the app.");
            if (!a.signedIn) {
                out++;
            }
        }
        if (out > 0) {
            b.append("\n\n").append(out).append(out == 1 ? " account is" : " accounts are").append(" signed out, so posts there won't go out.");
        }
        return b.toString();
    }
}
