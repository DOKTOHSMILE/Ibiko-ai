package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The running model as creative director: it reads the business and the ask, decides the concept, the style, the
 * colours, the headline, the benefits to show, the call to act and the photos to make, and answers with a plan.
 * Ibiko then makes the photos with the picture model and sets every word itself ({@link AdPoster}), so nothing is
 * misspelt. Whatever the plan claims beyond the brief (a price, a number, a promise) is dropped. Pure Java.
 */
public final class AdDirector {
    private AdDirector() {
    }

    /** What the model is told: think like an advertising creative director, answer with one plan. */
    public static final String SYSTEM = "You are a marketing creative director and graphic designer. Plan one advertising"
            + " poster or banner for the business below. First decide: what is advertised, the problem it solves, who it is"
            + " for, what makes the offer attractive, what the viewer should remember, and the one action to take. Then plan"
            + " it the way an agency would: a clear hierarchy (brand, headline, main picture, supporting line, benefits, call"
            + " to act, contacts), colours that fit the trade and the brand, a style that fits the feeling. Copy follows"
            + " attention, interest, desire, action. Never invent a price, discount, guarantee, title, location,"
            + " certification, testimonial or contact: use only what the brief says. Benefits are short (2 to 4 words) and"
            + " each comes from the brief's facts. " + Grounded.RULE + " The photos have no words in them: Ibiko sets every word. Reply with one"
            + " JSON object only: {\"concept\":\"one sentence\",\"trade\":\"property|tech|food|health|luxury|fashion|beauty|"
            + "education|auto|events|travel|finance|farm|services|faith|general\",\"style\":\"bold|luxury|minimal|corporate\","
            + "\"colors\":[\"#rrggbb main\",\"#rrggbb accent\"],\"kicker\":\"2 to 4 words over the corner\",\"headline\":\"3 to 6"
            + " punchy words\",\"line\":\"at most 9 words under it\",\"benefits\":[\"...\"],\"cta\":\"2 to 6 words to call or WhatsApp, no web address\",\"photo\":\"the"
            + " main photograph to make: subject, setting, people, light, framing with calm space on the left, no text\","
            + "\"tiles\":[{\"label\":\"a benefit from the list\",\"photo\":\"a photograph showing it, no text\"}]}";

    /** Added to the request for campaign posts: the model directs each post's poster. */
    public static final String POST_HOW = "For each post also direct its poster as \"poster\": {\"style\":\"bold, luxury,"
            + " minimal or corporate\",\"layout\":\"classic, hero, split or stamp\",\"cta\":\"2 to 6 words asking"
            + " them to call or WhatsApp (e.g. Call or WhatsApp for more info), never a web address\"}; vary the styles,"
            + " layouts and call-to-act wording across posts so no two posters look alike.";

    /** The plan, checked against the brief. */
    public static final class Plan {
        public String concept = "", trade = "", style = "", kicker = "", headline = "", line = "", cta = "", photo = "";
        public final List<String> colors = new ArrayList<String>(), benefits = new ArrayList<String>();
        /** {label, photo prompt}. */
        public final List<String[]> tiles = new ArrayList<String[]>();
    }

    /** The plan from the model's reply, keeping only what the brief supports; null when the reply holds none. */
    public static Plan plan(String reply, Campaign.Brief b) {
        Map<String, Object> m;
        try {
            String r = reply == null ? "" : reply.replaceAll("(?s)<think>.*?(</think>|$)", "");
            int a = r.indexOf('{'), z = r.lastIndexOf('}');
            if (a < 0 || z <= a) {
                return null;
            }
            m = MiniJson.obj(MiniJson.parse(r.substring(a, z + 1)));
        } catch (RuntimeException e) {
            return null;
        }
        Plan p = new Plan();
        p.concept = clip(m.get("concept"), 200);
        p.trade = clip(m.get("trade"), 20).toLowerCase(Locale.ROOT);
        p.style = clip(m.get("style"), 20).toLowerCase(Locale.ROOT);
        p.kicker = honest(clip(m.get("kicker"), 32), b);
        p.headline = honest(clip(m.get("headline"), 60), b);
        p.line = honest(clip(m.get("line"), 90), b);
        p.cta = honest(clip(m.get("cta"), 32), b);
        p.photo = clip(m.get("photo"), 600);
        for (String c : MiniJson.strings(m.get("colors"))) {
            if (c.trim().matches("#[0-9a-fA-F]{6}") && p.colors.size() < 2) {
                p.colors.add(c.trim().toLowerCase(Locale.ROOT));
            }
        }
        for (String f : MiniJson.strings(m.get("benefits"))) {
            String t = f.trim();
            if (stated(t, b) && p.benefits.size() < 5) {
                p.benefits.add(t);
            }
        }
        Object tiles = m.get("tiles");
        if (tiles instanceof List) {
            for (Object o : (List<?>) tiles) {
                Map<String, Object> t = MiniJson.obj(o);
                String label = clip(t.get("label"), 34), photo = clip(t.get("photo"), 400);
                if (!label.isEmpty() && !photo.isEmpty() && stated(label, b) && p.tiles.size() < 3) {
                    p.tiles.add(new String[] {label, photo});
                }
            }
        }
        return p.headline.isEmpty() ? null : p;
    }

