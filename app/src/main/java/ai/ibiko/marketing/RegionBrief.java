package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * What Ibiko knows about the owner's market: local habits, the season, the language. Each fact says whether it is
 * verified (the owner or a source confirmed it) or assumed (a general rule for Nigeria that the owner should check).
 * Plans never state an assumed fact as true in a post; they only use it to choose timing and wording.
 */
public final class RegionBrief {
    private RegionBrief() {
    }

    public static final String TOPIC = "region";

    /** The brief for this city at this time: the verified facts first, then the assumed ones. */
    public static List<MarketingMemory.Fact> of(String city, long now, List<MarketingMemory.Fact> known) {
        List<MarketingMemory.Fact> out = new ArrayList<MarketingMemory.Fact>();
        if (known != null) {
            for (MarketingMemory.Fact f : known) {
                if (TOPIC.equals(f.topic) || "market".equals(f.topic)) {
                    out.add(f);
                }
            }
        }
        String place = city == null || city.trim().isEmpty() ? "your area" : city.trim();
        add(out, "Most buyers pay by bank transfer or POS; many ask for pay on delivery from new sellers.");
        add(out, "Buyers ask on WhatsApp before they buy, and expect a reply within the hour.");
        add(out, "Posts in Nigerian English work; Pidgin lines suit casual products and young buyers.");
        String lower = place.toLowerCase(Locale.ROOT);
        if (lower.contains("lagos") || lower.contains("lekki") || lower.contains("ikeja") || lower.contains("abuja")) {
            add(out, "In " + place + ", same-day dispatch riders are common, and traffic makes evenings the best time to reach people on their phones.");
        } else {
            add(out, "In " + place + ", say plainly how delivery works and how long it takes; buyers outside the big cities worry about it.");
        }
        add(out, "Spending rises in the last week of the month, when salaries are paid.");
        String season = season(now);
        if (!season.isEmpty()) {
            add(out, season);
        }
        return out;
    }

    private static void add(List<MarketingMemory.Fact> out, String text) {
        for (MarketingMemory.Fact f : out) {
            if (f.text.equalsIgnoreCase(text)) {
                return;
            }
        }
        MarketingMemory.Fact f = new MarketingMemory.Fact();
        f.topic = TOPIC;
        f.text = text;
        f.source = "general rule for Nigeria";
        f.verified = false;
        out.add(f);
    }

    /** The season this date falls in, by Lagos time, or "" when there is none to plan around. */
    static String season(long now) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Africa/Lagos"), Locale.ROOT);
        c.setTimeInMillis(now);
        int month = c.get(Calendar.MONTH), day = c.get(Calendar.DAY_OF_MONTH);
        switch (month) {
            case Calendar.DECEMBER:
                return "December is the festive season: gifts, travel home, parties and owambe outfits sell.";
            case Calendar.JANUARY:
                return "January is slow after the festive spending; school fees are due, so value and payment plans sell.";
            case Calendar.FEBRUARY:
                return day <= 14 ? "Valentine's Day is on 14 February: gifts, food and outings sell in the days before."
                        : "";
            case Calendar.MARCH:
            case Calendar.APRIL:
                return "Easter falls in March or April: family meals, outfits and travel sell in the week before.";
            case Calendar.AUGUST:
            case Calendar.SEPTEMBER:
                return "Back to school is in September: uniforms, books, bags and snacks sell.";
            default:
                return "";
        }
    }

    /** The brief as plain text: what is verified, then what is assumed and should be checked. */
    public static String text(List<MarketingMemory.Fact> facts) {
        StringBuilder v = new StringBuilder(), a = new StringBuilder();
        for (MarketingMemory.Fact f : facts) {
            (f.verified ? v : a).append("\n- ").append(f.text);
        }
        StringBuilder out = new StringBuilder();
        if (v.length() > 0) {
            out.append("Verified:").append(v);
        }
        if (a.length() > 0) {
            out.append(out.length() > 0 ? "\n" : "").append("Assumed (please check):").append(a);
        }
        return out.toString();
    }
}
