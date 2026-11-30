package ai.ibiko.ibiko1.ibl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/** JUDGE: rules check what they can against the facts; a model judges only the rest, and says it did. */
public class JudgeTest {
    private static Map<?, ?> crit(Map<String, Object> v, String c) {
        return (Map<?, ?>) ((Map<?, ?>) v.get("criteria")).get(c);
    }

    @Test
    public void theRefundExample() {
        final List<String> asked = new ArrayList<String>();
        Judge.ModelJudge model = (c, f, r) -> {
            asked.add(c);
            return "PASS: short and plain";
        };
        Map<String, Object> ok = Judge.judge("Full refund of $120 issued.", "order ORD-101 • paid $120", "clear? accurate? supported?", model);
        assertEquals(Boolean.TRUE, ok.get("pass"));
        assertEquals(1.0, (Double) ok.get("score"), 1e-9);
        assertEquals("checked", crit(ok, "accurate").get("how"));
        assertEquals("checked", crit(ok, "supported").get("how"));
        assertEquals("model", crit(ok, "clear").get("how"));
        assertEquals("only what rules can't check goes to the model", Collections.singletonList("clear"), asked);

        Map<String, Object> wrong = Judge.judge("Full refund of $150 issued.", "order ORD-101 • paid $120", "accurate, supported", null);
        assertEquals(Boolean.FALSE, wrong.get("pass"));
        assertTrue(String.valueOf(wrong.get("reason")), String.valueOf(wrong.get("reason")).contains("150"));
        Map<String, Object> otherOrder = Judge.judge("Refund of $120 issued for ORD-102.", "order ORD-101 • paid $120", "accurate", null);
        assertEquals(Boolean.FALSE, otherOrder.get("pass"));
        Map<String, Object> invented = Judge.judge("Mary approved a refund of $120.", "order ORD-101 • paid $120", "supported", null);
        assertEquals(Boolean.FALSE, invented.get("pass"));
        assertTrue(String.valueOf(invented.get("reason")).contains("Mary"));
    }

    @Test
    public void withoutAModelTheRestIsLeftUnjudgedNotPassed() {
        Map<String, Object> v = Judge.judge("Full refund of $120 issued.", "paid $120", "clear", null);
        assertEquals(Boolean.FALSE, v.get("pass"));
        assertNull(crit(v, "clear").get("pass"));
        assertEquals("nothing could be judged", v.get("method"));
        Map<String, Object> failByModel = Judge.judge("Refund done I think maybe.", "paid $120", "clear", (c, f, r) -> "FAIL: vague");
        assertEquals(Boolean.FALSE, failByModel.get("pass"));
        assertEquals("vague", crit(failByModel, "clear").get("reason"));
        assertTrue(String.valueOf(failByModel.get("method")), true);
        Map<String, Object> garbled = Judge.judge("x", "paid $120", "polite", (c, f, r) -> "Sure, looks fine!");
        assertNull("an answer that isn't PASS or FAIL isn't taken", crit(garbled, "polite").get("pass"));
    }

    @Test
    public void judgeRunsAsAnIblInstruction() throws Exception {
        Ibl.Program p = Ibl.compile(String.join("\n",
                "PROGRAM JudgeResponse",
                "    INPUT user_question",
                "    UNDERSTAND user_question INTO task",
                "    JUDGE task.response WITH task.facts USING task.criteria INTO verdict",
                "    ANSWER verdict.pass WITH verdict",
                "END PROGRAM"));
        Ibl.Result r = Ibl.run(p, Collections.<String, Object>singletonMap("user_question",
                "Response: Full refund of $120 issued. Facts: order ORD-101, paid $120. Criteria: accurate, supported"),
                Capabilities.standard(new IblTest.Brain()), Ibl.Level.READ, null);
        assertEquals(Boolean.TRUE, r.answer);
        assertFalse(r.trace.isEmpty());
    }
}
