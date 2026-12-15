package ai.ibiko.marketing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.ibiko.brain.MiniJson;
import ai.ibiko.social.campaign.Product;

/**
 * A paid ad campaign prepared for the owner to approve: the objective, the audience, the budget split over the days,
 * and 2 ads (the angle that sold best in an experiment, and one to test against it), each with its own WhatsApp code so
 * enquiries and sales count for it. The first version opens Meta Ads Manager for the owner to launch; Ibiko never
 * spends. No reach or result is estimated here, because only the platform can give those. Pure Java.
 */
public final class PaidCampaign {
    /** The smallest daily budget Ibiko plans (Ads Manager shows the real minimum for the account). */
    public static final long MIN_DAILY = 1000;
    public static final int MOST_DAYS = 30;

    public enum Goal {
        MESSAGES("WhatsApp messages", "Engagement, with the conversion location set to WhatsApp"),
        SALES("Sales", "Sales, with the conversion location set to WhatsApp"),
        VISITS("Visits to your shop", "Awareness, reaching people near your shop");

        public final String shown, objective;

        Goal(String shown, String objective) {
            this.shown = shown;
            this.objective = objective;
        }
    }

    public enum Status {
        READY("Ready for you to launch"), LAUNCHED("Running"), ENDED("Ended");

        public final String shown;

        Status(String shown) {
            this.shown = shown;
        }
    }

    public static final class Ad {
        public String code = "", angle = "", text = "";
        public int share;
        public int enquiries, sales;
        public long revenue;
    }

    public String id = "", product = "", area = "", ages = "18-45", interests = "";
    public Goal goal = Goal.MESSAGES;
    public Status status = Status.READY;
    public long budget, daily, spent, at, launchedAt;
    public int days;
    public final List<Ad> ads = new ArrayList<Ad>();
    /** Something the owner should know before launching, or "". */
    public String warning = "";

    /**
     * Prepares a campaign for the product. {@code best} is the angle that won an experiment for it ("" when none), so
     * it gets 70% of the budget and another angle is tested with 30%.
     */
    public static PaidCampaign of(Product p, String whatsapp, String area, String audience, long budget, int days, Goal goal,
            String best, long now, long seed) {
        PaidCampaign a = new PaidCampaign();
        a.id = "ad" + Long.toString(now, 36);
        a.product = p.name.trim();
        a.goal = goal;
        a.at = now;
        a.area = area == null || area.trim().isEmpty() ? "Your city, within 15 km" : area.trim();
        a.ages = ages(audience);
        a.interests = interests(p);
        a.budget = Math.max(0, budget);
        int d = Math.max(1, Math.min(MOST_DAYS, days));
        if (a.budget / d < MIN_DAILY) {
            d = (int) Math.max(1, a.budget / MIN_DAILY);
        }
        a.days = d;
        a.daily = a.budget / d;
        if (a.budget < MIN_DAILY) {
            a.warning = "This budget is under " + naira(MIN_DAILY) + " for a day. Ads Manager may not accept it.";
        } else if (d < Math.max(1, Math.min(MOST_DAYS, days))) {
            a.warning = "Shortened to " + d + (d == 1 ? " day" : " days") + " so each day has at least " + naira(MIN_DAILY) + ".";
        }
        Experiment e = Experiment.of(p, whatsapp, now, seed);
        Experiment.Version first = e.versions.get(0), second = e.versions.get(2);
        for (Experiment.Version v : e.versions) {
            if (!best.isEmpty() && v.angle.equalsIgnoreCase(best)) {
                second = first == v ? e.versions.get(1) : first;
                first = v;
            }
        }
        a.ads.add(ad(first, 70));
        a.ads.add(ad(second, 30));
        return a;
    }

    private static Ad ad(Experiment.Version v, int share) {
        Ad ad = new Ad();
        ad.code = v.code;
        ad.angle = v.angle;
        ad.text = v.text;
        ad.share = share;
        return ad;
    }