    private static String clip(Object v, int most) {
        String s = MiniJson.str(v, "").replaceAll("\\s+", " ").trim();
        return s.length() > most ? s.substring(0, most).trim() : s;
    }

    /** The words, or "" when they claim a number, price or promise the brief doesn't make. */
    static String honest(String words, Campaign.Brief b) {
        if (words.isEmpty()) {
            return words;
        }
        String brief = (b.business + " " + b.offer + " " + b.facts + " " + b.audience + " " + b.link).toLowerCase(Locale.ROOT);
        java.util.regex.Matcher n = java.util.regex.Pattern.compile("\\d[\\d,.]*").matcher(words);
        while (n.find()) {
            if (!brief.contains(n.group().replaceAll("[.,]+$", ""))) {
                return ""; // a number the business never gave
            }
        }
        if (!Brand.madeUpPrices(words, b).isEmpty() || !Grounded.madeUpSite(words, b.words()).isEmpty()) {
            return ""; // a price or a website the business never gave
        }
        String low = words.toLowerCase(Locale.ROOT);
        for (String promise : new String[] {"guarantee", "100%", "free", "discount", "% off", "certified", "approved", "best in", "no. 1", "number one"}) {
            if (low.contains(promise) && !brief.contains(promise)) {
                return "";
            }
        }
        return words;
    }

    /** True when a benefit's words come from the brief (most of its longer words appear there) and claim nothing new. */
    static boolean stated(String benefit, Campaign.Brief b) {
        if (benefit.isEmpty() || benefit.length() > 34 || honest(benefit, b).isEmpty()) {
            return false;
        }
        String brief = (b.offer + " " + b.facts + " " + b.business).toLowerCase(Locale.ROOT);
        int words = 0, found = 0;
        for (String w : benefit.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (w.length() >= 4) {
                words++;
                String stem = w.length() > 5 ? w.substring(0, w.length() - 2) : w;
                found += brief.contains(stem) ? 1 : 0;
            }
        }
        return words > 0 && found * 2 >= words;
    }

    /** The ask for the model: the business as the brief has it, the pilot's words, and the size. */
    public static String ask(Campaign.Brief b, String said, String size) {
        StringBuilder s = new StringBuilder("Business: ").append(b.business.isEmpty() ? "(not named)" : b.business)
                .append("\nOffer: ").append(b.offer)
                .append(b.audience.isEmpty() ? "" : "\nAudience: " + b.audience)
                .append(b.facts.isEmpty() ? "" : "\nFacts it may state:\n" + b.facts)
                .append(b.colours.isEmpty() ? "" : "\nBrand colours: " + b.colours)
                .append(b.avoid.isEmpty() ? "" : "\nNever say: " + b.avoid)
                .append(b.whatsapp.isEmpty() ? "" : "\nWhatsApp: given (Ibiko adds it)")
                .append(b.link.isEmpty() ? "" : "\nWebsite: given (Ibiko adds it)");
        for (Product p : b.products) {
            s.append("\nProduct: ").append(p.name).append(p.price.isEmpty() ? "" : ", " + p.price);
        }
        return s.append("\nWhat the pilot asked: ").append(said).append("\nSize: ").append(size).toString();
    }

    /** The sizes a pilot can ask for, by the words they use; the feed size when none is named. */
    public static Object[] size(String said) {
        String s = said == null ? "" : said.toLowerCase(Locale.ROOT);
        String[][] by = {{"story|status|reel|tiktok|vertical", "Story and WhatsApp Status"}, {"banner|website|web|cover|header", "Website banner"},
                {"thumbnail|youtube", "YouTube thumbnail"}, {"flyer|a4|print|handbill", "A4 flyer (150 dpi)"}, {"square", "Square post"}};
        for (String[] b : by) {
            if (java.util.regex.Pattern.compile("\\b(" + b[0] + ")").matcher(s).find()) {
                for (Object[] z : AdPoster.SIZES) {
                    if (z[0].equals(b[1])) {
                        return z;
                    }
                }
            }
        }
        return AdPoster.SIZES[0];
    }

    /** The plan as the poster's direction: style, trade, colours, call to act and benefits. */
    public static void direct(Plan p, AdPoster.Art art) {
        art.style = p.style;
        art.trade = p.trade;
        art.colors.addAll(p.colors);
        art.cta = p.cta;
        art.benefits.addAll(p.benefits);
    }

    /** The poster block the model wrote for a post (style, call to act), kept inside its design. */
    static Map<String, Object> posterOf(String design) {
        try {
            return MiniJson.obj(MiniJson.obj(MiniJson.parse(design)).get("poster"));
        } catch (RuntimeException e) {
            return new java.util.LinkedHashMap<String, Object>();
        }
    }
}
