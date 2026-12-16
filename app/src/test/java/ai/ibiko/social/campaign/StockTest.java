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
}
