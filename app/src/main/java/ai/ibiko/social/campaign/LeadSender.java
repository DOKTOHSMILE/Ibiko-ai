package ai.ibiko.social.campaign;

import android.content.Context;
import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialPoster;
import ai.ibiko.social.SocialWeb;
import java.io.File;
import java.io.IOException;

/**
 * Sends a lead's reply: as a comment under the post it answers, from the campaign's account (put in use for the
 * comment, the one in use before put back), within that account's comment limits. Call it off the main thread.
 */
public final class LeadSender {
    /** Pitches a campaign may send by itself in a day (only with "send without asking" on). */
    public static final int MOST_AUTO_PITCHES = 5;
    /** Answers to comments on the campaign's own posts in a day. */
    public static final int MOST_REPLIES = 15;

    private LeadSender() {
    }

    /** Counts for the Leads screen: [waiting for a tap, pitched, talking, bought, due a follow-up]. */
    public static int[] tally(java.util.List<Lead> all, long now) {
        int[] n = new int[5];
        for (Lead l : all) {
            if (l.state == Lead.State.NEW) {
                n[0]++;
            } else if (l.state == Lead.State.SENT && l.kind == Lead.Kind.LEAD) {
                n[1]++;
                n[2] += l.stage == Lead.Stage.TALKING ? 1 : 0;
                n[3] += l.stage == Lead.Stage.BOUGHT ? 1 : 0;
                n[4] += l.dueFollowUp(now) ? 1 : 0;
            }
        }
        return n;
    }

    /** Leads that need the person now: waiting for a tap, or due a follow-up. */
    public static int needYou(Context c) {
        int[] n = tally(store(c).all(), System.currentTimeMillis());
        return n[0] + n[4];
    }

    public static LeadStore store(Context c) {
        return new LeadStore(ai.ibiko.marketing.Workspace.file(c, "campaigns/leads.json").getParentFile());
    }

    /** The leads of the business a campaign is for (its client's, when it's a client's campaign). */
    public static LeadStore store(Context c, Campaign camp) {
        String id = camp == null || camp.brief == null ? "" : camp.brief.brandId;
        return new LeadStore(ai.ibiko.marketing.Workspace.file(c, ai.ibiko.marketing.Workspace.brand(c, id),
                "campaigns/leads.json").getParentFile());
    }

    /**
     * Reminds the person of pitches that went out and haven't moved on (still Contacted or Talking after
     * {@link Lead#FOLLOW_UP_MS}): one notification for all of them. Each lead is reminded twice at most.
     */
    public static synchronized int remind(Context c, long now) {
        // every business's leads: a client's pitches need following up too
        java.util.List<Lead> due = new java.util.ArrayList<Lead>();
        java.util.Map<Lead, LeadStore> from = new java.util.IdentityHashMap<Lead, LeadStore>();
        for (File f : ai.ibiko.marketing.Workspace.every(c, "campaigns/leads.json")) {
            LeadStore s = new LeadStore(f.getParentFile());
            for (Lead l : s.all()) {
                if (l.dueFollowUp(now)) {
                    due.add(l);
                    from.put(l, s);
                }
            }
        }
        if (due.isEmpty()) {
            return 0;
        }
        StringBuilder who = new StringBuilder();
        for (Lead l : due) {
            l.followUpAt = l.remindedAt > 0 ? 0 : now + Lead.FOLLOW_UP_MS; // a second reminder, then no more
            l.remindedAt = now;
            try {
                from.get(l).put(l);
            } catch (IOException ignored) {
                // reminded again next time
            }
            if (who.length() < 300) {
                String s = l.snippet.replaceAll("\\s+", " ").trim();
                who.append("• ").append(s.length() > 70 ? s.substring(0, 70) + "…" : s).append('\n');
            }
        }
        ai.ibiko.llm.ReplyNotice.show(c, "ibiko", due.size() + (due.size() == 1 ? " person" : " people")
                + " you pitched haven't moved on in 2 days. A short, friendly follow-up often wins the sale."
                + " Open Social accounts › Leads to follow up or mark how it went.\n" + who.toString().trim());
        return due.size();
    }

    /** Sends {@code lead} (its reply as it stands, edited or not) and keeps what happened. */
    public static synchronized SocialPoster.Result send(Context c, Lead lead) {
        // the reply's WhatsApp link carries the campaign's lead reference, so a chat it starts is counted (Funnel)
        Campaign camp = CampaignRunner.store(c).get(lead.campaign);
        if (camp != null && !camp.brief.chat().isEmpty() && lead.reply.contains(camp.brief.chat())) {
            lead.reply = lead.reply.replace(camp.brief.chat(), Funnel.link(camp, Funnel.leadRef(camp.id)));
        }
        SocialPoster.Result r = post(c, lead);
        lead.state = r.posted ? Lead.State.SENT : Lead.State.FAILED;
        lead.result = r.said;
        lead.sentAt = System.currentTimeMillis();
        if (r.posted && lead.kind == Lead.Kind.LEAD) {
            lead.moveTo(Lead.Stage.CONTACTED, lead.sentAt); // a reminder to follow up if nothing comes of it
        }
        try {
            store(c).put(lead);
        } catch (IOException ignored) {
            // the action log has it
        }
        return r;
    }

    private static SocialPoster.Result post(Context c, Lead lead) {
        SocialAccounts accounts = SocialWeb.accounts(c);
        SocialAccounts.Account a = accounts.get(lead.account);
        if (a == null || !a.signedIn) {
            return failed("the account that found it is " + (a == null ? "gone" : "signed out"));
        }
        if (a.platform != Platform.X && a.platform != Platform.FACEBOOK) {
            return failed("Ibiko comments itself only on Facebook and X");
        }
        if (!a.platform.owns(lead.url)) {
            return failed("the post isn't on " + a.platform.shown);
        }
        if (lead.reply == null || lead.reply.trim().isEmpty()) {
            return failed("there is no reply to send");
        }
        synchronized (SocialWeb.SWITCH) {
            return as(c, a, () -> SocialPoster.post(c, a.platform, lead.reply.trim(), null, lead.url),
                    failed("the sign-in for " + a.label + " wasn't kept"));
        }
    }

    /**
     * Does {@code work} with {@code a} in use on its network, then puts back the account in use before; {@code
     * notKept} when that account's sign-in couldn't be put in place. Holds {@link SocialWeb#SWITCH}.
     */
    public static <T> T as(Context c, SocialAccounts.Account a, java.util.function.Supplier<T> work, T notKept) {
        synchronized (SocialWeb.SWITCH) {
            SocialAccounts accounts = SocialWeb.accounts(c);
            SocialAccounts.Account before = accounts.inUse(a.platform);
            boolean switched = before == null || !before.id.equals(a.id);
            if (switched && !SocialWeb.switchTo(c, a.id)) {
                return notKept;
            }
            try {
                return work.get();
            } finally {
                if (switched && before != null) {
                    SocialWeb.switchTo(c, before.id);
                }
            }
        }
    }

    private static SocialPoster.Result failed(String why) {
        return SocialPoster.Result.failed("Not sent: " + why + ".");
    }
}
