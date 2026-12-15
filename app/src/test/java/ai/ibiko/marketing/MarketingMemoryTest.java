package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import ai.ibiko.social.campaign.Product;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

public class MarketingMemoryTest {
    private static MarketingMemory.Fact fact(String topic, String text, boolean verified, long at) {
        MarketingMemory.Fact f = new MarketingMemory.Fact();
        f.topic = topic;
        f.text = text;
        f.verified = verified;
        f.at = at;
        f.source = verified ? "your sales" : "web";
        return f;
    }

    @Test
    public void verifiedFactsLeadAndRepeatsAreOneFact() throws Exception {
        MarketingMemory m = new MarketingMemory(new File(Files.createTempDirectory("mem").toFile(), "memory.json"));
        m.learn(fact("market", "Lagos buyers ask about delivery first", false, 1));
        m.learn(fact("sales", "Black torches sell twice as well", true, 2));
        m.learn(fact("market", "lagos buyers ask about delivery first", false, 3));
        assertEquals(2, m.all().size());
        String b = m.brief(10);
        assertTrue(b, b.startsWith("- [verified] sales: Black torches"));
        assertTrue(b, b.contains("[assumed] market: lagos buyers"));
    }

    @Test
    public void productsKnowTheirMarginStockAndAnswers() {
        Product p = new Product();
        p.name = "Stun torch";
        p.price = "₦18,000";
        p.cost = "₦11,500";
        p.stock = "0";
        p.variants = "black, silver";
        p.faqs = "Do you deliver to Abuja? Yes, 2 days";
        assertEquals(6500, p.margin());
        assertTrue(p.soldOut());
        assertTrue(p.line(), p.line().contains("sold out") && p.line().contains("black, silver") && !p.line().contains("11,500"));
        assertTrue(p.answers().contains("Abuja"));
        Product back = p.copy();
        assertEquals("₦11,500", back.cost);
        assertEquals("Do you deliver to Abuja? Yes, 2 days", back.faqs);
    }
}
