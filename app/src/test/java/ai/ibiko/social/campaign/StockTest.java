package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StockTest {
    @Test
    public void oneSaleTakesOneOffACountedProduct() {
        assertEquals("11", Stock.less("12"));
        assertEquals("0", Stock.less(" 1 "));
        assertEquals("0", Stock.less("0"));
        assertEquals("", Stock.less(""));
        assertEquals("plenty", Stock.less("plenty"));
    }

    @Test
    public void saysWhenFewAreLeftOrItSoldOut() {
        assertEquals("9 left of Fan.", Stock.note("Fan", "10", "9"));
        assertEquals("Only 2 left of Fan.", Stock.note("Fan", "3", "2"));
        assertEquals("Fan is now sold out, so Ibiko stops promoting it. Change the count in Products when you restock.",
                Stock.note("Fan", "1", "0"));
        assertEquals("", Stock.note("Fan", "0", "0"));
        assertEquals("", Stock.note("Fan", "", ""));
    }

    private static Product p(String name, String stock, String variants) {
        Product x = new Product();
        x.name = name;
        x.stock = stock;
        x.variants = variants;
        return x;
    }

    @Test
    public void restockListHasSoldOutFirstThenFewLeft() {
        java.util.List<Product> all = java.util.Arrays.asList(p("Fan", "2", ""), p("Torch", "0", "Black, silver"),
                p("Speaker", "9", ""), p("Earbuds", "", ""), p("Charger", "1", ""));
        assertEquals("Restock list \u2013 Ada Gadgets\n\n"
                + "1. Torch (Black, silver) \u2013 sold out\n"
                + "2. Charger \u2013 1 left\n"
                + "3. Fan \u2013 2 left\n"
                + "\nPlease send your best price and when you can deliver.", Stock.restockList("Ada Gadgets", all));
        assertEquals("", Stock.restockList("Shop", java.util.Arrays.asList(p("Speaker", "9", ""), p("Earbuds", "", ""))));
    }
}
