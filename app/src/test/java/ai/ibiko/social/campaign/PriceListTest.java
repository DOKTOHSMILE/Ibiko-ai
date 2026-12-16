package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class PriceListTest {
    private static Product p(String name, String price, String variants, String stock) {
        Product x = new Product();
        x.name = name;
        x.price = price;
        x.variants = variants;
        x.stock = stock;
        return x;
    }

    @Test
    public void listsEachProductWithItsPriceAndHowToOrder() {
        List<Product> ps = new ArrayList<Product>();
        ps.add(p("Stun torch", "18000", "Black, silver", ""));
        ps.add(p("Power bank 20000mAh", "₦9,500", "", "0"));
        ps.add(p("Gift wrap", "Call for price", "", ""));
        ps.add(p("Ribbon", "250.50", "", ""));
        ps.add(p("  ", "500", "", ""));
        String list = PriceList.of("Ada Gadgets", ps, "+234 803 123 4567");
        assertEquals("*Ada Gadgets – price list*\n\n"
                + "1. Stun torch – ₦18,000\n"
                + "   Black, silver\n"
                + "2. Power bank 20000mAh – ₦9,500 (sold out)\n"
                + "3. Gift wrap – Call for price\n"
                + "4. Ribbon \u2013 250.50\n"
                + "\nTo order, chat with us: https://wa.me/2348031234567", list);
    }

    @Test
    public void withoutANumberOrNameItStillReads() {
        List<Product> ps = new ArrayList<Product>();
        ps.add(p("Fan", "", "", ""));
        assertEquals("*Price list*\n\n1. Fan\n\nTo order, reply to this message.", PriceList.of("", ps, ""));
        assertEquals("", PriceList.of("Shop", new ArrayList<Product>(), ""));
    }
}
