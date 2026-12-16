package ai.ibiko.social.campaign;

import java.util.List;

/**
 * The business's products as one plain-text price list to paste into WhatsApp (a chat, Status or a group): the
 * business name, each product with its price, sizes or colours, sold-out ones marked, and how to order. Light on data:
 * words only, no pictures.
 */
public final class PriceList {
    private PriceList() {
    }

    /** The list, or "" when there are no products with a name. */
    public static String of(String business, List<Product> products, String whatsapp) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Product p : products) {
            String name = p.name.trim();
            if (name.isEmpty()) {
                continue;
            }
            n++;
            b.append(n).append(". ").append(name);
            String price = price(p.price);
            if (!price.isEmpty()) {
                b.append(" – ").append(price);
            }
            if (p.soldOut()) {
                b.append(" (sold out)");
            }
            b.append('\n');
            String v = p.variants.trim().replaceAll("\\s+", " ");
            if (!v.isEmpty()) {
                b.append("   ").append(v).append('\n');
            }
        }
        if (n == 0) {
            return "";
        }
        String head = business == null || business.trim().isEmpty() ? "Price list" : business.trim() + " – price list";
        String order = WhatsApp.link(whatsapp, null);
        return "*" + head + "*\n\n" + b + "\n" + (order != null ? "To order, chat with us: " + order : "To order, reply to this message.");
    }

    /** "18000" or "₦18,000" → "₦18,000"; words ("Call for price") are kept as typed; "" when empty. */
    static String price(String typed) {
        String t = typed == null ? "" : typed.trim();
        if (t.isEmpty()) {
            return "";
        }
        long naira = Product.naira(t);
        return naira > 0 && t.replaceAll("[₦N,\\s0-9]", "").isEmpty()
                ? "₦" + String.format(java.util.Locale.ROOT, "%,d", naira) : t;
    }

    /** The picture's size: a phone screen, as WhatsApp Status shows it. */
    public static final int WIDTH = 1080, HEIGHT = 1920;
    /** Products drawn on one picture; the rest are counted at the bottom. */
    public static final int ON_PICTURE = 12;

    /** The price list as a page to draw for WhatsApp Status ("" when there are no products with a name). */
    public static String html(String business, List<Product> products, String whatsapp) {
        StringBuilder rows = new StringBuilder();
        int n = 0, more = 0;
        for (Product p : products) {
            String name = p.name.trim();
            if (name.isEmpty()) {
                continue;
            }
            if (n >= ON_PICTURE) {
                more++;
                continue;
            }
            n++;
            String price = price(p.price);
            rows.append("<div class='row").append(p.soldOut() ? " out" : "").append("'><div class='nm'>")
                    .append(WeeklyReport.esc(name));
            String v = p.variants.trim().replaceAll("\\s+", " ");
            if (!v.isEmpty()) {
                rows.append("<div class='v'>").append(WeeklyReport.esc(v)).append("</div>");
            }
            rows.append("</div><div class='pr'>").append(WeeklyReport.esc(p.soldOut() ? "Sold out" : price)).append("</div></div>");
        }
        if (n == 0) {
            return "";
        }
        String head = business == null || business.trim().isEmpty() ? "Price list" : business.trim();
        String link = WhatsApp.link(whatsapp, null);
        String order = whatsapp != null && !whatsapp.trim().isEmpty() && link != null
                ? "Order on WhatsApp: " + whatsapp.trim() : "Reply to order";
        int size = n <= 7 ? 56 : n <= 9 ? 46 : 38;
        return "<!doctype html><html><head><meta charset='utf-8'><style>"
                + "*{box-sizing:border-box;margin:0}body{width:" + WIDTH + "px;height:" + HEIGHT + "px;background:#14121f;color:#f4f2ff;"
                + "font-family:sans-serif;padding:90px 70px;display:flex;flex-direction:column;gap:34px}"
                + "h1{font-size:80px;line-height:1.1}.sub{font-size:38px;color:#a9a3c9;margin-top:14px}"
                + ".list{background:#221f35;border-radius:36px;padding:20px 44px;flex:1;display:flex;flex-direction:column;justify-content:center}"
                + ".row{display:flex;justify-content:space-between;align-items:center;gap:30px;padding:" + (size / 2) + "px 0;"
                + "border-bottom:2px solid #2f2b48;font-size:" + size + "px}.row:last-child{border-bottom:0}"
                + ".nm{font-weight:600;overflow:hidden}.v{font-size:" + (size * 2 / 3) + "px;color:#a9a3c9;font-weight:400;margin-top:6px}"
                + ".pr{white-space:nowrap;font-weight:700;color:#ff8a6b}.out .nm,.out .pr{color:#6f6a8f}"
                + ".more{font-size:34px;color:#a9a3c9;text-align:center}"
                + ".order{background:#25d366;color:#08240f;border-radius:999px;padding:30px;text-align:center;font-size:46px;font-weight:700}"
                + "</style></head><body><div><h1>" + WeeklyReport.esc(head) + "</h1><div class='sub'>Price list</div></div>"
                + "<div class='list'>" + rows + "</div>"
                + (more > 0 ? "<div class='more'>+ " + more + " more \u2013 ask us</div>" : "")
                + "<div class='order'>" + WeeklyReport.esc(order) + "</div></body></html>";
    }
}
