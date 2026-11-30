package ai.ibiko.ibiko1.ibl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/** IBL: the user's sample programs compile to bytecode and run on Ibiko's capabilities, safely. */
public class IblTest {
    /** A small brain: a dictionary of two words, one fact, a model that answers when asked. */
    static final class Brain implements Capabilities.Brain {
        final List<String> learned = new ArrayList<String>();
        final List<String> asked = new ArrayList<String>();

        @Override public String define(String word) { return word.equals("serendipity") ? "finding something good by chance" : null; }
        @Override public String fact(String q) { return q.toLowerCase().contains("capital of nigeria") ? "Abuja" : null; }
        @Override public Boolean check(String s) { return s.contains("Abuja") ? Boolean.TRUE : null; }
        @Override public String model(String request, String context) { asked.add(request); return "the model's answer"; }
        @Override public boolean learn(String content) { learned.add(content); return true; }
    }

    static final String PERCENTAGE = String.join("\n",
            "PROGRAM CalculatePercentage",
            "    INPUT user_question",
            "    UNDERSTAND user_question",
            "        INTO task",
            "    EXTRACT task.percentage",
            "        INTO percentage",
            "    EXTRACT task.base_value",
            "        INTO base_value",
            "    EXECUTE MATH.PERCENTAGE",
            "        WITH percentage, base_value",
            "        INTO result",
            "    VERIFY result",
            "        USING MATH.RECALCULATE",
            "    IF result.verified == TRUE",
            "        GENERATE EXPLANATION",
            "            USING percentage, base_value, result",
            "            INTO explanation",
            "        ANSWER result WITH explanation",
            "    ELSE",
            "        CALL MODEL",
            "            FOR \"Explain and solve percentage calculation\"",
            "            INTO reply",
            "        ANSWER reply",
            "    END",
            "END PROGRAM");

    static final String DEFINITION = String.join("\n",
            "PROGRAM AnswerDefinition",
            "    INPUT user_question",
            "    UNDERSTAND user_question INTO task",
            "    EXTRACT task.target_word INTO target_word",
            "    RETRIEVE IBK.dictionary",
            "        WHERE word == target_word",
            "        INTO definition",
            "    IF definition EXISTS",
            "        VERIFY definition USING IBK.source_metadata",
            "        ANSWER definition",
            "    ELSE",
            "        CALL MODEL FOR \"Define the requested word\" WITH user_question INTO model_answer",
            "        VERIFY model_answer",
            "        STORE model_answer INTO IBK.learning",
            "        ANSWER model_answer",
            "    END",
            "END PROGRAM");

    static final String ROUTER = String.join("\n",
            "PROGRAM CognitiveRouter",
            "    INPUT user_question",
            "    UNDERSTAND user_question INTO task",
            "    CLASSIFY task INTO task_type",
            "    RETRIEVE existing_procedure WHERE type == task_type INTO procedure",
            "    IF procedure EXISTS",
            "        ANSWER procedure",
            "    END",
            "    RETRIEVE relevant_knowledge INTO knowledge",
            "    IF knowledge.confidence >= 0.90",
            "        REASON USING knowledge INTO conclusion",
            "        VERIFY conclusion",
            "        IF conclusion.verified == TRUE",
            "            ANSWER conclusion",
            "        END",
            "    END",
            "    CALL MODEL WITH task, knowledge INTO model_answer",
            "    VERIFY model_answer",
            "    ANSWER model_answer",
            "END PROGRAM");

    private static Ibl.Result run(String source, String question, Brain b, Ibl.Level level) throws Exception {
        Map<String, Object> in = new HashMap<String, Object>();
        in.put("user_question", question);
        return Ibl.run(Ibl.compile(source), in, Capabilities.standard(b), level, null);
    }

    @Test
    public void percentageIsWorkedOutAndCheckedWithoutTheModel() throws Exception {
        Brain b = new Brain();
        Ibl.Result r = run(PERCENTAGE, "What is 15% of 840, and explain how you calculated it?", b, Ibl.Level.READ);
        assertEquals("126", Ibl.show(r.answer));
        assertEquals("15% of 840: 15 ÷ 100 × 840 = 126.", r.explanation);
        assertTrue("the model was never asked", b.asked.isEmpty());
        assertTrue(r.trace.toString(), r.trace.toString().contains("VERIFY"));
    }

