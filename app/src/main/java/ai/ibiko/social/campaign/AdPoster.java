package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * An advertising poster in layers, the way an agency builds one: the background (a photo, or a scene drawn for the
 * trade), the brand (a mark, the business's name), the headline set large on a panel, the line under it on a ribbon,
 * the benefits with icons, the products in framed tiles, a call to act, and the contact bar. Every word on it is
 * set here, exactly as the brief has it, never painted by an image model: no misspelt name or wrong number. Nothing is
 * made up: benefits come from the business's own facts, contacts from its brief, and no badge or promise is added.
 * Colours follow the trade (emerald and gold for property, navy and electric blue for tech...) unless the brand has
 * its own. The seed picks the style (bold, luxury, minimal, corporate), so a campaign's posters vary. Pure Java.
 */
public final class AdPoster {
    private AdPoster() {
    }

    /** A trade's colours: deep ground, main, accent (headline), call to act, and its scene. */
    static final class Trade {
        final String name, deep, main, accent, cta, scene;

        Trade(String name, String deep, String main, String accent, String cta, String scene) {
            this.name = name;
            this.deep = deep;
            this.main = main;
            this.accent = accent;
            this.cta = cta;
            this.scene = scene;
        }
    }

    static final Trade[] TRADES = {
            new Trade("property", "#0b3d1f", "#1d7a3a", "#f5b81c", "#d62828", "fields"),
            new Trade("tech", "#0a1a3f", "#1f4fd8", "#38bdf8", "#f97316", "grid"),
            new Trade("food", "#5a1a06", "#e4572e", "#ffc93c", "#2e7d32", "warm"),
            new Trade("health", "#0b3b5c", "#1e88e5", "#7ed6a5", "#1565c0", "soft"),
            new Trade("luxury", "#0c0c0c", "#2a2a2a", "#d4af37", "#d4af37", "night"),
            new Trade("fashion", "#111111", "#3a3a3a", "#f2f2f2", "#e11d48", "studio"),
            new Trade("beauty", "#4a1030", "#c2185b", "#f8bbd0", "#880e4f", "soft"),
            new Trade("education", "#14213d", "#2b59c3", "#fca311", "#e63946", "grid"),
            new Trade("auto", "#1b1b1b", "#b71c1c", "#ffd60a", "#b71c1c", "night"),
            new Trade("events", "#2b0a3d", "#7b2cbf", "#ffd166", "#ef476f", "night"),
            new Trade("travel", "#023e8a", "#0096c7", "#ffd60a", "#fb5607", "soft"),
            new Trade("finance", "#0b1f33", "#14532d", "#d4af37", "#1d4ed8", "grid"),
            new Trade("farm", "#1b4332", "#40916c", "#f4a261", "#bc4749", "fields"),
            new Trade("services", "#1e293b", "#0369a1", "#facc15", "#ea580c", "grid"),
            new Trade("faith", "#1e1b4b", "#4338ca", "#fcd34d", "#7c3aed", "night"),
            new Trade("general", "#102a43", "#0f766e", "#fbbf24", "#dc2626", "soft"),
    };

    private static final String[][] TRADE_WORDS = {
            {"property", "land|plot|estate|real estate|property|properties|house|home|apartment|rent|lease|acre|survey|building|realtor"},
            {"tech", "tech|software|app|phone|laptop|computer|gadget|electronic|solar|inverter|internet|cyber|digital|web"},
            {"food", "food|cake|bak|restaurant|kitchen|chef|meal|snack|drink|juice|catering|grill|pizza|chops|rice|farm produce"},
            {"health", "health|clinic|hospital|pharma|drug|doctor|dental|medic|fitness|gym|wellness|care"},
            {"luxury", "luxury|premium|jewel|gold|watch|perfume|exclusive"},
            {"fashion", "fashion|cloth|wear|shoe|bag|tailor|fabric|boutique|style|outfit"},
            {"beauty", "beauty|hair|salon|makeup|skin|spa|nail|lash|cosmetic"},
            {"education", "school|tutor|lesson|course|class|training|academy|exam|learn"},
            {"auto", "car|auto|vehicle|mechanic|tyre|motor|spare part"},
            {"events", "event|concert|party|wedding plan|show|festival|ticket|conference|summit|launch|hangout|dj"},
            {"travel", "travel|tour|flight|visa|hotel|holiday|vacation|trip|resort"},
            {"finance", "loan|bank|finance|invest|insurance|savings|fintech|crypto|account|pension|tax|accounting"},
            {"farm", "farm|agric|poultry|fish|livestock|crop|fertili|seed|harvest"},
            {"services", "clean|laundry|logistic|courier|repair|plumb|electric|printing|security|consult|agency|marketing|design"},
            {"faith", "church|mosque|ministry|crusade|prayer|worship|fellowship|sermon"},
    };

    /** The trade a business is in, from its name, offer and audience. */
    static Trade trade(Campaign.Brief b) {
        String all = (b.business + " " + b.offer + " " + b.audience + " " + b.facts).toLowerCase(Locale.ROOT);
        for (String[] t : TRADE_WORDS) {
            if (java.util.regex.Pattern.compile("\\b(" + t[1] + ")").matcher(all).find()) {
                for (Trade tr : TRADES) {
                    if (tr.name.equals(t[0])) {
                        return tr;
                    }
                }
            }
        }
        return TRADES[TRADES.length - 1];
    }

    /** Ways to ask for the call, taken in turn across a campaign's posters (each fits the button). */
    static final String[] CALLS = {"Chat with us on WhatsApp", "Call or WhatsApp for more info", "WhatsApp us for details",
            "Call us today", "Call or chat to order", "Message us on WhatsApp"};

    /** The plain dark colours a campaign's pictures may be laid on: {name, colour}. "Brand colour" leaves it to the brand. */
    public static final String[][] GROUNDS = {
            {"Brand colour", ""}, {"Navy", "#0b1f3a"}, {"Forest green", "#0c3b24"}, {"Maroon", "#4a0d1a"}, {"Charcoal", "#1c1f24"},
            {"Deep purple", "#2a1240"}, {"Teal", "#063a3d"}, {"Chocolate", "#3a2213"}, {"Black", "#0a0a0a"},
    };

    /** The names of {@link #GROUNDS}, for a choice row. */
    public static String[] groundNames() {
        String[] out = new String[GROUNDS.length];
        for (int i = 0; i < GROUNDS.length; i++) {
            out[i] = GROUNDS[i][0];
        }
        return out;
    }

    /** The colour a campaign chose to lay its pictures on, or "" for the brand's own. */
    public static String ground(Campaign.Brief b) {
        String n = b == null || b.ground == null ? "" : b.ground.trim();
        for (String[] g : GROUNDS) {
            if (g[0].equalsIgnoreCase(n)) {
                return g[1];
            }
        }
        return "";
    }

    /** The colours a brief's ads use: {deep, main, accent, call to act}: the brand's own when it has them, else its trade's. */
    static String[] palette(Campaign.Brief b) {
        Trade t = trade(b);
        List<String> own = brandColours(b.colours);
        String deep = !ground(b).isEmpty() ? ground(b) : own.size() > 1 ? DesignGen.hsl(DesignGen.hue(own.get(0)), 70, 14) : t.deep;
        return new String[] {deep, own.isEmpty() ? t.main : own.get(0), own.size() > 1 ? own.get(1) : t.accent, t.cta};
    }

    /** The two #rrggbb colours the model chose in a post's poster direction; empty unless both are there. */
    static List<String> askedColours(java.util.Map<String, Object> asked) {
        List<String> out = new ArrayList<String>();
        for (String c : ai.ibiko.brain.MiniJson.strings(asked.get("colors"))) {
            String t = c.trim().toLowerCase(Locale.ROOT);
            if (t.matches("#[0-9a-f]{6}") && out.size() < 2) {
                out.add(t);
            }
        }
        return out.size() == 2 ? out : new ArrayList<String>();
    }

    static List<String> brandColours(String said) {
        List<String> out = new ArrayList<String>();
        if (said == null) {
            return out;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("#[0-9a-fA-F]{6}\\b").matcher(said);
        while (m.find() && out.size() < 3) {
            out.add(m.group().toLowerCase(Locale.ROOT));
        }
        String[][] named = {{"emerald", "#047857"}, {"green", "#15803d"}, {"gold", "#f5b81c"}, {"yellow", "#facc15"},
                {"navy", "#0b2545"}, {"blue", "#1d4ed8"}, {"red", "#c62828"}, {"orange", "#f97316"}, {"purple", "#6d28d9"},
                {"pink", "#db2777"}, {"black", "#111111"}, {"maroon", "#7f1d1d"}, {"teal", "#0f766e"}, {"brown", "#5d4037"}};
        String low = said.toLowerCase(Locale.ROOT);
        for (String[] n : named) {
            if (out.size() < 3 && java.util.regex.Pattern.compile("\\b" + n[0] + "\\b").matcher(low).find()) {
                out.add(n[1]);
            }
        }
        return out;
    }

    /** Up to {@code most} short benefits, from the business's own facts and offer only. */
    static List<String> benefits(Campaign.Brief b, int most) {
        List<String> out = new ArrayList<String>();
        for (String raw : (b.facts + "\n" + b.offer).split("[\\n;•|]+|(?<=[a-z])\\.\\s+|,\\s+(?=[A-Z])")) {
            String f = raw.replaceAll("^[\\s\\-*–—\\d.)]+", "").replaceAll("[.\\s]+$", "").trim();
            if (f.length() < 4 || f.length() > 34 || f.split("\\s+").length > 5 || f.matches("(?i).*(https?://|www\\.|@|\\+?\\d{7,}).*")) {
                continue; // a whole sentence, a link or a number: not a benefit line
            }
            String k = f.toLowerCase(Locale.ROOT);
            boolean dup = false;
            for (String o : out) {
                dup |= o.toLowerCase(Locale.ROOT).equals(k);
            }
            if (!dup) {
                out.add(Character.toUpperCase(f.charAt(0)) + f.substring(1));
            }
            if (out.size() >= most) {
                break;
            }
        }
        return out;
    }

    /** An icon for a benefit, by its words (line icons, 24 by 24). */
    static String icon(String benefit) {
        String b = benefit.toLowerCase(Locale.ROOT);
        String[][] icons = {
                {"road|drive|tarred|street|transport", "<path d='M8 3L5 21M16 3l3 18'/><path d='M12 5v3M12 11v3M12 17v3'/>"},
                {"locat|area|near|minutes|close to|map", "<path d='M12 22s7-7.5 7-12a7 7 0 1 0-14 0c0 4.5 7 12 7 12z'/><circle cx='12' cy='10' r='2.5'/>"},
                {"secure|safe|title|document|c of o|verified|genuine|trust|guarant|insur|registered|licen", "<path d='M12 2l8 3v6c0 5-3.5 9-8 11-4.5-2-8-6-8-11V5z'/><path d='M8.5 12l2.5 2.5 4.5-5'/>"},
                {"grow|value|profit|return|invest|appreciat|roi", "<path d='M3 20h18'/><path d='M6 16v-3M10 16v-6M14 16v-4M18 16V7'/><path d='M14 6h4v4'/>"},
                {"\\bhome\\b|house|residential|apartment|\\broom|\\blive\\b", "<path d='M3 11l9-7 9 7'/><path d='M5 10v10h14V10'/><path d='M10 20v-6h4v6'/>"},
                {"pay|instal|plan|flexible|afford|price|cheap|discount|naira|budget", "<rect x='3' y='6' width='18' height='13' rx='2'/><path d='M3 10h18M7 15h4'/>"},
                {"deliver|ship|dispatch|logistic", "<path d='M2 6h12v10H2zM14 10h4l3 3v3h-7'/><circle cx='6' cy='18' r='2'/><circle cx='17' cy='18' r='2'/>"},
                {"fast|quick|24|hour|same day|time|open", "<circle cx='12' cy='12' r='9'/><path d='M12 7v5l3 2'/>"},
                {"fresh|natural|organic|green|clean|serene|environment|quiet", "<path d='M5 19c0-8 6-14 15-14 0 9-6 15-14 15'/><path d='M5 19l7-7'/>"},
                {"quality|best|premium|top|award|expert|professional|experience", "<path d='M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z'/>"},
                {"support|service|help|care|customer|friendly", "<path d='M4 14v-2a8 8 0 0 1 16 0v2'/><rect x='3' y='14' width='4' height='6' rx='1'/><rect x='17' y='14' width='4' height='6' rx='1'/>"},
                {"commercial|business|shop|office|store", "<path d='M3 9l2-5h14l2 5'/><path d='M4 9v11h16V9'/><path d='M9 20v-6h6v6'/>"},
        };
        for (String[] i : icons) {
            if (java.util.regex.Pattern.compile(i[0]).matcher(b).find()) {
                return i[1];
            }
        }
        return "<path d='M5 12l4.5 4.5L19 7'/>"; // a plain tick
    }

    private static String svg(String paths, String colour, int size) {
        return "<svg width='" + size + "' height='" + size + "' viewBox='0 0 24 24' fill='none' stroke='" + colour
                + "' stroke-width='1.8' stroke-linecap='round' stroke-linejoin='round'>" + paths + "</svg>";
    }

    /** The WhatsApp number as people read it (+234 803 123 4567), or "" when the brief has none. */
    static String phone(String whatsapp) {
        String d = whatsapp == null ? "" : whatsapp.replaceAll("(?i)https?://(wa\\.me|api\\.whatsapp\\.com/send\\?phone=)/?", "")
                .replaceAll("[^0-9+]", "");
        String n = d.replace("+", "");
        if (!d.startsWith("+") && n.matches("0[789][01]\\d{8}")) {
            n = "234" + n.substring(1); // 0803… is +234 803…, not "+0803…"
        }
        if (n.length() < 8 || n.length() > 15) {
            return "";
        }
        if (n.startsWith("234") && n.length() == 13) {
            return "+234 " + n.substring(3, 6) + " " + n.substring(6, 9) + " " + n.substring(9);
        }
        return "+" + n;
    }

    /** A link as people read it: "adasbakery.ng". */
    static String site(String link) {
        if (link == null || link.trim().isEmpty() || link.contains("wa.me")) {
            return "";
        }
        String s = link.trim().replaceAll("(?i)^https?://(www\\.)?", "").replaceAll("/+$", "");
        // a listing's long address reads as its site only ("jiji.ng"); a short page stays whole ("adasbakery.ng/cakes")
        return s.length() > 28 && s.indexOf('/') > 0 ? s.substring(0, s.indexOf('/')) : s;
    }

    /** The business's initials, for its mark when it has no logo. */
    static String initials(String name) {
        StringBuilder s = new StringBuilder();
        for (String w : name.trim().split("\\s+")) {
            if (!w.isEmpty() && Character.isLetterOrDigit(w.charAt(0)) && s.length() < 2) {
                s.append(Character.toUpperCase(w.charAt(0)));
            }
        }
        return s.length() == 0 ? "★" : s.toString();
    }

    static final String[] STYLES = {"bold", "luxury", "minimal", "corporate"};

    /**
     * The poster for one post, {@code w} by {@code h}: {@code photo} (an image address, or "") is the main picture;
     * without one a scene is drawn for the trade.
     */
    public static String make(Campaign c, Campaign.Item it, String photo, int w, int h) {
        Art a = new Art();
        a.hero = photo == null ? "" : photo;
        a.price = priceOf(c, it);
        return make(c, it, a, w, h);
    }

    /** The real price of the product a post shows, as the catalog has it ("" when it shows none or has no price). */
    static String priceOf(Campaign c, Campaign.Item it) {
        if (c == null || it == null || it.product.isEmpty()) {
            return "";
        }
        for (Product p : c.brief.products) {
            if (p.id.equals(it.product)) {
                return naira(p.price);
            }
        }
        return "";
    }

    /** A price as people read it: a bare number gets the naira sign and commas ("18000" is ₦18,000); else as typed. */
    static String naira(String price) {
        String p = price == null ? "" : price.trim();
        if (p.matches("\\d{1,12}")) {
            return "\u20A6" + String.format(Locale.ROOT, "%,d", Long.parseLong(p));
        }
        return p.length() > 24 ? "" : p;
    }

    /** The pictures a poster may use beyond its words: the main photo, and photos with a caption for the tiles. */
    public static final class Art {
        public String hero = "";
        /** The product's real price, shown in a badge ("" for none): never made up, always the catalog's. */
        public String price = "";
        /** The business's own logo (an address), shown in place of its initials; "" for none. */
        public String logo = "";
        /** The space around the logo on its tile, a percent on each side (0: the logo fills the tile). */
        public int logoPad = 10;
        /** {address, caption}: each a photo of something the brief says (a product, a benefit). */
        public final List<String[]> tiles = new ArrayList<String[]>();
        /**
         * The owner's own photos (addresses) set inside the banner, framed on its right: one framed photo, or a
         * collage of two to four; empty for a poster without them. The words keep the left.
         */
        public final List<String> framed = new ArrayList<String>();
        /** The product photo with its background taken away (a transparent PNG address), set on the poster's plain ground; "" for none. */
        public String cutout = "";
        /** The creative director's choices ("" or empty: the poster's own): style, trade, colours, call to act, benefits. */
        public String style = "", trade = "", cta = "";
        public final List<String> colors = new ArrayList<String>(), benefits = new ArrayList<String>();
    }

    /** Sizes for every platform: name, width, height. */
    public static final Object[][] SIZES = {
            {"Instagram and Facebook feed", 1080, 1350}, {"Square post", 1080, 1080}, {"Story and WhatsApp Status", 1080, 1920},
            {"Website banner", 1920, 800}, {"YouTube thumbnail", 1280, 720}, {"A4 flyer (150 dpi)", 1240, 1754},
    };

    /** The poster at {@code w} by {@code h} with the campaign's photos: tall and square stack, wide splits in two. */
    public static String make(Campaign c, Campaign.Item it, Art art, int w, int h) {
        String photo = art.hero;
        Campaign.Brief b = c.brief;
        Random r = new Random(it.seed);
        java.util.Map<String, Object> asked = AdDirector.posterOf(it.design); // what the model directed for this post
        String wantStyle = !art.style.isEmpty() ? art.style : ai.ibiko.brain.MiniJson.str(asked.get("style"), "").trim().toLowerCase(Locale.ROOT);
        String wantCta = !art.cta.isEmpty() ? art.cta : AdDirector.honest(ai.ibiko.brain.MiniJson.str(asked.get("cta"), "").trim(), b);
        Trade t = trade(b);
        for (Trade tr : TRADES) {
            if (tr.name.equals(art.trade)) {
                t = tr;
            }
        }
        String style = STYLES[(int) Math.floorMod(it.seed, (long) STYLES.length)];
        if ("luxury".equals(t.name) && r.nextBoolean()) {
            style = "luxury";
        }
        if (java.util.Arrays.asList(STYLES).contains(wantStyle)) {
            style = wantStyle;
        }
        List<String> own = brandColours(b.colours);
        if (own.isEmpty() && art.colors.size() >= 2) {
            own = art.colors; // the brand has none of its own: the director's
        }
        if (own.isEmpty()) {
            own = askedColours(asked); // nor a director's poster plan: the colours the planner chose for this post
        }
        String deep = own.size() > 1 ? DesignGen.hsl(DesignGen.hue(own.get(0)), 70, 14) : t.deep;
        String main = own.isEmpty() ? t.main : own.get(0);
        String accent = own.size() > 1 ? own.get(1) : t.accent;
        String cta = t.cta;
        if ("luxury".equals(style)) {
            deep = "#0c0c0c";
            accent = own.size() > 1 ? accent : "#d4af37";
        }
        String chosen = ground(b);
        if (!chosen.isEmpty()) {
            deep = chosen; // the dark colour the campaign chose
        }
        boolean light = "minimal".equals(style) && chosen.isEmpty();
        String ink = light ? deep : "#ffffff";
        String font = "luxury".equals(style) ? "Playfair Display" : "minimal".equals(style) ? "Outfit"
                : "corporate".equals(style) ? "Poppins" : "Montserrat";
        // the model's own design for this poster: its ground (unless the owner chose one), its shapes, font and ink
        SceneDesign designed = SceneDesign.of(asked.get("design"));
        String ground = designed == null || !chosen.isEmpty() ? "" : designed.css();
        String decor = designed == null ? "" : designed.svg(w, h);
        String askedFont = ai.ibiko.brain.MiniJson.str(asked.get("font"), "").trim();
        if (askedFont.matches("[A-Za-z0-9 ]{3,40}")) {
            font = askedFont;
        }
        String askedInk = SceneDesign.hex(ai.ibiko.brain.MiniJson.str(asked.get("ink"), ""));
        String under = designed != null && !designed.background.isEmpty() && chosen.isEmpty() ? designed.background.get(0) : deep;
        if (askedInk != null && !light && Math.abs(SceneDesign.lum(askedInk) - SceneDesign.lum(under)) > 0.45) {
            ink = askedInk; // the model's colour for the words, when it reads on the ground
        }
        List<String> frames = art.framed.size() > 4 ? art.framed.subList(0, 4) : art.framed;
        boolean cutOut = frames.isEmpty() && art.cutout != null && !art.cutout.isEmpty();
        boolean framed = !frames.isEmpty() || cutOut; // either takes the poster's right, the words keep the left
        if (framed) {
            photo = ""; // the plain ground, the owner's photos (or the cut-out product) on it
        }
        boolean hasPhoto = photo != null && !photo.isEmpty();

        String head = DesignGen.esc(it.headline == null ? "" : it.headline.trim());
        String[] words = head.split("\\s+");
        int cut = words.length >= 3 ? (words.length + 1) / 2 : words.length; // the first half lit, the rest plain
        StringBuilder lit = new StringBuilder("<span class='lit'>");
        for (int i = 0; i < words.length; i++) {
            lit.append(i == cut ? "</span><br><span class='plain'>" : i == 0 ? "" : " ").append(words[i]);
        }
        lit.append("</span>");
        int longest = 1;
        for (String wd : words) {
            longest = Math.max(longest, wd.length());
        }
        boolean upper = !"luxury".equals(style) && !"minimal".equals(style);
        // the headline fits the panel: by its longest word across, by its length down
        boolean wide = w > h * 1.25;
        int panel = (int) (w * (framed ? 0.42 : wide ? 0.44 : "corporate".equals(style) ? 0.5 : 0.56));
        int size = (int) Math.min(Math.min(w, h) * 0.13, Math.min(panel / (longest * (upper ? 0.68 : 0.56)), w * 0.62 / Math.max(2, Math.sqrt(head.length()) * 1.1)));
        size = Math.max(44, size);

        List<String> perks = framed ? new ArrayList<String>() : art.benefits.isEmpty() ? benefits(b, 5) : art.benefits;
        List<String[]> goods = new ArrayList<String[]>();
        int mostTiles = framed ? 0 : wide ? 2 : 3;
        for (Product p : b.products) {
            if (!p.photo.isEmpty() && goods.size() < mostTiles && !p.id.equals(it.product)) {
                goods.add(new String[] {Catalog.PHOTO + Catalog.safe(p.id), p.name});
            }
        }
        for (String[] t2 : art.tiles) {
            if (goods.size() < mostTiles && t2.length == 2 && !t2[0].isEmpty()) {
                goods.add(t2);
            }
        }
        // the banner gives the phone number only: no web address, in the contact bar or the call to act
        String phone = phone(b.whatsapp), site = "";
        boolean linky = wantCta.matches("(?i).*(https?:|www\\.|\\.(com|ng|net|org|co|io|shop|store)\\b).*");
        String act = wantCta.length() >= 3 && wantCta.length() <= 32 && !linky ? wantCta
                : !phone.isEmpty() ? CALLS[(int) Math.floorMod(it.seed, (long) CALLS.length)] : "Message us today";

        StringBuilder s = new StringBuilder("<!doctype html><html><head><link rel=\"stylesheet\" href=\"https://fonts.googleapis.com/css2?family=")
                .append(font.replace(' ', '+')).append(":ital,wght@0,600;0,800;0,900;1,700&family=Inter:wght@500;600;700&display=swap\"><style>")
                .append("*{box-sizing:border-box}body{margin:0;width:").append(w).append("px;height:").append(h)
                .append("px;position:relative;overflow:hidden;font-family:'").append(font).append("',Roboto,sans-serif;color:").append(ink).append(";background:")
                .append(light ? "#f7f5ef" : deep).append(ground.isEmpty() ? "" : ";background:" + ground).append("}")
                .append(".abs{position:absolute}.sans{font-family:Inter,Roboto,sans-serif}")
                .append("h1{margin:0;font-size:").append(size).append("px;line-height:1.02;font-weight:900;letter-spacing:").append(upper ? "-1px" : "-.5px")
                .append(";").append(upper ? "text-transform:uppercase;" : "").append("}")
                .append(".lit{color:").append(accent).append(";filter:drop-shadow(0 4px 0 ").append(DesignGen.rgba(darken(deep), .8)).append(")}")
                .append(".plain{color:").append(light ? deep : ink).append(";filter:drop-shadow(0 4px 0 ").append(DesignGen.rgba(darken(deep), .6)).append(")}")
                .append("</style></head><body>");

        // layer 1: the ground
        if (hasPhoto) {
            s.append("<img src=\"").append(DesignGen.esc(photo)).append("\" class='abs' style=\"inset:0;width:").append(w).append("px;height:").append(h)
                    .append("px;object-fit:cover\">");
            s.append("<div class='abs' style=\"inset:0;background:linear-gradient(90deg,").append(DesignGen.rgba(light ? "#ffffff" : deep, .92)).append(" 0%,")
                    .append(DesignGen.rgba(light ? "#ffffff" : deep, .55)).append(" 48%,transparent 75%)\"></div>");
        } else {
            // no photo: the ground the model designed, else the brand's one plain colour, so the words and the product carry it
        }
        s.append(decor); // the model's shapes, over the ground and under everything else

        // layer 2: the brand
        int pad = (int) (w * 0.055);
        String name = DesignGen.esc(b.business.trim());
        if (!name.isEmpty()) {
            s.append("<div class='abs' style=\"left:").append(pad).append("px;top:").append(pad).append("px;display:flex;align-items:center;gap:18px\">")
                    .append(art.logo.isEmpty()
                            ? "<div style=\"width:84px;height:84px;border-radius:22px;background:linear-gradient(135deg," + main + ',' + deep
                            + ");border:3px solid " + accent + ";display:flex;align-items:center;justify-content:center;font-weight:900;font-size:36px;color:"
                            + accent + "\">" + DesignGen.esc(initials(b.business)) + "</div>"
                            : "<div style=\"width:96px;height:96px;border-radius:22px;background:#fff url('" + DesignGen.esc(art.logo)
                            + "') center/" + (100 - 2 * Math.max(0, Math.min(30, art.logoPad))) + "% no-repeat;box-shadow:0 4px 14px rgba(0,0,0,.25)\"></div>")
                    .append("<div style=\"font-weight:800;font-size:").append(name.length() > 22 ? 34 : 42).append("px;line-height:1.05;max-width:")
                    .append(w * 45 / 100).append("px;color:").append(light ? deep : ink).append(";text-shadow:0 2px 8px ").append(DesignGen.rgba("#000000", light ? 0 : .35))
                    .append("\">").append(name).append("</div></div>");
        }
        String kicker = DesignGen.esc(it.theme == null ? "" : it.theme.trim());
        if (!kicker.isEmpty() && kicker.length() <= 32 && art.price.isEmpty()) { // the price badge takes that corner
            s.append("<div class='abs' style=\"right:").append(pad).append("px;top:").append(pad + 14).append("px;font-style:italic;font-weight:700;font-size:34px;color:")
                    .append(light ? main : "#fff").append(";text-align:right;max-width:").append(w * 36 / 100).append("px;text-shadow:0 2px 8px ")
                    .append(DesignGen.rgba("#000000", light ? 0 : .4)).append("\">").append(kicker)
                    .append("<div style=\"height:5px;width:60%;margin:10px 0 0 auto;border-radius:5px;background:").append(accent).append("\"></div></div>");
        }

        int bottomBar = Math.max(96, Math.min(132, h * 12 / 100));
        String comp = composition(it.seed, ai.ibiko.brain.MiniJson.str(asked.get("layout"), ""));
        if (cutOut) {
            s.append(cutout(art.cutout, w, h, pad, bottomBar, light));
        } else if (framed) {
            s.append(frames(frames, w, h, pad, bottomBar, accent));
        }
        if (!wide && !framed && !"classic".equals(comp)) {
            s.append(compose(comp, style, light, hasPhoto, deep, main, accent, cta, lit.toString(), words, upper,
                    DesignGen.esc(it.line == null ? "" : it.line.trim()), act, perks, w, h, pad, bottomBar));
        } else {
        // layers 3 to 7, top to bottom in one column: the headline on its panel, the line on a ribbon, the call to
        // act (with the product tiles beside it), the benefits; the headline shrinks until the column fits
        int top = pad + 130, gap = 20;
        int right = wide || framed ? w * 52 / 100 : pad; // wide: the words on the left, the tiles and benefits on the right
        int colW = w - pad - right;
        int ctaFont = act.length() > 26 ? 32 : 36;
        if (framed && (int) (act.length() * ctaFont * 0.58) + 76 > colW) {
            ctaFont = Math.max(24, (int) ((colW - 76) / (act.length() * 0.58))); // the call to act keeps to the words' side
        }
        int ctaW = (int) (act.length() * ctaFont * 0.58) + 76;
        int n = Math.max(1, goods.size());
        // tiles beside the call to act when they fit there at a good size, else on their own row above it
        int inline = (colW - ctaW - 18 * (n + 1)) / n;
        boolean tileRow = !wide && !goods.isEmpty() && inline < 150;
        int tile = goods.isEmpty() ? 0 : wide ? Math.min(300, Math.min((w - right - pad) / 2 - 24, h - bottomBar - top - 260))
                : tileRow ? Math.min(260, (colW - 18 * (n - 1)) / n) : Math.min(220, inline);
        String line = DesignGen.esc(it.line == null ? "" : it.line.trim());
        int lineFont = line.length() > 50 ? 28 : 34;
        double lineChars = Math.max(10, (panel + 60 - 52) / (lineFont * 0.62));
        int lineH = line.isEmpty() ? 0 : (int) (Math.ceil(line.length() / lineChars) * lineFont * 1.25) + 24 + gap;
        int perksH = perks.isEmpty() || wide ? 0 : 170 + gap;
        int actH = Math.max(86, wide || tileRow ? 0 : tile) + gap + (tileRow ? tile + gap : 0);
        int room = h - bottomBar - 28 - top - lineH - perksH - actH;
        if (room < 220 && lineH > 0) { // a short banner: the headline matters more than the line under it
            room += lineH;
            lineH = 0;
            line = "";
        }
        int padIn = light ? 0 : 64;
        int headLines = 1;
        for (; size > 44; size -= 3) {
            double perLine = Math.max(3, (panel - padIn) / (size * (upper ? 0.68 : 0.56)));
            int litLen = 0, plainLen = 0;
            for (int i = 0; i < words.length; i++) {
                if (i < cut) {
                    litLen += words[i].length() + 1;
                } else {
                    plainLen += words[i].length() + 1;
                }
            }
            headLines = (int) (Math.ceil(litLen / perLine) + (plainLen > 0 ? Math.ceil(plainLen / perLine) : 0));
            if (longest <= perLine && headLines * size * 1.04 + padIn + 8 <= room) { // the longest word fits across too
                break;
            }
        }
        String tilt = "bold".equals(style) ? "-2deg" : "0deg";
        // a tall poster on the plain ground: the words sit together in the middle, not split to the top and the bottom
        boolean plainTall = !hasPhoto && !framed && !wide && h > w * 1.2;
        String panelBg = light ? "transparent" : "luxury".equals(style) ? "rgba(0,0,0,.55)" : DesignGen.rgba(deep, hasPhoto ? .82 : .9);
        s.append("<div class='abs' style=\"left:").append(pad).append("px;right:").append(right).append("px;top:").append(top).append("px;bottom:")
                .append(bottomBar + 28).append("px;display:flex;flex-direction:column;gap:").append(gap).append("px")
                .append(plainTall ? ";justify-content:center" : "").append("\">");
        s.append("<div style=\"align-self:flex-start;width:").append(panel).append("px;padding:").append(light ? "0" : "32px 32px 32px")
                .append(";border-radius:").append("corporate".equals(style) ? 8 : 28).append("px;background:").append(panelBg)
                .append(light ? "" : ";border:2px solid " + DesignGen.rgba(accent, .55) + ";box-shadow:0 24px 60px rgba(0,0,0,.35)")
                .append(";transform:rotate(").append(tilt).append(")\"><h1 style=\"font-size:").append(size).append("px\">").append(lit).append("</h1></div>");
        if (!line.isEmpty()) {
            s.append("<div class='sans' style=\"align-self:flex-start;max-width:").append(panel + 60).append("px;margin-left:").append("bold".equals(style) ? 30 : 0)
                    .append("px;padding:12px 26px;font-weight:700;font-size:").append(lineFont).append("px;line-height:1.25;")
                    .append(light ? "color:" + deep + ";border-left:8px solid " + accent
                            : "color:" + darken(deep) + ";background:linear-gradient(90deg," + accent + "," + lighten(accent) + ");border-radius:6px;transform:rotate("
                            + tilt + ");box-shadow:0 10px 24px rgba(0,0,0,.3)")
                    .append("\">").append(line).append("</div>");
        }
        s.append(plainTall ? "<div style=\"height:24px\"></div>" : "<div style=\"flex:1\"></div>");
        int tilesAt = s.length(); // a row of their own goes here when the tiles don't fit beside the call to act
        s.append("<div style=\"display:flex;align-items:center;gap:18px;min-height:").append(Math.max(86, wide || tileRow ? 0 : tile)).append("px\">")
                .append("<div style=\"padding:16px 30px;white-space:nowrap;background:linear-gradient(180deg,").append(lighten(cta)).append(',').append(cta)
                .append(");color:").append("luxury".equals(style) ? "#111" : "#fff").append(";font-weight:900;font-style:italic;font-size:")
                .append(ctaFont).append("px;border-radius:12px;transform:rotate(").append("bold".equals(style) ? "-3deg" : "0deg")
                .append(");box-shadow:0 12px 30px rgba(0,0,0,.35);border:3px solid rgba(255,255,255,.8)\">").append(DesignGen.esc(act)).append("</div>")
                .append("<div style=\"flex:1\"></div>");
        StringBuilder tiles = new StringBuilder();
        for (String[] g : goods) {
            tiles.append("<div style=\"position:relative;flex:none;width:").append(tile).append("px;height:").append(tile)
                    .append("px;border:6px solid #fff;border-radius:10px;overflow:hidden;box-shadow:0 12px 30px rgba(0,0,0,.35);transform:rotate(")
                    .append(r.nextInt(5) - 2).append("deg)\"><img src=\"").append(DesignGen.esc(g[0]))
                    .append("\" style=\"width:100%;height:100%;object-fit:cover\"><div class='sans' style=\"position:absolute;left:6px;right:6px;bottom:6px;padding:5px 8px;")
                    .append("background:").append(DesignGen.rgba(deep, .88)).append(";color:#fff;font-weight:700;font-size:18px;border-radius:6px;white-space:nowrap;")
                    .append("overflow:hidden;text-overflow:ellipsis\">").append(DesignGen.esc(g[1])).append("</div></div>");
        }
        if (!wide && !tileRow) {
            s.append(tiles);
        } else if (tileRow) {
            s.insert(tilesAt, "<div style=\"display:flex;gap:18px;justify-content:flex-end\">" + tiles + "</div>");
        }
        s.append("</div>");
        StringBuilder perkRow = new StringBuilder();
        if (!perks.isEmpty()) {
            StringBuilder keep = s;
            s = perkRow;
            s.append("<div class='sans' style=\"height:170px;flex:none;display:flex;align-items:center;border-radius:24px;background:")
                    .append(light ? "#fff" : DesignGen.rgba(deep, .9)).append(";border:2px solid ").append(DesignGen.rgba(accent, .5))
                    .append(";box-shadow:0 14px 40px rgba(0,0,0,.25)\">");
            for (int i = 0; i < perks.size(); i++) {
                s.append("<div style=\"flex:1;display:flex;flex-direction:column;align-items:center;gap:10px;padding:0 10px;text-align:center;")
                        .append(i > 0 ? "border-left:2px solid " + DesignGen.rgba(accent, .45) + ";" : "").append("\"><div style=\"width:66px;height:66px;border-radius:50%;")
                        .append("border:3px solid ").append(accent).append(";display:flex;align-items:center;justify-content:center\">")
                        .append(svg(icon(perks.get(i)), accent, 36)).append("</div><div style=\"font-weight:700;font-size:").append(perks.size() > 4 ? 21 : 24)
                        .append("px;line-height:1.15;color:").append(light ? deep : "#fff").append("\">").append(DesignGen.esc(perks.get(i))).append("</div></div>");
            }
            s.append("</div>");
            s = keep;
        }
        if (!wide) {
            s.append(perkRow);
        }
        s.append("</div>");
        if (wide) { // the right half: the tiles above, the benefits below
            s.append("<div class='abs' style=\"left:").append(Math.max(w - right + gap * 2, pad + panel + 36)).append("px;right:").append(pad).append("px;top:").append(top)
                    .append("px;bottom:").append(bottomBar + 28).append("px;display:flex;flex-direction:column;justify-content:flex-end;gap:24px\">")
                    .append("<div style=\"display:flex;gap:24px;justify-content:flex-end\">").append(tiles).append("</div>").append(perkRow).append("</div>");
        }

        }

        // layer 8: the contact bar
        s.append("<div class='abs sans' style=\"left:0;right:0;bottom:0;height:").append(bottomBar).append("px;background:#fff;display:flex;align-items:center;gap:22px;padding:0 ")
                .append(pad).append("px;border-top:6px solid ").append(accent).append("\">");
        if (!phone.isEmpty()) {
            s.append("<div style=\"flex-shrink:0;width:78px;height:78px;border-radius:50%;background:#25d366;display:flex;align-items:center;justify-content:center\">")
                    .append(svg("<path d='M4 20l1.3-4A8 8 0 1 1 8 18.7z'/><path d='M9 9c0 3 3 6 6 6l1-1.5-2-1-1 1c-1-.5-2-1.5-2.5-2.5l1-1-1-2z'/>", "#fff", 46))
                    .append("</div><div style=\"flex-shrink:0;color:").append(deep).append("\"><div style=\"font-size:22px;font-weight:600;font-style:italic\">Enquiries</div>")
                    .append("<div style=\"font-size:46px;font-weight:800;letter-spacing:-.5px;white-space:nowrap\">").append(DesignGen.esc(phone)).append("</div></div>");
        }
        s.append("<div style=\"margin-left:auto;text-align:right;color:").append(deep).append(";").append(phone.isEmpty() ? "" : "border-left:3px solid " + deep + ";padding-left:22px;")
                .append(";min-width:0;overflow:hidden\"><div style=\"font-size:32px;font-weight:800;white-space:nowrap;overflow:hidden;text-overflow:ellipsis\">").append(name).append("</div>")
                .append(site.isEmpty() ? "" : "<div style=\"font-size:24px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;color:" + main + "\">" + DesignGen.esc(site) + "</div>")
                .append("</div></div>");
        if (!art.price.isEmpty()) {
            int d = Math.max(150, Math.min(w, h) / 5);
            s.append("<div class='abs sans' style=\"top:").append(d / 4).append("px;right:").append(d / 4).append("px;min-width:").append(d)
                    .append("px;height:").append(d).append("px;padding:0 ").append(d / 6).append("px;border-radius:").append(d / 2)
                    .append("px;background:").append(accent).append(";color:#fff;display:flex;align-items:center;justify-content:center;font-weight:800;font-size:")
                    .append(Math.max(28, d / 4)).append("px;box-shadow:0 8px 24px rgba(0,0,0,.25)\">").append(DesignGen.esc(art.price)).append("</div>");
        }
        return s.append("</body></html>").toString();
    }

    /**
     * The owner's photos framed on the poster's right, between the brand line and the contact bar: one photo in a
     * white frame, two stacked, three as one large over two small, four as a grid. Each fills its frame (cropped,
     * never stretched).
     */
    static String frames(List<String> photos, int w, int h, int pad, int bottomBar, String accent) {
        int x0 = w * 52 / 100 + 12, x1 = w - pad * 2 / 3, y0 = pad + 150, y1 = h - bottomBar - 40;
        int gap = 18, fw = x1 - x0, fh = y1 - y0;
        List<int[]> boxes = new ArrayList<int[]>(); // {left, top, width, height}
        int n = photos.size();
        if (n == 1) {
            int bh = Math.min(fh, fw * 5 / 4);
            boxes.add(new int[]{x0, y0 + (fh - bh) / 2, fw, bh});
        } else if (n == 2) {
            int bh = (fh - gap) / 2;
            boxes.add(new int[]{x0, y0, fw, bh});
            boxes.add(new int[]{x0, y0 + bh + gap, fw, bh});
        } else if (n == 3) {
            int big = (fh - gap) * 3 / 5, small = fh - gap - big, half = (fw - gap) / 2;
            boxes.add(new int[]{x0, y0, fw, big});
            boxes.add(new int[]{x0, y0 + big + gap, half, small});
            boxes.add(new int[]{x0 + half + gap, y0 + big + gap, fw - half - gap, small});
        } else {
            int half = (fw - gap) / 2, bh = (fh - gap) / 2;
            for (int i = 0; i < 4; i++) {
                boxes.add(new int[]{x0 + (i % 2) * (half + gap), y0 + (i / 2) * (bh + gap), i % 2 == 0 ? half : fw - half - gap, bh});
            }
        }
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < boxes.size(); i++) {
            int[] bx = boxes.get(i);
            s.append("<div class='abs' style=\"left:").append(bx[0]).append("px;top:").append(bx[1]).append("px;width:").append(bx[2])
                    .append("px;height:").append(bx[3]).append("px;padding:8px;background:#fff;border-radius:22px;box-shadow:0 14px 34px rgba(0,0,0,.35)\">")
                    .append("<div style=\"width:100%;height:100%;border-radius:15px;background:#ddd url('").append(DesignGen.esc(photos.get(i)))
                    .append("') center/cover no-repeat\"></div></div>");
        }
        // an accent bar ties the frames to the words beside them
        s.append("<div class='abs' style=\"left:").append(x0 - 30).append("px;top:").append(y0).append("px;width:8px;height:")
                .append(Math.min(fh, 220)).append("px;border-radius:8px;background:").append(accent).append("\"></div>");
        return s.toString();
    }

    /**
     * The cut-out product on the poster's right, between the brand line and the contact bar: whole (never cropped), on
     * a soft round light of the ground's own colour, with a shadow under it so it stands on the poster.
     */
    static String cutout(String photo, int w, int h, int pad, int bottomBar, boolean light) {
        int x0 = w * 50 / 100, x1 = w - pad / 2, y0 = pad + 140, y1 = h - bottomBar - 30;
        int fw = x1 - x0, fh = y1 - y0, d = Math.min(fw, fh) * 9 / 10;
        return "<div class='abs' style=\"left:" + (x0 + (fw - d) / 2) + "px;top:" + (y0 + (fh - d) / 2) + "px;width:" + d + "px;height:" + d
                + "px;border-radius:50%;background:radial-gradient(circle," + DesignGen.rgba(light ? "#000000" : "#ffffff", light ? .06 : .14)
                + " 0%,transparent 70%)\"></div>"
                + "<img src=\"" + DesignGen.esc(photo) + "\" class='abs' style=\"left:" + x0 + "px;top:" + y0 + "px;width:" + fw + "px;height:" + fh
                + "px;object-fit:contain;filter:drop-shadow(0 26px 30px rgba(0,0,0,.45))\">";
    }

    /** Plots of land from above: fenced squares in shades of green, a road through them and pegs at the corners. */
    private static void plots(StringBuilder s, int w, int h, Random r, String accent) {
        int cell = Math.max(120, w / 5), road = cell / 4, rx = w / 3 + r.nextInt(w / 3);
        String[] greens = {"#6aa84f", "#4f8f37", "#7cb85e", "#5a9a40", "#8cc26c"};
        for (int y = -cell / 2; y < h; y += cell) {
            for (int x = -cell / 3; x < w; x += cell) {
                s.append("<rect x='").append(x + 6).append("' y='").append(y + 6).append("' width='").append(cell - 12).append("' height='").append(cell - 12)
                        .append("' fill='").append(greens[r.nextInt(greens.length)]).append("' stroke='#e9e2c8' stroke-width='4' stroke-dasharray='14 8'/>");
            }
        }
        s.append("<rect x='").append(rx).append("' y='0' width='").append(road).append("' height='").append(h).append("' fill='#cdbb8f'/>")
                .append("<rect x='0' y='").append(h * 3 / 5).append("' width='").append(w).append("' height='").append(road).append("' fill='#cdbb8f'/>");
        int px = rx + road + 6 + r.nextInt(Math.max(1, cell)), py = h / 5 + r.nextInt(h / 4);
        s.append("<rect x='").append(px).append("' y='").append(py).append("' width='").append(cell - 12).append("' height='").append(cell - 12)
                .append("' fill='none' stroke='").append(accent).append("' stroke-width='10' rx='6'/>");
    }

    /** The compositions a square or tall poster can take; wide banners keep the classic one. */
    static final String[] COMPOSITIONS = {"classic", "hero", "split", "stamp"};

    /** The composition the director named, else one chosen by the post's seed (so a campaign's posters differ). */
    static String composition(long seed, String asked) {
        String a = asked == null ? "" : asked.trim().toLowerCase(Locale.ROOT);
        if (java.util.Arrays.asList(COMPOSITIONS).contains(a)) {
            return a;
        }
        return COMPOSITIONS[(int) Math.floorMod(seed / 7, (long) COMPOSITIONS.length)];
    }

    /**
     * The words of a poster in a composition other than the classic column: "hero" sets the headline large and centred
     * over the ground; "split" lays a solid panel with a slanted edge over the lower half and sets the words on it;
     * "stamp" puts the headline in a big ringed disc. Each has the line, the call to act and up to three benefits.
     */
    static String compose(String comp, String style, boolean light, boolean hasPhoto, String deep, String main, String accent,
            String cta, String lit, String[] words, boolean upper, String line, String act, List<String> perks, int w, int h,
            int pad, int bottomBar) {
        int longest = 1, chars = 0;
        for (String wd : words) {
            longest = Math.max(longest, wd.length());
            chars += wd.length() + 1;
        }
        double k = upper ? 0.66 : 0.56;
        StringBuilder s = new StringBuilder();
        String ctaHtml = "<div style=\"display:inline-block;padding:18px 36px;background:linear-gradient(180deg," + lighten(cta) + "," + cta
                + ");color:" + ("luxury".equals(style) ? "#111" : "#fff") + ";font-weight:900;font-style:italic;font-size:"
                + (act.length() > 26 ? 32 : 38) + "px;border-radius:" + ("corporate".equals(style) ? 10 : 40)
                + "px;box-shadow:0 12px 30px rgba(0,0,0,.35);border:3px solid rgba(255,255,255,.85);white-space:nowrap\">"
                + DesignGen.esc(act) + "</div>";
        StringBuilder chips = new StringBuilder();
        for (int i = 0; i < perks.size() && i < 3; i++) {
            chips.append("<div class='sans' style=\"display:flex;align-items:center;gap:10px;padding:10px 18px;border-radius:30px;background:")
                    .append(DesignGen.rgba(deep, .78)).append(";border:2px solid ").append(DesignGen.rgba(accent, .6))
                    .append(";color:#fff;font-weight:700;font-size:24px\">").append(svg(icon(perks.get(i)), accent, 28))
                    .append(DesignGen.esc(perks.get(i))).append("</div>");
        }
        String onDark = "<style>.plain{color:#fff!important}</style>"; // the second half of the headline stays readable on a dark ground
        if ("hero".equals(comp)) {
            s.append(onDark);
            int size = (int) Math.max(56, Math.min(w * 0.15, Math.min(w * 0.86 / (longest * k), w * 0.86 * 3 / (chars * k))));
            // and down: the headline, the line, the call to act and the chips all fit between the brand and the contact bar
            int room = h - bottomBar - 36 - (pad + 120) - 8 - 28 * 4 - (line.isEmpty() ? 0 : 70) - 90 - (chips.length() == 0 ? 0 : 60);
            for (; size > 44; size -= 2) {
                int across = (int) Math.max(1, w * 0.86 / (size * k)); // letters a line holds
                int lines = 0;
                for (String part : lit.replaceAll("<[^>]+>", "\n").split("\n")) {
                    if (!part.trim().isEmpty()) {
                        lines += (int) Math.ceil(part.trim().length() / (double) across);
                    }
                }
                if (Math.max(2, lines) * size * 1.04 <= room) {
                    break;
                }
            }
            s.append("<div class='abs' style=\"inset:0;background:radial-gradient(ellipse at 50% 48%,").append(DesignGen.rgba(deep, hasPhoto ? .72 : .55))
                    .append(" 0%,").append(DesignGen.rgba(deep, .15)).append(" 70%)\"></div>");
            s.append("<div class='abs' style=\"left:").append(pad).append("px;right:").append(pad).append("px;top:").append(pad + 120).append("px;bottom:")
                    .append(bottomBar + 36).append("px;display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;gap:28px\">")
                    .append("<div style=\"width:120px;height:8px;border-radius:8px;background:").append(accent).append("\"></div>")
                    .append("<h1 style=\"font-size:").append(size).append("px;filter:drop-shadow(0 6px 18px rgba(0,0,0,.55))\">").append(lit).append("</h1>");
            if (!line.isEmpty()) {
                s.append("<div class='sans' style=\"max-width:82%;padding:12px 28px;border-radius:40px;background:").append(DesignGen.rgba("#ffffff", .92))
                        .append(";color:").append(deep).append(";font-weight:700;font-size:").append(line.length() > 50 ? 28 : 34).append("px\">").append(line).append("</div>");
            }
            s.append(ctaHtml).append("<div style=\"display:flex;flex-wrap:wrap;justify-content:center;gap:12px\">").append(chips).append("</div></div>");
        } else if ("split".equals(comp)) {
            int panelTop = !hasPhoto ? h * 20 / 100 // no photo above to show: the words take the poster
                    : h * (h > w * 1.5 ? 44 : h > w * 1.2 ? 34 : 38) / 100;
            int room = h - bottomBar - 30 - (panelTop + h * 6 / 100); // the panel's height for its words
            boolean roomy = room > 640;
            int words4 = room - 110 - (line.isEmpty() ? 0 : 70) - (roomy ? 140 : 0); // what the headline may take (the chips can wrap to two rows)
            int size = (int) Math.max(44, Math.min(Math.min(w * 0.12, words4 / 2.2), Math.min(w * 0.84 / (longest * k), w * 0.84 * 2.6 / (chars * k))));
            for (; size > 44; size -= 2) { // by the lines it really takes, so the call to act stays above the contact bar
                int across = (int) Math.max(1, (w - 2 * pad) / (size * k));
                int lines = 0;
                for (String part : lit.replaceAll("<[^>]+>", "\n").split("\n")) {
                    if (!part.trim().isEmpty()) {
                        lines += (int) Math.ceil(part.trim().length() / (double) across);
                    }
                }
                if (lines * size * 1.04 <= words4) {
                    break;
                }
            }
            if (!light) {
                s.append(onDark);
            }
            String ground = light ? "#f7f5ef" : deep;
            s.append("<div class='abs' style=\"left:0;right:0;top:").append(panelTop).append("px;bottom:0;background:").append(ground)
                    .append(";clip-path:polygon(0 10%,100% 0,100% 100%,0 100%)\"></div>")
                    .append("<div class='abs' style=\"left:0;right:0;top:").append(panelTop - 6).append("px;height:14px;background:").append(accent)
                    .append(";clip-path:polygon(0 85%,100% 0,100% 30%,0 100%)\"></div>");
            s.append("<div class='abs' style=\"left:").append(pad).append("px;right:").append(pad).append("px;top:").append(panelTop + h * 6 / 100)
                    .append("px;bottom:").append(bottomBar + 30).append("px;display:flex;flex-direction:column;gap:22px")
                    .append(!hasPhoto && h > w * 1.2 ? ";justify-content:center" : "").append("\">")
                    .append("<h1 style=\"font-size:").append(size).append("px\">").append(lit).append("</h1>");
            if (!line.isEmpty()) {
                s.append("<div class='sans' style=\"font-weight:600;font-size:").append(line.length() > 50 ? 28 : 34).append("px;line-height:1.3;color:")
                        .append(light ? deep : DesignGen.rgba("#ffffff", .9)).append(";border-left:8px solid ").append(accent).append(";padding-left:18px\">")
                        .append(line).append("</div>");
            }
            s.append(!hasPhoto && h > w * 1.2 ? "<div style=\"height:20px\"></div>" : "<div style=\"flex:1\"></div>")
                    .append("<div style=\"display:flex;align-items:center;gap:16px;flex-wrap:wrap\">").append(ctaHtml)
                    .append(roomy ? chips : new StringBuilder()).append("</div></div>");
        } else { // stamp
            s.append(onDark);
            int below = 120 + (line.isEmpty() ? 0 : 80) + (perks.isEmpty() ? 0 : 110) + 40; // the call to act, the line, the chips
            int disc = (int) Math.max(300, Math.min(w * 0.62, h - bottomBar - 34 - below - (pad + 120)));
            int size = (int) Math.max(36, Math.min(disc * 0.2, Math.min(disc * 0.8 / (longest * k), disc * 0.74 * 2.4 / (chars * k))));
            s.append("<div class='abs' style=\"left:").append((w - disc) / 2).append("px;top:").append(pad + 120).append("px;width:").append(disc)
                    .append("px;height:").append(disc).append("px;border-radius:50%;background:").append(DesignGen.rgba(deep, .9))
                    .append(";border:10px solid ").append(accent).append(";box-shadow:0 0 0 14px ").append(DesignGen.rgba(accent, .25))
                    .append(",0 30px 70px rgba(0,0,0,.45);display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;padding:")
                    .append(disc / 14).append("px;transform:rotate(-4deg)\"><h1 style=\"font-size:").append(size).append("px\">").append(lit).append("</h1></div>");
            s.append("<div class='abs' style=\"left:").append(pad).append("px;right:").append(pad).append("px;bottom:").append(bottomBar + 34)
                    .append("px;display:flex;flex-direction:column;align-items:center;gap:20px;text-align:center\">");
            if (!line.isEmpty()) {
                s.append("<div class='sans' style=\"padding:12px 26px;font-weight:700;font-size:").append(line.length() > 50 ? 28 : 34).append("px;color:")
                        .append(darken(deep)).append(";background:linear-gradient(90deg,").append(accent).append(',').append(lighten(accent))
                        .append(");border-radius:6px;transform:rotate(2deg);box-shadow:0 10px 24px rgba(0,0,0,.3)\">").append(line).append("</div>");
            }
            s.append(ctaHtml).append("<div style=\"display:flex;flex-wrap:wrap;justify-content:center;gap:12px\">").append(chips).append("</div></div>");
        }
        return s.toString();
    }

    private static String lighten(String hex) {
        return DesignGen.hsl(DesignGen.hue(hex), 85, Math.min(80, light(hex) + 18));
    }

    private static String darken(String hex) {
        return DesignGen.hsl(DesignGen.hue(hex), 60, Math.max(6, light(hex) - 22));
    }

    /** A colour's lightness (0–100). */
    static double light(String hex) {
        int v = Integer.parseInt(hex.substring(1), 16);
        double rr = ((v >> 16) & 255) / 255.0, gg = ((v >> 8) & 255) / 255.0, bb = (v & 255) / 255.0;
        return (Math.max(rr, Math.max(gg, bb)) + Math.min(rr, Math.min(gg, bb))) * 50;
    }
}
