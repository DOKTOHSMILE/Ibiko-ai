package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class BuyAgainTest {
    private static final long DAY = 86_400_000L, NOW = 400 * DAY;

    private static Customer buyer(String name, long paidDaysAgo, long lastDaysAgo) {
        Customer c = new Customer();
        c.name = name;
        c.phone = "08030000000";
        c.bought(1000, NOW - paidDaysAgo * DAY);
        c.lastAt = NOW - lastDaysAgo * DAY;
        return c;
    }

    @Test
    public void picksQuietBuyersLongestFirst() {
        Customer recent = buyer("Bola", 10, 10), talked = buyer("Chi", 90, 5), old = buyer("Ada", 90, 90), mid = buyer("Dayo", 40, 35);
        Customer unfit = buyer("Eze", 90, 90);
        unfit.notFit = true;
        Customer lead = new Customer();
        lead.phone = "0803";
        List<Customer> w = BuyAgain.who(Arrays.asList(recent, talked, old, mid, unfit, lead), NOW);
        assertEquals(Arrays.asList(old, mid), w);
        assertEquals(35, BuyAgain.days(mid, NOW));
    }

    @Test
    public void messageNamesTheProduct() {
        Customer c = buyer("Ada Obi", 40, 40);
        c.product = "Stun torch";
        assertEquals("Hi Ada, it's been a while since you got the Stun torch from Torch House. How is it working for you?"
                + " If you need anything else, just reply here.", BuyAgain.message(c, "Torch House"));
        c.name = "";
        c.product = "";
        assertEquals("Hi, it's been a while since you got your order from us. How is it working for you? If you need anything"
                + " else, just reply here.", BuyAgain.message(c, ""));
    }
}
