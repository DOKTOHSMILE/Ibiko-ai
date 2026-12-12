package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

/** The WhatsApp sales bot: answers from the brief, sends simple answers alone, hands the chat over when it needs a person. */
public class SalesBotTest {
    private static Campaign campaign() {
        Campaign c = new Campaign();
        c.id = "camp-bot";
        c.brief.business = "Ada's Bakery";
        c.brief.whatsapp = "+234 803 123 4567";
        Product p = new Product();
        p.name = "Red velvet cake";
        c.brief.products.add(p);
        Campaign.Item it = new Campaign.Item();
        it.id = c.id + "-1";
        c.items.add(it);
        return c;
    }

    @Test
    public void aChatFromAPostGoesOnAndTheBotAnswersSimpleQuestionsAlone() throws Exception {
        Campaign c = campaign();
        Funnel f = new Funnel(java.nio.file.Files.createTempDirectory("bot").toFile());
        String ref = Funnel.ref(c, c.items.get(0));
        assertTrue(f.heard("Tolu", "Hi, I saw your post (ref " + ref + ")", 1000, Arrays.asList(c)));
        Funnel.Chat ch = f.open("Tolu", 2000);
        f.said(ch, "them", "How much is the red velvet?", 2000);
        assertEquals(2, ch.log.size());
        String p = SalesBot.prompt(c, ch);
        assertTrue(p, p.contains("Customer: How much is the red velvet?") && p.contains("Red velvet cake"));
        Object[] step = SalesBot.next(c, ch, (s, q, t) -> "{\"reply\":\"Our red velvet is in the list above; what size?\",\"kind\":\"price\"}", 3000);
        assertEquals("send", step[1]);
        SalesBot.sent(f, ch, ((SalesBot.Draft) step[0]).reply, 3000);
        assertEquals(1, ch.botToday);
        assertEquals("us", ch.log.get(ch.log.size() - 1)[0]);
        // a complaint: the chat goes to the person, and the bot stays out after
        Object[] angry = SalesBot.next(c, ch, (s, q, t) -> "{\"reply\":\"So sorry, let me get the owner.\",\"kind\":\"complaint\"}", 4000);
        assertEquals("ask", angry[1]);
        assertTrue(ch.handedOver);
        Object[] after = SalesBot.next(c, ch, (s, q, t) -> "{\"reply\":\"Hello!\",\"kind\":\"greeting\"}", 5000);
        assertEquals("ask", after[1]);
    }

    @Test
    public void theCampaignsChoiceAndTheDailyLimitHold() {
        Campaign c = campaign();
        Funnel.Chat ch = new Funnel.Chat();
        SalesBot.Draft price = SalesBot.read("{\"reply\":\"It's in stock.\",\"kind\":\"availability\"}");
        c.botMode = "ask";
        assertEquals("ask", SalesBot.decide(c, ch, price, 0));
        c.botMode = "off";
        assertEquals("none", SalesBot.decide(c, ch, price, 0));
        c.botMode = "simple";
        ch.botDay = 0;
        ch.botToday = SalesBot.MOST_A_DAY;
        assertEquals("ask", SalesBot.decide(c, ch, price, 1000));
        ch.botToday = 0;
        // a price the business never gave isn't sent alone; a price from the brief is
        assertEquals("ask", SalesBot.decide(c, ch, SalesBot.read("{\"reply\":\"It's 45,000 naira.\",\"kind\":\"price\"}"), 1000));
        assertTrue(SalesBot.madeUp(c, ch, "Only 9999 left"));
        assertNull(SalesBot.read("not json"));
        assertTrue(SalesBot.read("{\"reply\":\"Let me get the owner\",\"kind\":\"person\"}").handover);
    }

    @Test
    public void someoneElseStaysOutOfIt() throws Exception {
        Funnel f = new Funnel(java.nio.file.Files.createTempDirectory("bot").toFile());
        assertNull(f.open("Mum", 1000));
    }
}
