package ai.ibiko.main;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A "/" left in front of words that name no prompt is not sent. */
public class UnslashedTest {
    @Test
    public void aStraySlashIsDropped() {
        assertEquals("Plan a marketing campaign for my business: shoes", SendQueue.unslashed("/Plan a marketing campaign for my business: shoes"));
        assertEquals("Hello", SendQueue.unslashed("Hello"));
        assertEquals("/", SendQueue.unslashed("/"));
    }
}
