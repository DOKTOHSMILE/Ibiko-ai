package ai.ibiko.marketing;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.TimeZone;

import ai.ibiko.social.ApiPoster;
import ai.ibiko.social.Platform;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Sales;
import ai.ibiko.social.campaign.TodaySummary;

/** The app's marketing abilities as agent tools, and the agent core set up with the owner's autonomy level. */
public final class MarketingTools {
    private MarketingTools() {
    }

    public static final String PREFS = "ibiko_agent", AUTONOMY = "autonomy", DAY_CAP = "day_cap", MONTH_CAP = "month_cap",
            CAMPAIGN_CAP = "campaign_cap", FREE = "free_tools", ASK_SPEND = "ask_spend", ASK_FIRST = "ask_first_contact",
            ASK_PUBLISH = "ask_publish";

    public static ToolRegistry registry(final Context c) {
        final Context app = c.getApplicationContext();
        return new ToolRegistry()
                .add(new Simple("today", "what goes out today: posted, to go, failed (no args)", Tool.Permission.READ) {
                    public Result run(Map<String, String> a) {
                        TodaySummary t = TodaySummary.of(CampaignRunner.store(app).all(), System.currentTimeMillis(),
                                TimeZone.getDefault());
                        return new Result(true, t.posted + " posted, " + t.toGo + " to go, " + t.failed + " failed today");
                    }
                })
                .add(new Simple("research", "web research on a product: online prices and buyer complaints, kept as"
                        + " assumed facts (args: product, city)", Tool.Permission.READ) {
                    public Result run(Map<String, String> a) {
                        final ai.ibiko.net.WebSearch.Settings web = new ai.ibiko.connect.ConnectorStore(app).webSearch();
                        ResearchAgent.Findings f = ResearchAgent.run(a.getOrDefault("product", ""), a.getOrDefault("city", ""),
                                (q, most) -> ai.ibiko.net.WebSearch.search(q, ai.ibiko.connect.Connectors.https(), web, most),
                                System.currentTimeMillis());
                        MarketingMemory memory = MarketingMemory.of(app);
                        for (MarketingMemory.Fact fact : f.facts) {
                            try {
                                memory.learn(fact);
                            } catch (IOException e) {
                                return new Result(false, "the findings couldn't be saved");
                            }
                        }
                        return new Result(true, f.text());
                    }
                })
                .add(new Simple("record_sale", "records a sale (args: amount in naira, product id, campaign id)",
                        Tool.Permission.DRAFT) {
                    public Result run(Map<String, String> a) {
                        Sales.Sale s = new Sales.Sale();
                        s.at = System.currentTimeMillis();
                        try {
                            s.amount = Long.parseLong(a.getOrDefault("amount", "0").replaceAll("[^0-9]", ""));
                        } catch (NumberFormatException e) {
                            return new Result(false, "the amount isn't a number");
                        }
                        s.product = a.getOrDefault("product", "");
                        s.campaign = a.getOrDefault("campaign", "");
                        try {
                            CampaignRunner.sales(app).add(s);
                        } catch (IOException e) {
                            return new Result(false, "the sale couldn't be saved");
                        }
                        String left = ai.ibiko.social.campaign.Stock.sold(app, s.product); // the count follows the sale
                        return new Result(true, "sale of " + Sales.naira(s.amount) + " recorded" + (left.isEmpty() ? "" : ". " + left));
                    }
                })
                .add(new Simple("post", "posts on the Facebook Page or X through its API (args: network facebook|x, text)",
                        Tool.Permission.PUBLISH) {
                    public Result run(Map<String, String> a) {
                        Platform p = "x".equals(a.get("network")) ? Platform.X : Platform.FACEBOOK;
                        if (!ApiPoster.ready(app, p)) {
                            return new Result(false, "no " + p.shown + " key saved in Settings");
                        }
                        ApiPoster.Sent s = ApiPoster.post(app, p, a.getOrDefault("text", ""), null);
                        return new Result(s.ok, s.ok ? "posted on " + p.shown + (s.url.isEmpty() ? "" : ": " + s.url) : s.why);
                    }
                });
    }

    /** The agent core with the owner's level and caps (asking before posting or spending, until they change it). */
    public static AgentCore core(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        AgentCore core = new AgentCore(registry(c), new ActionLedger(new File(c.getFilesDir(), "agent/ledger.jsonl")));
        try {
            core.autonomy = AgentCore.Autonomy.valueOf(p.getString(AUTONOMY, AgentCore.Autonomy.ASK_OUTWARD.name()));
        } catch (IllegalArgumentException e) {
            core.autonomy = AgentCore.Autonomy.ASK_OUTWARD;
        }
        core.dayCap = p.getLong(DAY_CAP, 0);
        core.monthCap = p.getLong(MONTH_CAP, 0);
        core.campaignCap = p.getLong(CAMPAIGN_CAP, 0);
        core.free.addAll(p.getStringSet(FREE, new java.util.HashSet<String>()));
        core.askSpend = p.getBoolean(ASK_SPEND, true);
        core.askFirstContact = p.getBoolean(ASK_FIRST, true);
        core.askPublish = p.getBoolean(ASK_PUBLISH, false);
        core.stopped = c.getSharedPreferences("ibiko_home", Context.MODE_PRIVATE).contains("stopped"); // Home's emergency stop
        return core;
    }

    /** A free tool with its name, one-line schema and permission. */
    abstract static class Simple implements Tool {
        private final String name, schema;
        private final Permission permission;

        Simple(String name, String schema, Permission permission) {
            this.name = name;
            this.schema = schema;
            this.permission = permission;
        }

        public String name() {
            return name;
        }

        public String schema() {
            return schema;
        }

        public Permission permission() {
            return permission;
        }

        public long cost(Map<String, String> args) {
            return 0;
        }
    }
}
