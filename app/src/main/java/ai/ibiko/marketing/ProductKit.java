package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.WhatsApp;

/**
 * Product-to-Ad: one product (its photo, name, price, sizes, stock) becomes the words for every place it goes, each
 * cut to that network's limits. Product-true: every word comes from the product and the business as the owner typed
 * them. No price, discount, review or promise is invented, and the cost is never shown. The preview says what a
 * buyer sees before "See more" and what is missing.
 */
public final class ProductKit {
    private ProductKit() {
    }

    /** Where a piece goes: its name, what shows before "See more", and the most it may hold. */
    public enum Network {
        FACEBOOK("Facebook post", 125, 5000),
        INSTAGRAM("Instagram caption", 125, 2200),
        WHATSAPP("WhatsApp status", 700, 700),
        X("X post", 280, 280),
        AD("Facebook and Instagram ad", 125, 500);

        public final String shown;
        public final int fold, most;

        Network(String shown, int fold, int most) {
            this.shown = shown;
            this.fold = fold;
            this.most = most;
        }
    }

    /** One piece of the kit. */
    public static final class Piece {
        public final Network network;
        public final String text;
        /** The ad's headline (40 characters at most); "" for posts. */
        public final String headline;

        Piece(Network network, String text, String headline) {
            this.network = network;
            this.text = text;
            this.headline = headline;
        }
    }

    /** What a buyer sees first, and what needs fixing. */
    public static final class Preview {
        public String shown = "";
        public boolean folded;
        public final List<String> problems = new ArrayList<String>();
    }

    /** The kit for a product; empty when it has no name or is sold out (nothing to sell). */
    public static List<Piece> make(Product p, Brand b) {
        List<Piece> out = new ArrayList<Piece>();
        if (p == null || p.name.trim().isEmpty() || p.soldOut()) {
            return out;
        }
        boolean pidgin = b != null && b.voice.toLowerCase(Locale.ROOT).contains("pidgin");
        String name = p.name.trim(), price = price(p.price);
        String about = firstSentence(p.about);
        String sizes = p.variants.trim().isEmpty() ? "" : (pidgin ? "E dey for: " : "Available in: ") + p.variants.trim();
        String few = fewLeft(p.stock, pidgin);
        String chat = b == null ? null : WhatsApp.link(b.whatsapp, "Hi, I want the " + name);
        String ask = pidgin ? "Send us message for WhatsApp" : "Chat with us on WhatsApp to order";
        String act = chat == null ? (pidgin ? "Send us DM to order." : "Send us a message to order.") : ask + ": " + chat;
        String head = name + (price.isEmpty() ? "" : " – " + price);

        out.add(new Piece(Network.FACEBOOK, join(head, about, sizes, few, act), ""));
        out.add(new Piece(Network.INSTAGRAM, join(head, about, sizes, few, chat == null ? act
                : (pidgin ? "Send us message for WhatsApp (link for bio)." : "Order on WhatsApp: link in bio.")), ""));
        out.add(new Piece(Network.WHATSAPP, cut(join(head, about, few, pidgin ? "Reply this status to order." : "Reply to this status to order."),
                Network.WHATSAPP.most), ""));
        String x = join(head, about, act);
        if (x.length() > Network.X.most) {
            x = join(head, act);
        }
        out.add(new Piece(Network.X, cut(x, Network.X.most), ""));
        out.add(new Piece(Network.AD, cut(join(about.isEmpty() ? head : about, few, chat == null ? act : ask + "."), Network.AD.most),
                cut(head, 40)));
        return out;
    }

    /** The network a campaign post goes to ("facebook", "instagram", "x", "whatsapp"); Facebook's rules otherwise. */
    public static Network network(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return n.contains("insta") ? Network.INSTAGRAM : n.equals("x") || n.contains("twitter") ? Network.X
                : n.contains("whatsapp") ? Network.WHATSAPP : Network.FACEBOOK;
    }

    /** The preview of any post's words on a network, as in the post editor. */
    public static Preview preview(Network network, String text) {
        return preview(new Piece(network, text == null ? "" : text.trim(), ""));
    }

    /** The preview in words: what shows first, the length against the limit, and what to fix. */
    public static String describe(Network network, String text) {
        Preview v = preview(network, text);
        int n = text == null ? 0 : text.trim().length();
        StringBuilder b = new StringBuilder("On ").append(network.shown).append(" (").append(n).append(" of ")
                .append(network.most).append(" characters):\n").append(v.shown.isEmpty() ? "\u2014" : v.shown);
        for (String problem : v.problems) {
            b.append("\n\u26a0 ").append(problem);
        }
        return b.toString();
    }

    /** The preview of a piece: the first lines a buyer sees, and the problems to fix before it goes out. */
    public static Preview preview(Piece piece) {
        Preview v = new Preview();
        String t = piece.text;
        v.folded = t.length() > piece.network.fold;
        v.shown = v.folded ? cut(t, piece.network.fold - 12) + " See more" : t;
        if (t.length() > piece.network.most) {
            v.problems.add("Too long for " + piece.network.shown + " by " + (t.length() - piece.network.most) + " characters");
        }
        if (!t.contains("₦")) {
            v.problems.add("No price: buyers ask before they chat");
        }
        if (piece.network != Network.WHATSAPP && !t.contains("wa.me/") && !t.toLowerCase(Locale.ROOT).contains("link in bio")) {
            v.problems.add("No WhatsApp link: add your number in Your business");
        }
        String before = v.folded ? v.shown : t;
        if (t.contains("₦") && !before.contains("₦")) {
            v.problems.add("The price is hidden under “See more”");
        }
        return v;
    }

    /** The price as a buyer reads it: "18000" and "N18,000" become "₦18,000"; "" when none is given. */
    static String price(String given) {
        String d = given == null ? "" : given.replaceAll("[^0-9]", "");
        if (d.isEmpty() || d.length() > 12) {
            return given == null ? "" : given.trim();
        }
        return "₦" + String.format(Locale.ROOT, "%,d", Long.parseLong(d));
    }

    private static String fewLeft(String stock, boolean pidgin) {
        String s = stock == null ? "" : stock.trim();
        if (!s.matches("[0-9]{1,4}")) {
            return "";
        }
        int n = Integer.parseInt(s);
        return n > 0 && n <= 5 ? (pidgin ? "Na only " + n + " remain." : "Only " + n + " left.") : "";
    }

    private static String firstSentence(String about) {
        String a = about == null ? "" : about.trim().replaceAll("\\s+", " ");
        int dot = a.indexOf(". ");
        a = dot > 0 ? a.substring(0, dot + 1) : a;
        return cut(a, 160);
    }

    private static String join(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.trim().isEmpty()) {
                b.append(b.length() == 0 ? "" : "\n").append(p.trim());
            }
        }
        return b.toString();
    }

    /** Cut at a word to at most {@code most} characters, with "…" when cut. */
    static String cut(String s, int most) {
        if (s.length() <= most) {
            return s;
        }
        int at = s.lastIndexOf(' ', Math.max(0, most - 1));
        return (at > most / 2 ? s.substring(0, at) : s.substring(0, Math.max(0, most - 1))).trim() + "…";
    }
}
