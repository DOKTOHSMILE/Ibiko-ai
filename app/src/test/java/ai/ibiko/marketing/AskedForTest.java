package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class AskedForTest {
    private static Customer c(String id, String name, String phone, String product, long lastAt) {
        Customer x = new Customer();
        x.id = id;
        x.name = name;
        x.phone = phone;
        x.product = product;
        x.lastAt = lastAt;
        return x;
    }

    @Test
    public void findsWhoAskedClosestFirst() {
        Customer ada = c("1", "Ada Obi", "+2348031234567", "stun torch", 5);
        Customer bayo = c("2", "Bayo", "+2348031234568", "", 9);
        bayo.heard("Do you have the rechargeable stun torch?", 9);
        Customer noPhone = c("3", "Chi", "", "stun torch", 9);
        Customer notFit = c("4", "Dan", "+2348031234569", "stun torch", 9);
        notFit.notFit = true;
        Customer other = c("5", "Efe", "+2348031234570", "power bank", 9);
        List<Customer> who = AskedFor.who(Arrays.asList(ada, bayo, noPhone, notFit, other), "Rechargeable stun torch", 8);
        assertEquals(2, who.size());
        assertEquals("2", who.get(0).id); // all three words
        assertEquals("1", who.get(1).id);
    }

    @Test
    public void messageNamesThemAndThePrice() {
        Customer ada = c("1", "Ada Obi", "+2348031234567", "", 0);
        assertEquals("Hi Ada, good news: the Stun torch you asked about is available now for ₦18,000. Would you like one?",
                AskedFor.message(ada, "Stun torch", "18000"));
        assertEquals("Hi, good news: the Fan you asked about is available now. Would you like one?",
                AskedFor.message(c("2", "", "", "", 0), "Fan", ""));
        assertFalse(AskedFor.told(ada, "Stun torch"));
        ada.said(AskedFor.message(ada, "Stun torch", "18000"), 1);
        assertTrue(AskedFor.told(ada, "stun torch"));
    }
}
