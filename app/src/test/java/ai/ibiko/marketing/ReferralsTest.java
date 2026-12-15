package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class ReferralsTest {
    private static Customer customer(String id, String name) {
        Customer c = new Customer();
        c.id = id;
        c.name = name;
        c.phone = "08031234567";
        return c;
    }

    @Test
    public void friendsWhoComeAndPayAreCountedWithRewardsOwed() {
        Customer ada = customer("c1", "Ada Obi");
        String code = Referrals.code(ada);
        assertTrue(code, code.matches("F[0-9A-Z]{4}"));
        assertEquals(code, Referrals.code(ada));
        String link = Referrals.link("08031234567", ada);
        assertTrue(link, link.contains("ref%20" + code) || link.contains("ref+" + code));

        Customer bola = customer("c2", "Bola");
        bola.heard("Hello, a friend sent me to you (ref " + code + ")", 10);
        Customer chi = customer("c3", "Chi");
        chi.heard("Hello, a friend sent me to you (ref " + code.toLowerCase() + ")", 20);
        chi.bought(5000, 30);
        Customer dayo = customer("c4", "Dayo");
        dayo.heard("How much is it?", 40);
        List<Customer> all = Arrays.asList(ada, bola, chi, dayo);

        assertSame(ada, Referrals.sentBy(chi, all));
        assertNull(Referrals.sentBy(dayo, all));
        List<Referrals.Row> board = Referrals.board(all);
        assertEquals(1, board.size());
        assertEquals(2, board.get(0).came);
        assertEquals(1, board.get(0).paid);
        assertEquals("Ada Obi brought 2 friends, 1 bought · 1 reward owed", Referrals.line(board.get(0)));
        ada.rewarded = 1;
        assertEquals(0, Referrals.board(all).get(0).owed());

        String invite = Referrals.invite(ada, "Capital Oracle", "", link);
        assertTrue(invite, invite.startsWith("Hello Ada, thank you for buying from Capital Oracle!"));
        assertTrue(invite, invite.contains(Referrals.DEFAULT_REWARD) && invite.endsWith(link));
    }

    @Test
    public void newsGoesOnlyToThoseWhoAgreedAndStopTakesThemOff() {
        Customer a = customer("a", "A");
        a.optIn = true;
        a.email = "a@example.com";
        Customer b = customer("b", "B");
        b.optIn = true;
        b.email = "not an email";
        Customer c = customer("c", "C");
        c.email = "c@example.com";
        List<Customer> audience = Newsletter.audience(new ArrayList<Customer>(Arrays.asList(a, b, c)));
        assertEquals(2, audience.size());
        assertEquals(Arrays.asList("a@example.com"), Newsletter.emails(audience));

        String d = Newsletter.draft("Capital Oracle", Arrays.asList("Ankara dress", " ", "Gele"));
        assertTrue(d, d.contains("Capital Oracle") && d.contains("• Ankara dress") && d.contains("• Gele") && d.contains("STOP"));

        a.heard("Stop please", 5);
        assertFalse(a.optIn);
        b.heard("Don't stop sending", 6);
        assertTrue(b.optIn);

        Customer back = Customer.of(MiniJsonRoundTrip.of(c.json()));
        assertEquals("c@example.com", back.email);
    }

    /** Writes and parses a value, as the store does. */
    static final class MiniJsonRoundTrip {
        static Object of(Object v) {
            return ai.ibiko.brain.MiniJson.parse(ai.ibiko.brain.MiniJson.write(v));
        }
    }
}
