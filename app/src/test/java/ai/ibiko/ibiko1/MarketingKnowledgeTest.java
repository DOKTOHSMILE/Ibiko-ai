package ai.ibiko.ibiko1;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.FileInputStream;

import org.junit.Test;

/** The offline brain answers common marketing questions from the app's core facts, with no internet. */
public class MarketingKnowledgeTest {
    private static CoreFacts facts() throws Exception {
        return new CoreFacts(new FileInputStream(ai.ibiko.PlainAsset.of("knowledge/base_knowledge.json")));
    }

    @Test
    public void marketingQuestionsAreAnsweredOffline() throws Exception {
        CoreFacts c = facts();
        String when = c.answer("What is the best time to post on Instagram?");
        assertNotNull(when);
        assertTrue(when, when.contains("evening"));
        String roas = c.answer("What is return on ad spend?");
        assertNotNull(roas);
        assertTrue(roas, roas.contains("ROAS"));
        assertNotNull(c.answer("What is a call to action?"));
        assertNotNull(c.answer("How do I reply to a negative review?"));
        assertNotNull(c.answer("What is a target audience?"));
        assertNotNull(c.answer("What is SEO?"));
    }

    @Test
    public void singleWordFactsStayNarrow() throws Exception {
        CoreFacts c = facts();
        assertNull("a one-key fact answers only the thing alone", c.answer("Write a newsletter for my bakery about our new bread"));
    }
}
