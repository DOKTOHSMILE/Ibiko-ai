package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class WhatsSellingTest {
    private static Campaign camp() {
        Campaign c = new Campaign();
        c.id = "c1";
        c.name = "Rice sale";
        c.brief.business = "Mama's Rice";
        c.brief.offer = "50kg rice at N75,000";
        for (int i = 0; i < 3; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = "c1-" + i;
            it.network = "facebook";
            it.text = "Post number " + i + " about rice";
            it.state = Campaign.State.POSTED;
            it.style = i == 1 ? "B" : "A";
            c.items.add(it);
        }
        return c;
    }

    private static Funnel.Chat chat(String item) {
        Funnel.Chat ch = new Funnel.Chat();
        ch.campaign = "c1";
        ch.item = item;
        return ch;
    }

    @Test
    public void postsAreRankedBySalesThenWhatsAppChats() {
        Campaign c = camp();
        Sales.Sale s = new Sales.Sale();
        s.item = "c1-2";
        List<Funnel.Chat> chats = Arrays.asList(chat("c1-1"), chat("c1-1"), chat("c1-1"), chat("c1-2"));
        List<CampaignBest.Winner> w = CampaignBest.winners(c, null, chats, Arrays.asList(s), 3);
        assertEquals(2, w.size()); // the post that drew nobody isn't listed
        assertEquals("c1-2", w.get(0).post.id); // a sale beats three chats
        assertEquals(1, w.get(0).sales);
        assertEquals(3, w.get(1).chats);
        String words = CampaignBest.selling(w);
        assertTrue(words.contains("1 sale") && words.contains("3 WhatsApp chats") && words.contains("story style"));
    }

    @Test
    public void aWinnerBecomesTheBriefOfANewCampaign() {
        Campaign c = camp();
        List<CampaignBest.Winner> w = CampaignBest.winners(c, null, Arrays.asList(chat("c1-0")), new ArrayList<Sales.Sale>(), 3);
        String ask = CampaignBest.reuse(c, w.get(0));
        assertTrue(ask.contains("Mama's Rice") && ask.contains("N75,000") && ask.contains(w.get(0).post.code()));
        assertTrue(ask.contains("Post number 0"));
    }

    @Test
    public void postsWaitingForInternetAreCounted() {
        Campaign c = camp();
        c.status = Campaign.Status.ACTIVE;
        Campaign.Item it = new Campaign.Item();
        it.result = CampaignRunner.OFFLINE_WAITING + " (tries again at 10:40)";
        c.items.add(it);
        assertEquals(1, CampaignRunner.waitingForInternet(Arrays.asList(c)));
        c.status = Campaign.Status.DONE;
        assertEquals(0, CampaignRunner.waitingForInternet(Arrays.asList(c)));
    }
}
