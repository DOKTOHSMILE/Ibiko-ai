package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

/** The sales funnel: each post's own WhatsApp link, the chats it starts, their stages and the goal. */
public class FunnelTest {
    private static Campaign campaign() {
        Campaign c = new Campaign();
        c.id = "camp-123";
        c.brief.business = "Ada's Bakery";
        c.brief.offer = "custom cakes";
        c.brief.whatsapp = "+234 803 123 4567";
        for (int i = 1; i <= 3; i++) {
            Campaign.Item it = new Campaign.Item();
            it.id = c.id + "-" + i;
            it.text = "Cakes for every party. Chat with us on WhatsApp: " + c.brief.chat();
            c.items.add(it);
        }
        return c;
    }

    @Test
    public void eachPostGetsItsOwnTrackedLink() {
        Campaign c = campaign();
        Funnel.track(c);
        String ref = Funnel.ref(c, c.items.get(1));
        assertTrue(ref, ref.matches("[A-Z][2-9]-2"));
        assertTrue(c.items.get(1).text, c.items.get(1).text.contains("wa.me/2348031234567"));
        assertTrue(c.items.get(1).text, java.net.URLDecoder.decode(c.items.get(1).text).contains("Hi ref " + ref));
        assertFalse(c.items.get(1).text, c.items.get(1).text.contains("https://wa.me"));
        assertTrue(ref, ref.equals(Funnel.refIn("Hi ref " + ref)));
        assertFalse(c.items.get(0).text.equals(c.items.get(1).text));
    }

    @Test
    public void aChatWithAReferenceIsCountedOnceAndOthersAreIgnored() throws Exception {
        Campaign c = campaign();
        Funnel f = new Funnel(java.nio.file.Files.createTempDirectory("funnel").toFile());
        String ref = Funnel.ref(c, c.items.get(2));
        long t = 1_000_000L;
        assertTrue(f.heard("Tolu", "Hello, I saw your post about custom cakes. (ref " + ref + ")", t, Arrays.asList(c)));
        assertFalse(f.heard("Tolu", "Hello again (ref " + ref + ")", t + 60_000, Arrays.asList(c))); // the same chat
        assertFalse(f.heard("Mum", "Are you coming home today?", t, Arrays.asList(c))); // not a campaign's
        assertFalse(f.heard("X", "ref ZZ-1 hello", t, Arrays.asList(c))); // another code
        assertNull(Funnel.refIn("no reference here"));
        assertEquals(1, f.chatsFrom(c.items.get(2).id));
        Funnel.Chat ch = f.of(c.id).get(0);
        f.stage(ch.id, Funnel.Stage.CUSTOMER, "₦15,000");
        f.save();
        Funnel back = new Funnel(java.nio.file.Files.createTempDirectory("funnel2").toFile());
        assertEquals(0, back.of(c.id).size());
        int[] n = f.counts(c, new java.util.ArrayList<Lead>());
        assertEquals(1, n[2]);
        assertEquals(1, n[4]);
        c.goalTarget = 10;
        c.goalKind = "customers";
        assertEquals(1, f.progress(c, new java.util.ArrayList<Lead>())[0]);
        assertEquals(10, f.progress(c, new java.util.ArrayList<Lead>())[1]);
    }

    @Test
    public void aLeadsReferenceCountsForTheCampaign() throws Exception {
        Campaign c = campaign();
        Funnel f = new Funnel(java.nio.file.Files.createTempDirectory("funnel").toFile());
        assertTrue(f.heard("Bola", "Hi (ref " + Funnel.leadRef(c.id) + ")", 5, Arrays.asList(c)));
        assertEquals(1, f.of(c.id).size());
        assertEquals("", f.of(c.id).get(0).item);
    }
}
