package ai.ibiko.marketing;

import java.util.List;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.CampaignPlanner;
import ai.ibiko.social.campaign.Product;

/**
 * Local search: the Google Business Profile listing's description, posts for it, and replies to its reviews. Google's
 * API for posting needs Google's approval, so the owner copies each one into their profile. Everything is made only
 * from what the owner typed; nothing is made up. Pure Java.
 */
public final class LocalSearch {
    /** Google's limits: a description of 750 characters, a post of 1,500. */
    public static final int DESCRIPTION = 750, POST = 1500;
    public static final String PROFILE = "https://business.google.com/";

    private LocalSearch() {
    }

    /** The listing's description: who the business is, what it sells and how to order. */
    public static String description(Brand b, List<Product> products) {
        StringBuilder s = new StringBuilder();
        String name = b == null ? "" : b.name.trim();
        String about = b == null ? "" : b.about.trim();
        if (!about.isEmpty()) {
            s.append(sentence(about));
        } else if (!name.isEmpty()) {
            s.append(name).append('.');
        }
        StringBuilder sells = new StringBuilder();
        int n = 0;
        for (Product p : products) {
            if (!p.soldOut() && !p.name.trim().isEmpty() && n < 6) {
                sells.append(n == 0 ? "" : ", ").append(p.name.trim());
                n++;
            }
        }
        if (n > 0) {
            s.append(s.length() > 0 ? " " : "").append("We sell ").append(sells).append('.');
        }
        if (b != null && !b.whatsapp.trim().isEmpty()) {
            s.append(" Order on WhatsApp: ").append(b.whatsapp.trim()).append('.');
        }
        return cut(s.toString().trim(), DESCRIPTION);
    }

    /** A "What's new" post for a product, with its price when given. */
    public static String post(Product p, Brand b) {
        StringBuilder s = new StringBuilder(p.name.trim());
        String price = ProductKit.price(p.price);
        if (!price.isEmpty()) {
            s.append(", now ").append(price);
        }
        s.append('.');
        String about = p.about == null ? "" : p.about.trim().replaceAll("\\s+", " ");
        if (!about.isEmpty()) {
            s.append(' ').append(sentence(about));
        }
        if (b != null && !b.whatsapp.trim().isEmpty()) {
            s.append(" Order on WhatsApp: ").append(b.whatsapp.trim()).append('.');
        } else {
            s.append(" Call or message us to order.");
        }
        return cut(s.toString(), POST);
    }

    /** The system prompt for a review reply. */
    static final String SYSTEM = "You reply to a customer's Google review for a small Nigerian business. Write 2 to 4 short"
            + " sentences in plain, warm English. Thank them by first name if given. For a low rating, apologise without"
            + " admitting anything the review doesn't say, and invite them to message the business to put it right. Never"
            + " promise refunds, discounts or anything else, and never make up facts. Reply with the text only.";

    /** A reply drafted by the brain, or the template reply when there's no brain or it fails. */
    public static String reply(int stars, String reviewer, String review, String business, CampaignPlanner.Brain brain) {
        if (brain != null) {
            String prompt = "Business: " + (business == null ? "" : business.trim()) + "\nStars: " + stars + " of 5\nReviewer: "
                    + (reviewer == null ? "" : reviewer.trim()) + "\nReview: " + (review == null ? "" : review.trim());
            try {
                String got = brain.ask(SYSTEM, prompt, 220);
                if (got != null && got.trim().length() > 20) {
                    return cut(got.trim().replaceAll("^\"|\"$", ""), POST);
                }
            } catch (RuntimeException ignored) {
                // fall back to the template
            }
        }
        return template(stars, reviewer, business);
    }

    /** The reply without a brain: thanks for 4 or 5 stars, an apology and an invitation to talk for 1 to 3. */
    public static String template(int stars, String reviewer, String business) {
        String first = reviewer == null || reviewer.trim().isEmpty() ? "" : " " + reviewer.trim().split("\\s+")[0];
        String from = business == null || business.trim().isEmpty() ? "us" : business.trim();
        if (stars >= 4) {
            return "Thank you" + first + "! We're glad you're happy with " + from + ". We look forward to seeing you again.";
        }
        return "Thank you for telling us" + (first.isEmpty() ? "" : "," + first) + ", and we're sorry it wasn't what you"
                + " expected. Please send us a message so we can hear more and put it right.";
    }

    /** What to check on the profile, in order. */
    public static String[] checklist() {
        return new String[] {
                "Claim or create your profile at business.google.com and verify it.",
                "Use your real business name, with nothing added.",
                "Paste the description below and add your phone or WhatsApp number.",
                "Set your opening hours, your area and at least 3 photos of real products.",
                "Post once a week and reply to every review, good or bad.",
        };
    }

    private static String sentence(String s) {
        s = s.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) {
            return s;
        }
        s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        return s.matches("(?s).*[.!?]$") ? s : s + ".";
    }

    /** Within {@code most} characters, at a word. */
    static String cut(String s, int most) {
        if (s.length() <= most) {
            return s;
        }
        int at = s.lastIndexOf(' ', most - 1);
        return (at > most / 2 ? s.substring(0, at) : s.substring(0, most - 1)).trim() + "…";
    }
}
