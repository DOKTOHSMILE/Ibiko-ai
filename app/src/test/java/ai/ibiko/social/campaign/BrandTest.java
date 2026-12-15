package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** A business's profile: kept on the phone, carried into each campaign, and no post states a price it never gave. */
public class BrandTest {
    private static Campaign.Brief brief() {
        Campaign.Brief b = new Campaign.Brief();
        b.business = "Ada's Bakery, custom cakes in Lekki";
        b.facts = "Birthday cakes from ₦25,000. Cupcakes ₦5k a box of 6. Free delivery in Lekki.";
        return b;
    }

    @Test
    public void readsAmountsHoweverTheyAreWritten() {
        assertTrue(Brand.amounts("₦25,000").contains(2_500_000L));
        assertTrue(Brand.amounts("N25000 only").contains(2_500_000L));
        assertTrue(Brand.amounts("just 25k naira").contains(2_500_000L));
        assertTrue(Brand.amounts("$4.99").contains(499L));
        assertTrue(Brand.amounts("Open 9 to 5, 3 flavours").isEmpty());
    }

    @Test
    public void aPriceTheBusinessNeverGaveIsCaught() {
        Campaign.Brief b = brief();
        assertTrue(Brand.madeUpPrices("Birthday cakes from ₦25,000! Cupcakes at N5,000.", b).isEmpty());
        List<String> wrong = Brand.madeUpPrices("Birthday cakes now just ₦19,999!", b);
        assertEquals(Arrays.asList("₦19,999"), wrong);
        Product p = new Product();
        p.name = "Red velvet";
        p.price = "₦30,000";
        b.products.add(p);
        assertTrue(Brand.madeUpPrices("Red velvet, ₦30,000", b).isEmpty());
        // no prices given: nothing to check against, the post is left alone
        assertTrue(Brand.madeUpPrices("Only ₦1,000", new Campaign.Brief()).isEmpty());
    }

    @Test
    public void theBriefCarriesTheProfileToEveryPrompt() {
        Campaign.Brief b = brief();
        b.avoid = "cheapest";
        b.brandId = "b1";
        Campaign.Brief back = Campaign.Brief.of(b.json());
        assertEquals("b1", back.brandId);
        assertEquals(b.facts, back.facts);
        String w = back.words();
        assertTrue(w, w.contains("₦25,000") && w.contains("never make up") && w.contains("Never say or claim: cheapest"));
    }

    @Test
    public void businessesAreKeptAndCampaignsLearnOnlyFromTheirOwn() throws Exception {
        File dir = Files.createTempDirectory("brands").toFile();
        Brand.Store store = new Brand.Store(dir);
        Brand ada = new Brand();
        ada.name = "Ada's Bakery";
        ada.about = "Ada's Bakery, custom cakes in Lekki";
        ada.voice = "Warm";
        ada.facts = "Cakes from ₦25,000";
        store.put(ada);
        Brand tolu = new Brand();
        tolu.name = "Tolu Phones";
        store.put(tolu);
        assertEquals(2, store.all().size());
        Brand got = store.get(ada.id);
        Campaign.Brief b = new Campaign.Brief();
        got.into(b);
        assertEquals("Ada's Bakery, custom cakes in Lekki", b.business);
        assertEquals("Warm", b.tone);
        assertEquals("Cakes from ₦25,000", b.facts);

        Campaign mine = new Campaign();
        mine.brief.brandId = ada.id;
        Campaign other = new Campaign();
        other.brief.brandId = tolu.id;
        Campaign now = new Campaign();
        now.brief.brandId = ada.id;
        assertEquals(Arrays.asList(mine), CampaignStudio.sameBusiness(Arrays.asList(mine, other), now));
        store.remove(tolu.id);
        assertEquals(1, store.all().size());
    }

    @Test
    public void businessesSavedInTheSameMomentAreAllKept() throws Exception {
        Brand.Store store = new Brand.Store(Files.createTempDirectory("brands").toFile());
        for (int i = 0; i < 50; i++) {
            Brand b = new Brand();
            b.name = "Shop " + i;
            store.put(b);
        }
        assertEquals(50, store.all().size());
    }

    @Test
    public void theCurrentBusinessIsTheChosenOneOrTheFirst() throws Exception {
        Brand.Store store = new Brand.Store(Files.createTempDirectory("brands").toFile());
        assertEquals(null, store.current());
        Brand a = new Brand();
        a.name = "Ada Shoes";
        store.put(a);
        Brand b = new Brand();
        b.name = "Bola Bakes";
        store.put(b);
        assertEquals("Ada Shoes", store.current().name);
        store.use(b.id);
        assertEquals("Bola Bakes", store.current().name);
        assertEquals("the marker isn't a business", 2, store.all().size());
        store.remove(b.id);
        assertEquals("Ada Shoes", store.current().name);
    }
}
