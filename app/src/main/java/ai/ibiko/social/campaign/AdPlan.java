package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.ibiko.brain.MiniJson;

/**
 * A campaign as paid ads on several networks at once: for each network, its ad written to that network's own limits
 * (headlines, main text, description, call to action), an audience to target, and its share of a total budget. Ibiko
 * prepares; the money is spent only where the person pays, in each network's own Ads Manager (opened from here), until
 * an official ads connection is set up. Pure Java: the brain is passed in.
 */
public final class AdPlan {
    private AdPlan() {
    }

    /** A network ads can run on: its name, where its Ads Manager opens, and its text limits. */
    public enum Network {
        META("Facebook & Instagram", "https://adsmanager.facebook.com/adsmanager/manage/campaigns", 40, 125, 30, 3,
                "https://business.facebook.com/billing_hub/payment_settings"),
        GOOGLE("Google", "https://ads.google.com/aw/campaigns/new", 30, 90, 90, 2, "https://ads.google.com/aw/billing/summary"),
        TIKTOK("TikTok", "https://ads.tiktok.com/i18n/manage/campaign", 40, 100, 0, 1),
        LINKEDIN("LinkedIn", "https://www.linkedin.com/campaignmanager/", 70, 150, 100, 2),
        X("X", "https://ads.x.com/", 50, 280, 0, 1);

        public final String shown, manager;
        /** Where the owner adds a payment method and pays (the Ads Manager itself where there is no separate page). */
        public final String billing;
        /** Most characters for a headline, the main text, the description; how much of the budget it weighs by default. */
        public final int headline, text, description, weight;

        Network(String shown, String manager, int headline, int text, int description, int weight) {
            this(shown, manager, headline, text, description, weight, manager);
        }

        Network(String shown, String manager, int headline, int text, int description, int weight, String billing) {
            this.billing = billing;
            this.shown = shown;
            this.manager = manager;
            this.headline = headline;
            this.text = text;
            this.description = description;
            this.weight = weight;
        }
    }

    /** One network's ad. */
    public static final class Ad {
        public final Network network;
        public final List<String> headlines = new ArrayList<String>();
        public String text = "", description = "", action = "", audience = "";
        /** Its share of the budget, in the budget's own unit. */
        public long budget;

        Ad(Network n) {
            network = n;
        }
    }

    static final String SYSTEM = "You write paid social and search ads for a small business, one ad for each network"
            + " named, honest and specific (no made-up prices, discounts, reviews or claims), each within that network's"
            + " character limits. Reply with one JSON object only.";

    /** The request for these networks. */
    static String prompt(Campaign.Brief b, List<Network> networks) {
        StringBuilder s = new StringBuilder(b.words()).append("\n\nWrite an ad for each network:\n");
        for (Network n : networks) {
            s.append("- ").append(n.name()).append(" (").append(n.shown).append("): headlines at most ").append(n.headline)
                    .append(" characters each").append(n == Network.GOOGLE ? " (give 5)" : " (give 2)").append(", main text at most ")
                    .append(n.text).append(n.description > 0 ? ", description at most " + n.description : "").append(" characters\n");
        }
        s.append("For each also the call to action (Shop now, Send message, Learn more, Order now, Contact us) and the audience")
                .append(" to target in one line (where, ages, interests or searches).\n")
                .append("JSON: {\"ads\":[{\"network\":\"META\",\"headlines\":[\"...\"],\"text\":\"...\",\"description\":\"...\",")
                .append("\"action\":\"...\",\"audience\":\"...\"}]}");
        return s.toString();
    }

    /** The ads read from the brain's answer, each cut to its network's limits; networks it left out are missing. */
    static List<Ad> read(String answer, List<Network> networks) {
        List<Ad> out = new ArrayList<Ad>();
        Map<String, Object> m = CampaignPlanner.json(answer);
        if (m == null) {
            return out;
        }
        for (Object o : MiniJson.list(m.get("ads"))) {
            Map<String, Object> a = MiniJson.obj(o);
            Network n;
            try {
                n = Network.valueOf(MiniJson.str(a.get("network"), "").trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (!networks.contains(n) || has(out, n)) {
                continue;
            }
            Ad ad = new Ad(n);
            for (String h : MiniJson.strings(a.get("headlines"))) {
                String t = h.replaceAll("\\s+", " ").trim();
                if (t.length() > n.headline) {
                    // one a little too long is cut at a word, not lost with the whole ad; one with no word break to cut at is left out
                    t = t.lastIndexOf(' ', n.headline - 2) > n.headline / 2 ? cut(t, n.headline) : "";
                }
                if (!t.isEmpty() && !ad.headlines.contains(t) && ad.headlines.size() < 15) {
                    ad.headlines.add(t);
                }
            }
            ad.text = cut(MiniJson.str(a.get("text"), ""), n.text);
            ad.description = n.description > 0 ? cut(MiniJson.str(a.get("description"), ""), n.description) : "";
            ad.action = cut(MiniJson.str(a.get("action"), "Learn more"), 30);
            ad.audience = cut(MiniJson.str(a.get("audience"), ""), 300);
            if (!ad.headlines.isEmpty() && !ad.text.isEmpty()) {
                out.add(ad);
            }
        }
        return out;
    }

    private static boolean has(List<Ad> ads, Network n) {
        for (Ad a : ads) {
            if (a.network == n) {
                return true;
            }
        }
        return false;
    }

    /** Within {@code most} characters, at a word, never mid-word. */
    static String cut(String s, int most) {
        String t = s == null ? "" : s.replaceAll("\\s+", " ").trim();
        if (t.length() <= most) {
            return t;
        }
        int at = t.lastIndexOf(' ', most - 1);
        return (at > most / 2 ? t.substring(0, at) : t.substring(0, most - 1)).trim() + "…";
    }

    /**
     * The total budget shared out: by what each network's organic posts drew ({@code drew}, name → responses) when
     * there is any, else by each network's default weight. Whole units; the rest goes to the first.
     */
    static void split(List<Ad> ads, long total, Map<Network, Integer> drew) {
        long sum = 0;
        Map<Ad, Long> w = new LinkedHashMap<Ad, Long>();
        for (Ad a : ads) {
            Integer d = drew == null ? null : drew.get(a.network);
            long weight = d != null && d > 0 ? d + 1 : a.network.weight;
            w.put(a, weight);
            sum += weight;
        }
        long given = 0;
        for (Ad a : ads) {
            // its share, worked out without overflowing a big budget
            a.budget = sum == 0 ? 0 : (total / sum) * w.get(a) + (total % sum) * w.get(a) / sum;
            given += a.budget;
        }
        if (!ads.isEmpty()) {
            ads.get(0).budget += total - given;
        }
    }

    /** The ads for these networks with the budget shared out; empty when the brain wrote none usable. */
    public static List<Ad> make(Campaign c, List<Network> networks, long total, Map<Network, Integer> drew, CampaignPlanner.Brain brain) {
        List<Ad> ads;
        try {
            ads = read(brain.ask(SYSTEM, prompt(c.brief, networks), 2400), networks);
        } catch (RuntimeException e) {
            ads = new ArrayList<Ad>();
        }
        split(ads, total, drew);
        return ads;
    }
}
