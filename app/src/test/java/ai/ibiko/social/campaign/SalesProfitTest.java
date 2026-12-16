package ai.ibiko.social.campaign;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SalesProfitTest {
    private static Sales.Sale sale(long at, long amount, String product) {
        Sales.Sale s = new Sales.Sale();
        s.at = at;
        s.amount = amount;
        s.product = product;
        return s;
    }

    private static Product product(String id, String price, String cost) {
        Product p = new Product();
        p.id = id;
        p.price = price;
        p.cost = cost;
        return p;
    }

    @Test
    public void countsOnlySalesWithACostAndSinceTheStart() {
        List<Product> products = Arrays.asList(product("t", "₦18,000", "₦11,500"), product("b", "₦5,000", ""));
        List<Sales.Sale> sales = Arrays.asList(sale(5, 18000, "t"), sale(6, 36000, "t"), sale(7, 5000, "b"), sale(1, 18000, "t"));
        long[] p = Sales.profit(sales, products, 5);
        assertEquals(6500 + 13000, p[0]);
        assertEquals(2, p[1]);
        assertEquals(3, p[2]);
        assertEquals("profit ₦19,500 on 2 of 3", Sales.profitLine(p));
    }

    @Test
    public void saysLossAndNothingWhenUnknown() {
        List<Product> products = Arrays.asList(product("t", "₦18,000", "₦11,500"));
        assertEquals("loss ₦1,500", Sales.profitLine(Sales.profit(Arrays.asList(sale(1, 10000, "t")), products, 0)));
        assertEquals("", Sales.profitLine(Sales.profit(Arrays.asList(sale(1, 10000, "x")), products, 0)));
    }
}