    @Test
    public void definitionComesFromTheDictionaryElseTheModelAndIsKeptAsACandidate() throws Exception {
        Brain b = new Brain();
        Ibl.Result known = run(DEFINITION, "What does serendipity mean?", b, Ibl.Level.WRITE);
        assertEquals("finding something good by chance", Ibl.show(known.answer));
        assertTrue(b.asked.isEmpty());
        Ibl.Result unknown = run(DEFINITION, "Define flibbertigibbet", b, Ibl.Level.WRITE);
        assertEquals("the model's answer", Ibl.show(unknown.answer));
        assertEquals(1, b.learned.size());
        assertEquals("unverified: the model's word alone", Boolean.FALSE, ((Map<?, ?>) unknown.vars.get("model_answer")).get("verified"));
        // read-only: storing what was learned is refused, the run stops and says why
        Ibl.Result readOnly = run(DEFINITION, "Define flibbertigibbet", new Brain(), Ibl.Level.READ);
        assertFalse(readOnly.answered());
        assertTrue(readOnly.stopped, readOnly.stopped.contains("STORE needs write"));
    }

    @Test
    public void theRouterTakesTheCheapestReliablePath() throws Exception {
        Brain b = new Brain();
        Ibl.Result fact = run(ROUTER, "What is the capital of Nigeria?", b, Ibl.Level.READ);
        assertEquals("Abuja", Ibl.show(fact.answer));
        assertTrue("known and checked: no model", b.asked.isEmpty());
        Ibl.Result open = run(ROUTER, "Write me a poem about the rain", b, Ibl.Level.READ);
        assertEquals("the model's answer", Ibl.show(open.answer));
        assertEquals(1, b.asked.size());
    }

    @Test
    public void compiledProgramsRoundTripAsBytecode() throws Exception {
        Ibl.Program p = Ibl.compile(PERCENTAGE);
        Ibl.Program back = Ibl.Program.of(p.bytes());
        assertEquals(p.code.toString(), back.code.toString());
        Map<String, Object> in = Collections.<String, Object>singletonMap("user_question", "What is 25% of 200?");
        assertEquals("50", Ibl.show(Ibl.run(back, in, Capabilities.standard(new Brain()), Ibl.Level.READ, null).answer));
        try {
            Ibl.Program.of(new byte[]{'X', 'X', 'X', 'X'});
            fail("not bytecode");
        } catch (java.io.IOException expected) {
            // refused
        }
    }

    @Test
    public void badProgramsAreRefused() {
        String[] bad = {"PROGRAM P\n IF x == 1\n ANSWER x\n", "PROGRAM P\n END\n", "PROGRAM P\n DELETE everything\n", "PROGRAM P\n ELSE\n",
            "PROGRAM P\n INPUT 1abc\n", "PROGRAM P\n FOR EACH\n END\n"};
        for (String s : bad) {
            try {
                Ibl.compile(s);
                fail("should not compile: " + s);
            } catch (Ibl.CompileError expected) {
                assertTrue(expected.getMessage().startsWith("line "));
            }
        }
    }

    @Test
    public void unknownCapabilitiesLoopsAndActionsAreStopped() throws Exception {
        Ibl.Registry r = Capabilities.standard(new Brain());
        Ibl.Result unknown = Ibl.run(Ibl.compile("PROGRAM P\n CALL SHELL WITH \"rm -rf\"\n"), null, r, Ibl.Level.ACT, (c, w) -> true);
        assertTrue(unknown.stopped, unknown.stopped.contains("no capability SHELL"));
        Ibl.Result loop = Ibl.run(Ibl.compile("PROGRAM P\n SET xs = list\n FOR EACH x IN xs\n END\n IF TRUE\n END\n"), null, r, Ibl.Level.READ, null);
        assertNull(loop.answer);
        // an endless program: a FOR over a list that never ends can't be written, but a long one is cut at the step limit
        StringBuilder many = new StringBuilder("PROGRAM P\n");
        for (int i = 0; i < Ibl.MOST_STEPS + 5; i++) {
            many.append(" SET x = ").append(i).append('\n');
        }
        assertTrue(Ibl.run(Ibl.compile(many.toString()), null, r, Ibl.Level.READ, null).stopped.contains("more than"));
        // acting outside Ibiko: refused below ACT, asked every time at ACT, and a "no" stops it
        final List<String> sent = new ArrayList<String>();
        r.add("SEND", Ibl.Level.ACT, a -> {
            sent.add(String.valueOf(a.subject));
            return "sent";
        });
        String send = "PROGRAM P\n CALL SEND \"hello\" INTO done\n ANSWER done\n";
        assertTrue(Ibl.run(Ibl.compile(send), null, r, Ibl.Level.WRITE, (c, w) -> true).stopped.contains("needs act"));
        assertTrue(Ibl.run(Ibl.compile(send), null, r, Ibl.Level.ACT, (c, w) -> false).stopped.contains("not approved"));
        assertTrue(sent.isEmpty());
        assertEquals("sent", Ibl.run(Ibl.compile(send), null, r, Ibl.Level.ACT, (c, w) -> true).answer);
        assertEquals(1, sent.size());
    }
}
