package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class PaystackTest {
    static final String ANSWER = "{\"status\":true,\"message\":\"Transactions retrieved\",\"data\":["
            + "{\"reference\":\"T100\",\"status\":\"success\",\"amount\":1500000,\"paid_at\":\"2026-12-01T10:00:00.000Z\","
            + "\"customer\":{\"email\":\"ada@example.com\",\"phone\":\"+2348031234567\",\"first_name\":\"Ada\",\"last_name\":\"Obi\"}},"
            + "{\"reference\":\"T101\",\"status\":\"success\",\"amount\":500000,\"paid_at\":\"2026-12-02T10:00:00Z\","
            + "\"customer\":{\"email\":\"new@example.com\",\"phone\":null,\"first_name\":\"Chi\",\"last_name\":null}},"
            + "{\"reference\":\"T102\",\"status\":\"failed\",\"amount\":900000,\"customer\":{}}]}";

    @Test
    public void readsSuccessfulPaymentsInNaira() {
        List<Paystack.Payment> got = Paystack.parse(ANSWER);
        assertEquals(2, got.size());
        assertEquals(15_000, got.get(0).amount);
        assertEquals("Ada Obi", got.get(0).name);
        assertEquals(1796119200000L, got.get(0).paidAt);
        assertEquals("Chi", got.get(1).name);
        assertEquals("", got.get(1).phone);
        try {
            Paystack.parse("{\"status\":false,\"message\":\"Invalid key\"}");
            fail();
        } catch (IllegalStateException e) {
            assertEquals("Invalid key", e.getMessage());
        }
        String url = Paystack.url(0, 1796119200000L);
        assertTrue(url, url.startsWith(Paystack.API + "?status=success&perPage=100&from=2026-11-01T10:00:00Z"));
    }

    @Test
    public void marksKnownCustomersPaidAddsNewOnesAndCountsEachPaymentOnce() {
        Customer ada = new Customer();
        ada.id = "c1";
        ada.name = "Ada";
        ada.phone = "0803 123 4567";
        ada.heard("how much?", 1);
        List<Customer> customers = new ArrayList<Customer>();
        customers.add(ada);
        Set<String> seen = Paystack.seen("");

        Paystack.Import r = Paystack.apply(Paystack.parse(ANSWER), customers, seen, 5);
        assertEquals(1, r.marked);
        assertEquals(1, r.added);
        assertEquals(20_000, r.naira);
        assertEquals(Customer.Stage.PAID, ada.stage);
        assertEquals(15_000, ada.paid);
        assertEquals("ada@example.com", ada.email);
        Customer chi = customers.get(1);
        assertEquals("Paystack", chi.source);
        assertEquals("new@example.com", chi.email);
        assertEquals(Customer.Stage.PAID, chi.stage);
        assertEquals("2 new payments (₦20,000): 1 marked paid, 1 new customer.", r.said());

        Set<String> back = Paystack.seen(Paystack.keep(seen));
        Paystack.Import again = Paystack.apply(Paystack.parse(ANSWER), customers, back, 6);
        assertEquals(0, again.counted.size());
        assertEquals(2, again.skipped);
        assertEquals("No new payments.", again.said());
        assertEquals(15_000, ada.paid);
    }
}
