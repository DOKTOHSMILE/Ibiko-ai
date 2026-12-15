package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** WhatsApp messages into the Inbox: a new person becomes a card, later messages go on it, repeats and calls don't. */
public class WhatsAppInboxTest {
    @Test
    public void aNewPersonBecomesACardAndTheirNextMessageGoesOnIt() {
        List<Customer> all = new ArrayList<Customer>();
        Customer ngozi = WhatsAppInbox.take(all, "Ngozi (2 messages)", "How much is the bag?", 1000);
        assertEquals("Ngozi", ngozi.name);
        assertEquals("WhatsApp", ngozi.source);
        assertEquals(1, ngozi.chat.size());
        all.add(ngozi);
        assertNull("the same notification again", WhatsAppInbox.take(all, "Ngozi", "How much is the bag?", 2000));
        assertSame(ngozi, WhatsAppInbox.take(all, "ngozi", "Do you deliver to Ikeja?", 3000));
        assertEquals(2, ngozi.chat.size());
        assertNull("calls aren't messages", WhatsAppInbox.take(all, "Ngozi", "Missed voice call", 4000));
        assertNull(WhatsAppInbox.take(all, "", "hello", 5000));

        Customer known = new Customer();
        known.phone = "0803 123 4567";
        all.add(known);
        assertSame("matched by number", known, WhatsAppInbox.take(all, "+234 803 123 4567", "Still available?", 6000));
        Customer stranger = WhatsAppInbox.take(all, "+234 805 000 1111", "Hi", 7000);
        assertEquals("+234 805 000 1111", stranger.phone);
        assertEquals("", stranger.name);
    }
}
