package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class AgentCoreTest {
    private static Tool tool(String name, Tool.Permission p, long cost, List<String> ran) {
        return new Tool() {
            public String name() { return name; }
            public String schema() { return "test tool"; }
            public Permission permission() { return p; }
            public long cost(Map<String, String> a) { return cost; }
            public Result run(Map<String, String> a) { ran.add(name); return new Result(true, name + " ok"); }
        };
    }

    private static AgentCore core(List<String> ran, File dir) {
        ToolRegistry r = new ToolRegistry()
                .add(tool("read", Tool.Permission.READ, 0, ran))
                .add(tool("draft", Tool.Permission.DRAFT, 0, ran))
                .add(tool("post", Tool.Permission.PUBLISH, 0, ran))
                .add(tool("boost", Tool.Permission.SPEND, 5000, ran));
        return new AgentCore(r, new ActionLedger(new File(dir, "ledger.jsonl")));
    }

    private static List<AgentCore.Step> plan(String... names) {
        List<AgentCore.Step> out = new ArrayList<AgentCore.Step>();
        for (String n : names) {
            out.add(new AgentCore.Step(n, new HashMap<String, String>(), "because"));
        }
        return out;
    }

    @Test
    public void byDefaultPostingAndSpendingWaitForTheOwner() throws Exception {
        File dir = Files.createTempDirectory("core").toFile();
        List<String> ran = new ArrayList<String>();
        AgentCore c = core(ran, dir);
        AgentCore.Outcome o = c.run(plan("read", "draft", "post", "boost", "nope"), 1000);
        assertEquals(Arrays.asList("read", "draft"), ran);
        assertEquals(2, o.waiting.size());
        assertEquals(1, o.refused.size());
        assertTrue(c.approve(o.waiting.get(0), 2000).ok);
        assertEquals("post", ran.get(2));
        List<ActionLedger.Entry> log = new ActionLedger(new File(dir, "ledger.jsonl")).all();
        assertEquals(6, log.size());
        assertEquals("owner", log.get(5).allowed);
    }

    @Test
    public void autopilotSpendsOnlyWithinTheCaps() throws Exception {
        File dir = Files.createTempDirectory("core").toFile();
        List<String> ran = new ArrayList<String>();
        AgentCore c = core(ran, dir);
        c.autonomy = AgentCore.Autonomy.AUTO;
        c.dayCap = 8000;
        c.monthCap = 50000;
        AgentCore.Outcome o = c.run(plan("post", "boost", "boost"), 1000);
        assertEquals(Arrays.asList("post", "boost"), ran); // the second ₦5,000 would pass ₦8,000 today
        assertEquals(1, o.waiting.size());
        assertEquals(5000, new ActionLedger(new File(dir, "ledger.jsonl")).spent(0));
    }

    @Test
    public void askAllHoldsEvenDrafts() throws Exception {
        List<String> ran = new ArrayList<String>();
        AgentCore c = core(ran, Files.createTempDirectory("core").toFile());
        c.autonomy = AgentCore.Autonomy.ASK_ALL;
        assertEquals(3, c.run(plan("read", "draft", "post", "boost"), 1000).waiting.size());
        assertEquals(Arrays.asList("read"), ran);
    }

    @Test
    public void theControlsHoldWhatTheOwnerChose() throws Exception {
        File dir = Files.createTempDirectory("core").toFile();
        List<String> ran = new ArrayList<String>();
        AgentCore c = core(ran, dir);
        c.autonomy = AgentCore.Autonomy.AUTO;
        c.dayCap = 100000;
        c.monthCap = 100000;
        c.campaignCap = 8000;
        List<AgentCore.Step> p = new ArrayList<AgentCore.Step>();
        for (int i = 0; i < 2; i++) {
            Map<String, String> a = new HashMap<String, String>();
            a.put("campaign", "c1");
            p.add(new AgentCore.Step("boost", a, "because"));
        }
        assertEquals(1, c.run(p, 1000).waiting.size()); // the second ₦5,000 passes ₦8,000 for campaign c1
        assertEquals(5000, new ActionLedger(new File(dir, "ledger.jsonl")).spentOn("c1"));
        assertEquals(0, new ActionLedger(new File(dir, "ledger.jsonl")).spentOn("c"));

        c.askSpend = true;
        assertEquals(1, c.run(plan("boost"), 2000).waiting.size());
        c.askPublish = true;
        assertEquals(1, c.run(plan("post"), 2000).waiting.size());

        AgentCore ask = core(ran, dir);
        ask.free.add("post");
        Map<String, String> first = new HashMap<String, String>();
        first.put("first_contact", "true");
        assertEquals(0, ask.run(plan("post"), 3000).waiting.size()); // allowed without asking
        assertEquals(1, ask.run(java.util.Collections.singletonList(new AgentCore.Step("post", first, "new")), 3000).waiting.size());

        ask.stopped = true;
        ran.clear();
        assertEquals(3, ask.run(plan("read", "draft", "post", "boost"), 4000).waiting.size());
        assertEquals(Arrays.asList("read"), ran);
    }
}
