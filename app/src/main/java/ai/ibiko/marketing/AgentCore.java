package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The marketing agent's core: takes a planned list of steps, runs what the owner's autonomy level allows, holds the
 * rest for their yes, keeps spending under the daily and monthly caps, and writes every step to the ledger.
 */
public final class AgentCore {
    /** How much Ibiko may do on its own. */
    public enum Autonomy {
        /** Only reading runs alone; every draft, post and payment waits for the owner. */
        ASK_ALL,
        /** Reading and drafting run alone; posting and spending wait. The default. */
        ASK_OUTWARD,
        /** Everything runs alone within the spending caps. */
        AUTO
    }

    /** One step of a plan: a tool, its arguments and why it is wanted. */
    public static final class Step {
        public final String tool, why;
        public final Map<String, String> args;

        public Step(String tool, Map<String, String> args, String why) {
            this.tool = tool == null ? "" : tool;
            this.args = args == null ? new TreeMap<String, String>() : new TreeMap<String, String>(args);
            this.why = why == null ? "" : why;
        }
    }

    /** What a run did: the steps done (with what they said), the ones waiting for the owner, the ones refused. */
    public static final class Outcome {
        public final List<String> done = new ArrayList<String>(), refused = new ArrayList<String>();
        public final List<Step> waiting = new ArrayList<Step>();
    }

    static final long DAY_MS = 24 * 3_600_000L;

    private final ToolRegistry tools;
    private final ActionLedger ledger;
    public Autonomy autonomy = Autonomy.ASK_OUTWARD;
    /** Most naira spent in a day, on one campaign, and in 30 days without asking (0: never spend without asking). */
    public long dayCap, campaignCap, monthCap;
    /** Action permissions: tools the owner lets run without asking (spending still keeps to the caps). */
    public final java.util.Set<String> free = new java.util.HashSet<String>();
    /** Approval policy: these always need the owner's tap, whatever the level. */
    public boolean askSpend, askFirstContact = true, askPublish;
    /** The emergency stop: nothing runs on its own until the owner resumes. */
    public boolean stopped;

    public AgentCore(ToolRegistry tools, ActionLedger ledger) {
        this.tools = tools;
        this.ledger = ledger;
    }

    /** Runs the plan's steps in order, as far as the autonomy level and the caps allow. */
    public Outcome run(List<Step> plan, long now) {
        Outcome o = new Outcome();
        for (Step s : plan) {
            Tool t = tools.get(s.tool);
            if (t == null) {
                o.refused.add(s.tool + ": no such tool");
                log(s, null, "refused", "no such tool", 0, now);
                continue;
            }
            long cost = Math.max(0, t.cost(s.args));
            String hold = hold(s, t, cost, now);
            if (hold != null) {
                o.waiting.add(s); // only the owner can say yes
                log(s, t, "waiting", hold, cost, now);
                continue;
            }
            Tool.Result r = t.run(s.args);
            log(s, t, r.ok ? "done" : "failed", r.said, cost, now, "auto (" + autonomy + ")");
            (r.ok ? o.done : o.refused).add(s.tool + ": " + r.said);
        }
        return o;
    }

    /** The owner said yes to a waiting step: it runs now, whatever the level, and the ledger says who allowed it. */
    public Tool.Result approve(Step s, long now) {
        Tool t = tools.get(s.tool);
        if (t == null) {
            return new Tool.Result(false, "no such tool");
        }
        Tool.Result r = t.run(s.args);
        log(s, t, r.ok ? "done" : "failed", r.said, Math.max(0, t.cost(s.args)), now, "owner");
        return r;
    }

    /** Why this step must wait for the owner, or null when it may run now. */
    String hold(Step s, Tool t, long cost, long now) {
        Tool.Permission p = t.permission();
        if (stopped && p != Tool.Permission.READ) {
            return "everything is stopped";
        }
        if (p == Tool.Permission.SPEND) {
            if (askSpend) {
                return "spending always needs your yes";
            }
            String over = overCap(cost, now, s.args.get("campaign"));
            if (over != null) {
                return over;
            }
        }
        if (askFirstContact && "true".equals(s.args.get("first_contact"))) {
            return "a first message to someone new needs your yes";
        }
        if (askPublish && p == Tool.Permission.PUBLISH) {
            return "posting publicly needs your yes";
        }
        if (free.contains(s.tool)) {
            return null;
        }
        return needsOwner(p) ? "needs your yes" : null;
    }

    boolean needsOwner(Tool.Permission p) {
        switch (autonomy) {
            case ASK_ALL: return p != Tool.Permission.READ;
            case ASK_OUTWARD: return p.outward();
            default: return p == Tool.Permission.SPEND && dayCap <= 0;
        }
    }

    /** Why this spend would break a cap, or null when it fits. */
    String overCap(long cost, long now) {
        return overCap(cost, now, null);
    }

    String overCap(long cost, long now, String campaign) {
        if (cost <= 0) {
            return null;
        }
        if (campaign != null && !campaign.isEmpty() && ledger.spentOn(campaign) + cost > campaignCap) {
            return "over the cap of ₦" + campaignCap + " for one campaign";
        }
        if (ledger.spent(now - DAY_MS) + cost > dayCap) {
            return "over the daily cap of ₦" + dayCap;
        }
        if (ledger.spent(now - 30 * DAY_MS) + cost > monthCap) {
            return "over the monthly cap of ₦" + monthCap;
        }
        return null;
    }

    private void log(Step s, Tool t, String outcome, String said, long cost, long now) {
        log(s, t, outcome, said, cost, now, "");
    }

    private void log(Step s, Tool t, String outcome, String said, long cost, long now, String allowed) {
        ActionLedger.Entry e = new ActionLedger.Entry();
        e.at = now;
        e.tool = s.tool;
        e.args = s.args.toString();
        e.allowed = allowed;
        e.outcome = outcome;
        e.said = said;
        e.cost = cost;
        ledger.add(e);
    }
}
