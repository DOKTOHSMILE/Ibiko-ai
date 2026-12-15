package ai.ibiko.ibiko1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Questions answered exactly from the shipped fact tables (the articles' information boxes). */
public class FactsQATest {
    private static final Encyclopedia ENC = new Encyclopedia(path -> {
        try {
            return ai.ibiko.TestAssets.open(path);
        } catch (java.io.IOException e) {
            return null;
        }
    });
    private static final FactsQA QA = new FactsQA(ENC);

    private static String said(String q) {
        FactsQA.Found f = QA.answer(q);
        return f == null ? null : f.text;
    }

    @Test
    public void nothingWhenTheBoxDoesntSay() {
        assertNull(said("What is the capital of Lagos?")); // Lagos's box has no capital
        assertNull(said("What is a volcano?"));
        assertNull(said("How are you?"));
    }
}
