package ai.ibiko.marketing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import ai.ibiko.social.campaign.Product;

/** Experiments: 3 versions with tracking links, judged on enquiries and sales, small samples not crowned. */
public class ExperimentTest {
    private static Product sandals() {
        Product p = new Product();
        p.name = "Leather sandals";
        p.price = "15000";
        p.about = "Handmade in Aba from real leather. Sizes 38 to 45.";
        return p;
    }

    private static Customer from(String code, boolean paid) {
        Customer c = new Customer();
        c.source = "WhatsApp";
        c.heard("Hello, I'm interested in the Leather sandals (ref " + code + ")", 1000);
        if (paid) {
            c.bought(15000, 2000);
        }
        return c;
    }

    @Test
    public void versionsCarryTheirOwnTrackingLinks() {
        Experiment e = Experiment.of(sandals(), "08031234567", 1000, 42);
        assertEquals(3, e.versions.size());
        assertTrue(e.versions.get(0).text, e.versions.get(0).text.startsWith("Leather sandals for just ₦15,000."));
        assertTrue(e.versions.get(1).text, e.versions.get(1).text.contains("Handmade in Aba from real leather."));
        for (Experiment.Version v : e.versions) {
            assertEquals(4, v.code.length());
            assertTrue(v.text, v.text.contains("https://wa.me/2348031234567?text=") && v.text.contains("ref%20" + v.code));
        }
        assertEquals("A7K2", Experiment.ref("hi (REF a7k2) pls"));
        assertEquals("", Experiment.ref("my referee said"));
        assertEquals("ref " + e.versions.get(2).code, from(e.versions.get(2).code, false).source);
    }

    @Test
    public void smallSamplesAreNotCrownedAndWinnersAreRemembered() throws Exception {
        Experiment e = Experiment.of(sandals(), "08031234567", 1000, 42);
        String a = e.versions.get(0).code, b = e.versions.get(1).code, c = e.versions.get(2).code;
        List<Customer> all = new ArrayList<Customer>();
        all.add(from(a, true));
        all.add(from(b, false));
        e.count(all);
        assertNull(e.winner());
        assertTrue(e.verdict(), e.verdict().startsWith("Not enough data yet: 2 enquiries"));

        for (int i = 0; i < 3; i++) {
            all.add(from(a, i < 2));
            all.add(from(b, false));
            all.add(from(c, i == 0));
        }
        e.count(all);
        assertEquals(4, e.versions.get(0).enquiries);
        assertEquals(3, e.versions.get(0).sales);
        assertEquals(45000, e.versions.get(0).revenue);
        assertNotNull(e.winner());
        assertEquals("Price-led wins: 4 enquiries, 3 sales.", e.verdict());
        assertTrue(e.lesson(5000).verified && e.lesson(5000).text.contains("price-led message worked best"));

        File f = new File(Files.createTempDirectory("x").toFile(), "agent/experiments.json");
        List<Experiment> list = new ArrayList<Experiment>();
        list.add(e);
        Experiment.save(f, list);
        Experiment back = Experiment.load(f).get(0);
        assertEquals(e.versions.get(1).code, back.versions.get(1).code);
        assertEquals("Leather sandals", back.product);
    }
}
