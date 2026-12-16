package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The Inbox mood chip from the customer's last message: complaints first, then keen buyers, then questions. */
public class MoodTest {
    private static Customer said(String... lines) {
        Customer c = new Customer();
        for (String l : lines) {
            c.chat.add(l);
        }
        return c;
    }

    @Test
    public void readsTheLastThingTheySaid() {
        assertEquals("", Mood.of(new Customer()));
        assertEquals(Mood.CURIOUS, Mood.of(said("them: how much is the black one?")));
        assertEquals(Mood.CURIOUS, Mood.of(said("them: is it original?")));
        assertEquals(Mood.KEEN, Mood.of(said("them: how much?", "us: ₦15,000", "them: ok send account number")));
        assertEquals(Mood.KEEN, Mood.of(said("them: I want two, deliver to Yaba")));
        assertEquals(Mood.UNHAPPY, Mood.of(said("them: I paid since Monday and it never arrived")));
        assertEquals(Mood.UNHAPPY, Mood.of(said("them: this is not what i ordered, i want refund")));
        assertEquals("only their words count, not ours", Mood.CURIOUS,
                Mood.of(said("them: do you have size 42?", "us: sorry for the wahala, we have it")));
        assertEquals("", Mood.of(said("them: ok thanks")));
    }
}