    /** The age range named in the brand's audience ("women 25-40"), or 18-45. */
    static String ages(String audience) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{2})\\s*(?:-|–|to)\\s*(\\d{2})")
                .matcher(audience == null ? "" : audience);
        if (m.find()) {
            int lo = Integer.parseInt(m.group(1)), hi = Integer.parseInt(m.group(2));
            if (lo >= 18 && hi > lo && hi <= 65) {
                return lo + "-" + hi;
            }
        }
        return "18-45";
    }

    /** Interests to search for in Ads Manager: the product's own words, without filler. */
    static String interests(Product p) {
        String words = (p.name + " " + (p.about == null ? "" : p.about)).toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", " ");
        List<String> out = new ArrayList<String>();
        for (String w : words.split("\\s+")) {
            if (w.length() > 3 && !STOP.contains(" " + w + " ") && !out.contains(w) && out.size() < 4) {
                out.add(w);
            }
        }
        return String.join(", ", out);
    }

    private static final String STOP = " with that this from your have will made very good best quality price only also each"
            + " they them their there these more most just like into over under about what when where which ";

    /** The plan in words, for approval. */
    public String summary() {
        StringBuilder s = new StringBuilder();
        s.append("Goal: ").append(goal.shown).append('\n');
        s.append("Objective in Ads Manager: ").append(goal.objective).append('\n');
        s.append("Audience: ").append(area).append(", ages ").append(ages);
        if (!interests.isEmpty()) {
            s.append(", interested in ").append(interests);
        }
        s.append('\n').append("Budget: ").append(naira(budget)).append(" over ").append(days).append(days == 1 ? " day" : " days")
                .append(" (").append(naira(daily)).append(" a day)");
        for (Ad ad : ads) {
            s.append('\n').append(ad.angle).append(" ad: ").append(ad.share).append("% (").append(naira(budget * ad.share / 100))
                    .append("), ref ").append(ad.code);
        }
        s.append("\nResults: ads don't come with estimates here; Ads Manager shows its own before you pay.");
        return s.toString();
    }

    /** The steps in Ads Manager, in order. */
    public List<String> steps() {
        List<String> s = new ArrayList<String>();
        s.add("Create a campaign and choose the objective: " + goal.objective + ".");
        s.add("Set the budget to " + naira(daily) + " a day for " + days + (days == 1 ? " day." : " days."));
        s.add("Audience: " + area + ", ages " + ages + (interests.isEmpty() ? "." : "; add interests like " + interests + "."));
        s.add("Make one ad for each version below with the product photo, pasting its words (they carry the ref code).");
        s.add("Check the total Ads Manager shows, then publish. Come back and tap \"I launched it\".");
        return s;
    }

    /** Counts each ad's enquiries, sales and revenue from the customers its code brought. */
    public void count(List<Customer> customers) {
        for (Ad ad : ads) {
            ad.enquiries = 0;
            ad.sales = 0;
            ad.revenue = 0;
            for (Customer c : customers) {
                if (("ref " + ad.code).equalsIgnoreCase(c.source)) {
                    ad.enquiries++;
                    if (c.stage.ordinal() >= Customer.Stage.PAID.ordinal()) {
                        ad.sales++;
                        ad.revenue += c.paid;
                    }
                }
            }
        }
    }

    /** Fewest enquiries before Autopilot compares the ads: under this it's not enough data yet. */
    public static final int ENOUGH = 10;
    /** The share a weak ad keeps after a shift, so it can still prove itself. */
    public static final int FLOOR = 10;

    /**
     * Once running with enough enquiries: {best, weak} when one ad has sales and another has none and still holds more
     * than the floor share; null otherwise. Call {@link #count} first.
     */
    public Ad[] shiftable() {
        if (status != Status.LAUNCHED || ads.size() < 2) {
            return null;
        }
        int enq = 0;
        Ad best = null, weak = null;
        for (Ad ad : ads) {
            enq += ad.enquiries;
            if (best == null || ad.sales > best.sales || ad.sales == best.sales && ad.enquiries > best.enquiries) {
                best = ad;
            }
        }
        for (Ad ad : ads) {
            if (ad != best && ad.sales == 0 && ad.share > FLOOR && (weak == null || ad.share > weak.share)) {
                weak = ad;
            }
        }
        return enq < ENOUGH || best.sales == 0 || weak == null ? null : new Ad[]{best, weak};
    }

    /** Moves the weak ad's money above the floor to the best ad; the total budget stays the same. Returns the points moved. */
    public static int shift(Ad best, Ad weak) {
        int moved = Math.max(0, weak.share - FLOOR);
        weak.share -= moved;
        best.share += moved;
        return moved;
    }

    /** The results line once launched: enquiries, sales and the cost of each customer. */
    public String results() {
        int enq = 0, sales = 0;
        long revenue = 0;
        for (Ad ad : ads) {
            enq += ad.enquiries;
            sales += ad.sales;
            revenue += ad.revenue;
        }
        String s = enq + (enq == 1 ? " enquiry, " : " enquiries, ") + sales + (sales == 1 ? " sale" : " sales");
        if (revenue > 0) {
            s += " (" + naira(revenue) + ")";
        }
        if (spent > 0) {
            s += " for " + naira(spent) + " spent";
            if (sales > 0) {
                s += ": " + naira(spent / sales) + " a customer";
            }
        }
        return s + ".";
    }

    public static String naira(long n) {
        return "₦" + String.format(Locale.ROOT, "%,d", n);
    }

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id);
        m.put("product", product);
        m.put("area", area);
        m.put("ages", ages);
        m.put("interests", interests);
        m.put("goal", goal.name());
        m.put("status", status.name());
        m.put("budget", (double) budget);
        m.put("daily", (double) daily);
        m.put("spent", (double) spent);
        m.put("at", (double) at);
        m.put("launchedAt", (double) launchedAt);
        m.put("days", (double) days);
        m.put("warning", warning);
        List<Object> list = new ArrayList<Object>();
        for (Ad ad : ads) {
            Map<String, Object> o = new LinkedHashMap<String, Object>();
            o.put("code", ad.code);
            o.put("angle", ad.angle);
            o.put("text", ad.text);
            o.put("share", (double) ad.share);
            list.add(o);
        }
        m.put("ads", list);
        return m;
    }

    static PaidCampaign fromJson(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        PaidCampaign a = new PaidCampaign();
        a.id = MiniJson.str(m.get("id"), "");
        a.product = MiniJson.str(m.get("product"), "");
        a.area = MiniJson.str(m.get("area"), "");
        a.ages = MiniJson.str(m.get("ages"), "18-45");
        a.interests = MiniJson.str(m.get("interests"), "");
        try {
            a.goal = Goal.valueOf(MiniJson.str(m.get("goal"), "MESSAGES"));
            a.status = Status.valueOf(MiniJson.str(m.get("status"), "READY"));
        } catch (IllegalArgumentException ignored) {
            // keep the defaults
        }
        a.budget = (long) MiniJson.num(m.get("budget"), 0);
        a.daily = (long) MiniJson.num(m.get("daily"), 0);
        a.spent = (long) MiniJson.num(m.get("spent"), 0);
        a.at = (long) MiniJson.num(m.get("at"), 0);
        a.launchedAt = (long) MiniJson.num(m.get("launchedAt"), 0);
        a.days = (int) MiniJson.num(m.get("days"), 1);
        a.warning = MiniJson.str(m.get("warning"), "");
        for (Object x : MiniJson.list(m.get("ads"))) {
            Map<String, Object> am = MiniJson.obj(x);
            Ad ad = new Ad();
            ad.code = MiniJson.str(am.get("code"), "");
            ad.angle = MiniJson.str(am.get("angle"), "");
            ad.text = MiniJson.str(am.get("text"), "");
            ad.share = (int) MiniJson.num(am.get("share"), 0);
            a.ads.add(ad);
        }
        return a;
    }

    /** The saved campaigns (files/agent/paid_campaigns.json), newest last. */
    public static List<PaidCampaign> load(File file) {
        List<PaidCampaign> out = new ArrayList<PaidCampaign>();
        try {
            if (file.isFile()) {
                for (Object o : MiniJson.list(ai.ibiko.brain.JsonCache.parse(file))) {
                    out.add(fromJson(o));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // an unreadable file starts empty
        }
        return out;
    }

    public static void save(File file, List<PaidCampaign> all) throws IOException {
        List<Object> out = new ArrayList<Object>();
        for (int i = Math.max(0, all.size() - 50); i < all.size(); i++) {
            out.add(all.get(i).json());
        }
        File dir = file.getParentFile();
        if (dir != null) {
            dir.mkdirs();
        }
        File tmp = new File(file.getPath() + ".tmp");
        Files.write(tmp.toPath(), MiniJson.write(out).getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    public static File file(android.content.Context c) {
        return new File(c.getFilesDir(), "agent/paid_campaigns.json");
    }

    /** The angle that won this product's latest decided experiment, or "". */
    public static String best(String product, List<Experiment> experiments, List<Customer> customers) {
        for (int i = experiments.size() - 1; i >= 0; i--) {
            Experiment e = experiments.get(i);
            if (e.product.equalsIgnoreCase(product.trim())) {
                e.count(customers);
                Experiment.Version w = e.winner();
                if (w != null) {
                    return w.angle;
                }
            }
        }
        return "";
    }
}
