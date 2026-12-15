package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Product;

/**
 * A short video of one product from its own photo: 5, 15 or 30 seconds of captioned slides. The name and price open
 * it, the way to order closes it, and the facts in between come only from what the owner typed. Every caption is set
 * by the app, never painted by an image model, so no price or name is misspelt. Pure Java: the frames are drawn by
 * {@code ClipMaker}.
 */
public final class ProductVideo {
    private ProductVideo() {
    }

    /** The lengths offered, in seconds. */
    public static final int[] LENGTHS = {5, 15, 30};

    /** The slides: each caption and how long it shows (milliseconds, adding up to the length asked). */
    public static final class Board {
        public final List<String> lines = new ArrayList<String>();
        public int[] ms = new int[0];

        public int total() {
            int t = 0;
            for (int m : ms) {
                t += m;
            }
            return t;
        }
    }

    /** The storyboard for this product at this length; empty when there is nothing to sell. */
    public static Board of(Product p, Brand b, int seconds) {
        Board out = new Board();
        if (p == null || p.name.trim().isEmpty() || p.soldOut()) {
            return out;
        }
        boolean pidgin = b != null && b.voice.toLowerCase(Locale.ROOT).contains("pidgin");
        String price = ProductKit.price(p.price);
        String head = p.name.trim() + (price.isEmpty() ? "" : "\n" + price);
        // the facts in order of use to a buyer: what it is, the sizes, how few are left, then the rest of the words
        List<String> said = new ArrayList<String>();
        String about = p.about == null ? "" : p.about.trim().replaceAll("\\s+", " ");
        for (String s : about.split("(?<=[.!?])\\s+")) {
            if (!s.trim().isEmpty()) {
                said.add(ProductKit.cut(s.trim(), 90));
            }
        }
        List<String> middle = new ArrayList<String>();
        if (!said.isEmpty()) {
            middle.add(said.remove(0));
        }
        if (!p.variants.trim().isEmpty()) {
            middle.add((pidgin ? "E dey for: " : "Available in: ") + p.variants.trim());
        }
        String stock = p.stock == null ? "" : p.stock.trim();
        if (stock.matches("[1-5]")) {
            middle.add(pidgin ? "Na only " + stock + " remain" : "Only " + stock + " left");
        }
        middle.addAll(said);
        String number = b == null ? "" : b.whatsapp.trim();
        String close = (pidgin ? "Send us message for WhatsApp" : "Order on WhatsApp") + (number.isEmpty() ? "" : "\n" + number);

        int slides = seconds <= 5 ? 2 : seconds <= 15 ? 3 : 5;
        out.lines.add(head);
        for (int i = 0; i < middle.size() && out.lines.size() < slides - 1; i++) {
            out.lines.add(middle.get(i));
        }
        out.lines.add(close);
        int total = Math.max(5, Math.min(60, seconds)) * 1000, n = out.lines.size();
        out.ms = new int[n];
        for (int i = 0; i < n; i++) {
            out.ms[i] = total / n + (i < total % n ? 1 : 0);
        }
        return out;
    }
}
