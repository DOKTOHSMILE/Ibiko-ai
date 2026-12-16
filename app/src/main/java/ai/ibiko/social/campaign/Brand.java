package ai.ibiko.social.campaign;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ai.ibiko.brain.MiniJson;

/**
 * One business Ibiko markets for, remembered: who it is, how it talks, the facts it may state (prices, offers,
 * delivery) and what it must never say. Every campaign made for it carries a copy in its brief, so the posts, replies,
 * the sales assistant and the ad plans all speak with one voice and never invent a price. A phone can hold several
 * businesses; each campaign belongs to one, and learns only from that business's earlier campaigns.
 */
public final class Brand {
    /** What the competitors were last seen posting, and how to stand apart (from a competitor check); "" when never checked. */
    public String watch = "";
    /** When the competitors were last checked (0: never). */
    public long watchedAt;
    /** A client's business the owner runs for a fee: its customers, deals and sales are kept apart from the owner's. */
    public boolean client;
    /** What the client pays the owner each month, in naira (0 when not set). */
    public long fee;
    public String id = "", name = "", about = "", audience = "", voice = "", facts = "", avoid = "", competitors = "",
            colours = "", link = "", whatsapp = "";

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id);
        m.put("name", name);
        m.put("about", about);
        m.put("audience", audience);
        m.put("voice", voice);
        m.put("facts", facts);
        m.put("avoid", avoid);
        m.put("competitors", competitors);
        m.put("watch", watch);
        m.put("watchedAt", (double) watchedAt);
        m.put("colours", colours);
        m.put("link", link);
        m.put("whatsapp", whatsapp);
        m.put("client", client);
        m.put("fee", (double) fee);
        return m;
    }

    static Brand of(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        Brand b = new Brand();
        b.id = MiniJson.str(m.get("id"), "");
        b.name = MiniJson.str(m.get("name"), "");
        b.about = MiniJson.str(m.get("about"), "");
        b.audience = MiniJson.str(m.get("audience"), "");
        b.voice = MiniJson.str(m.get("voice"), "").replaceAll("(?i)\\bpidgin\\b[.;,]?\\s*", "").trim(); // posts are in standard English
        b.facts = MiniJson.str(m.get("facts"), "");
        b.avoid = MiniJson.str(m.get("avoid"), "");
        b.competitors = MiniJson.str(m.get("competitors"), "");
        b.watch = MiniJson.str(m.get("watch"), "");
        b.watchedAt = (long) MiniJson.num(m.get("watchedAt"), 0);
        b.colours = MiniJson.str(m.get("colours"), "");
        b.link = MiniJson.str(m.get("link"), "");
        b.whatsapp = MiniJson.str(m.get("whatsapp"), "");
        b.client = Boolean.TRUE.equals(m.get("client"));
        b.fee = (long) MiniJson.num(m.get("fee"), 0);
        return b;
    }

    /** The business line a brief shows: its name, then what it does. */
    public String business() {
        if (about.isEmpty()) {
            return name;
        }
        return name.isEmpty() || about.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT)) ? about
                : name + ", " + about;
    }

    /** Copies this business into a campaign's brief: the brief keeps it as it was when the campaign was made. */
    public void into(Campaign.Brief b) {
        b.brandId = id;
        b.business = business();
        if (b.audience.isEmpty()) {
            b.audience = audience;
        }
        if (b.tone.isEmpty()) {
            b.tone = voice;
        }
        if (b.link.isEmpty()) {
            b.link = link;
        }
        if (b.whatsapp.isEmpty()) {
            b.whatsapp = whatsapp;
        }
        b.facts = facts;
        b.avoid = avoid;
        b.competitors = competitors;
        b.market = watch;
        b.colours = colours;
    }

    // ---- prices: a post may state only a price the business gave ----

    /** An amount of money: a currency sign or code before or after the number ("₦5,000", "N5000", "$20", "5000 naira", "₦5k"). */
    private static final Pattern MONEY = Pattern.compile(
            "(?i)(?:(?:[₦$£€¥₹]|\\bN(?=\\d)|\\b(?:NGN|USD|GBP|EUR|KES|GHS|ZAR|INR)\\s?)\\s?(\\d[\\d,]*(?:\\.\\d+)?)\\s?([kKmM]\\b)?"
                    + "|(\\d[\\d,]*(?:\\.\\d+)?)\\s?([kKmM]\\b)?\\s?(?:naira|dollars?|pounds?|euros?|cedis?|shillings?|rand|rupees?)\\b)");

    /** The amounts written in {@code text}, as plain numbers ("₦5,000" and "5k naira" both give 5000). */
    static Set<Long> amounts(String text) {
        Set<Long> out = new LinkedHashSet<Long>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        Matcher m = MONEY.matcher(text);
        while (m.find()) {
            String n = m.group(1) != null ? m.group(1) : m.group(3);
            String mult = m.group(1) != null ? m.group(2) : m.group(4);
            Long v = value(n, mult);
            if (v != null) {
                out.add(v);
            }
        }
        return out;
    }

    private static Long value(String n, String mult) {
        if (n == null) {
            return null;
        }
        try {
            double d = Double.parseDouble(n.replace(",", ""));
            if (mult != null) {
                d *= mult.equalsIgnoreCase("k") ? 1_000 : 1_000_000;
            }
            return Math.round(d * 100); // in hundredths, so 4.99 and 499 differ
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Prices in a post that the business never gave (in its facts, the campaign's offer or its products), as they
     * were written. Empty when every price is a real one, or when the business gave no prices at all (nothing to check
     * against: the post is left alone).
     */
    public static List<String> madeUpPrices(String post, Campaign.Brief b) {
        List<String> out = new ArrayList<String>();
        StringBuilder known = new StringBuilder(b.facts).append('\n').append(b.offer);
        for (Product p : b.products) {
            known.append('\n').append(p.price).append(' ').append(p.line());
        }
        Set<Long> real = amounts(known.toString());
        if (real.isEmpty() || post == null) {
            return out;
        }
        Matcher m = MONEY.matcher(post);
        while (m.find()) {
            Long v = m.group(1) != null ? value(m.group(1), m.group(2)) : value(m.group(3), m.group(4));
            if (v != null && !real.contains(v)) {
                out.add(m.group().trim());
            }
        }
        return out;
    }

    // ---- the businesses on this phone ----

    /** The saved businesses, one file each. */
    public static final class Store {
        /** The file naming the business being worked on (not a business: it isn't .json). */
        static final String CURRENT = "current.txt";
        private final File dir;

        public Store(File dir) {
            this.dir = dir;
        }

        public synchronized List<Brand> all() {
            List<Brand> out = new ArrayList<Brand>();
            File[] fs = dir.listFiles((d, n) -> n.endsWith(".json"));
            if (fs == null) {
                return out;
            }
            for (File f : fs) {
                try {
                    Brand b = of(ai.ibiko.brain.JsonCache.parse(f));
                    if (!b.id.isEmpty()) {
                        out.add(b);
                    }
                } catch (IOException | RuntimeException e) {
                    // a damaged file is skipped
                }
            }
            out.sort((x, y) -> x.name.compareToIgnoreCase(y.name));
            return out;
        }

        /** The business being worked on: the one chosen with {@link #use}, or the first when none was chosen. */
        public synchronized Brand current() {
            List<Brand> all = all();
            if (all.isEmpty()) {
                return null;
            }
            String id = "";
            try {
                File f = new File(dir, CURRENT);
                if (f.isFile()) {
                    id = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8).trim();
                }
            } catch (IOException ignored) {
                // the first business
            }
            for (Brand b : all) {
                if (b.id.equals(id)) {
                    return b;
                }
            }
            return all.get(0);
        }

        /** Makes the business with this id the one being worked on. */
        public synchronized void use(String id) throws IOException {
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("Can't make " + dir);
            }
            ai.ibiko.learn.SafeFile.write(new File(dir, CURRENT), id == null ? "" : id);
        }

        public synchronized Brand get(String id) {
            for (Brand b : all()) {
                if (b.id.equals(id)) {
                    return b;
                }
            }
            return null;
        }

        /** Saves {@code b} (a new one gets an id). */
        public synchronized void put(Brand b) throws IOException {
            if (b.id.isEmpty()) {
                // unique even for two saved in the same millisecond (one would have replaced the other)
            String id;
            do {
                id = "b" + System.currentTimeMillis() + "-" + Integer.toHexString(java.util.concurrent.ThreadLocalRandom.current().nextInt(0x10000));
            } while (new File(dir, Catalog.safe(id) + ".json").exists());
            b.id = id;
            }
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("Can't make " + dir);
            }
            ai.ibiko.learn.SafeFile.write(new File(dir, Catalog.safe(b.id) + ".json"), MiniJson.write(b.json()));
        }

        public synchronized void remove(String id) {
            new File(dir, Catalog.safe(id) + ".json").delete();
        }
    }
}
