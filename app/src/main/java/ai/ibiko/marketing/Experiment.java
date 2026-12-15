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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ai.ibiko.brain.MiniJson;
import ai.ibiko.social.campaign.Product;
import ai.ibiko.social.campaign.WhatsApp;

/**
 * An experiment: 3 versions of a post for one product (price-led, quality-led and problem-led), each with its own
 * tracking link. The link is a WhatsApp link whose first message carries the version's code ("ref A7K2"), so a
 * customer added in the Inbox counts for the version that brought them. Versions are judged on enquiries and sales,
 * not likes; small samples say "not enough data yet". Pure Java.
 */
public final class Experiment {
    public static final int ENOUGH = 10, EACH = 3;

    public static final class Version {
        public String code = "", angle = "", text = "";
        public int enquiries, sales;
        public long revenue;
    }

    public String id = "", product = "";
    public long at;
    public final List<Version> versions = new ArrayList<Version>();

    private static final Pattern REF = Pattern.compile("\\bref[:#\\s]+([A-Za-z0-9]{3,8})\\b", Pattern.CASE_INSENSITIVE);

    /** The tracking code in a customer's message ("… (ref A7K2)"), upper case; "" when none. */
    public static String ref(String message) {
        Matcher m = REF.matcher(message == null ? "" : message);
        return m.find() ? m.group(1).toUpperCase(Locale.ROOT) : "";
    }

    /** A version's tracking link: the business's WhatsApp with the first message written, carrying the code. */
    public static String link(String whatsapp, String product, String code) {
        return WhatsApp.link(whatsapp, "Hello, I'm interested in the " + product.trim() + " (ref " + code + ")");
    }

    /** A short code from a number (time or random), 4 letters and digits. */
    public static String code(long seed) {
        String s = Long.toString(Math.abs(seed) % (36L * 36 * 36 * 36), 36).toUpperCase(Locale.ROOT);
        while (s.length() < 4) {
            s = "0" + s;
        }
        return s;
    }

    /** A new experiment of 3 versions for the product; the codes come from {@code seed}. */
    public static Experiment of(Product p, String whatsapp, long now, long seed) {
        Experiment e = new Experiment();
        e.id = "x" + Long.toString(now, 36);
        e.product = p.name.trim();
        e.at = now;
        String price = ProductKit.price(p.price);
        String about = p.about == null ? "" : p.about.trim().replaceAll("\\s+", " ");
        int dot = about.indexOf(". ");
        String first = dot > 0 ? about.substring(0, dot + 1) : about;
        String[][] angles = {
                {"Price-led", e.product + (price.isEmpty() ? " at a fair price." : " for just " + price + ".") + " Order today."},
                {"Quality-led", (first.isEmpty() ? e.product + ": made to last." : e.product + ". " + first) + " See it for yourself."},
                {"Problem-led", "Still looking for a good " + e.product.toLowerCase(Locale.ROOT) + "? We have it ready"
                        + (price.isEmpty() ? "." : " at " + price + ".")},
        };
        for (int i = 0; i < angles.length; i++) {
            Version v = new Version();
            v.code = code(seed + i * 7919L);
            v.angle = angles[i][0];
            String link = link(whatsapp, e.product, v.code);
            v.text = angles[i][1] + (link == null ? "\nSend us a message with ref " + v.code + "." : "\nOrder on WhatsApp: " + link);
            e.versions.add(v);
        }
        return e;
    }

    /** Counts each version's enquiries, sales and revenue from the customers its code brought. */
    public void count(List<Customer> customers) {
        for (Version v : versions) {
            v.enquiries = 0;
            v.sales = 0;
            v.revenue = 0;
            for (Customer c : customers) {
                if (("ref " + v.code).equalsIgnoreCase(c.source)) {
                    v.enquiries++;
                    if (c.stage.ordinal() >= Customer.Stage.PAID.ordinal()) {
                        v.sales++;
                        v.revenue += c.paid;
                    }
                }
            }
        }
    }

    /** The winning version, or null while there isn't enough data or it is too close to call. */
    public Version winner() {
        int total = 0;
        for (Version v : versions) {
            total += v.enquiries;
            if (v.enquiries < EACH) {
                return null;
            }
        }
        if (total < ENOUGH || versions.size() < 2) {
            return null;
        }
        List<Version> s = new ArrayList<Version>(versions);
        s.sort((a, b) -> a.sales != b.sales ? b.sales - a.sales : b.enquiries - a.enquiries);
        Version best = s.get(0), next = s.get(1);
        if (best.sales > next.sales || best.sales == next.sales && best.enquiries * 2 >= next.enquiries * 3) {
            return best;
        }
        return null;
    }

    /** The verdict in words. */
    public String verdict() {
        int total = 0;
        for (Version v : versions) {
            total += v.enquiries;
        }
        Version w = winner();
        if (w != null) {
            return w.angle + " wins: " + w.enquiries + " enquiries, " + w.sales + " sales.";
        }
        boolean small = total < ENOUGH;
        for (Version v : versions) {
            small |= v.enquiries < EACH;
        }
        return small ? "Not enough data yet: " + total + " enquiries so far; about " + ENOUGH + " are needed, with "
                + EACH + " for each version." : "Too close to call. Keep it running.";
    }

    /** What to remember from a finished experiment, as a verified fact for the next plan. */
    public MarketingMemory.Fact lesson(long now) {
        Version w = winner();
        if (w == null) {
            return null;
        }
        MarketingMemory.Fact f = new MarketingMemory.Fact();
        f.topic = "experiment";
        f.text = "For " + product + ", the " + w.angle.toLowerCase(Locale.ROOT) + " message worked best (" + w.enquiries
                + " enquiries, " + w.sales + " sales).";
        f.source = "experiment " + id;
        f.verified = true;
        f.at = now;
        return f;
    }

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id);
        m.put("product", product);
        m.put("at", at);
        List<Object> vs = new ArrayList<Object>();
        for (Version v : versions) {
            Map<String, Object> o = new LinkedHashMap<String, Object>();
            o.put("code", v.code);
            o.put("angle", v.angle);
            o.put("text", v.text);
            vs.add(o);
        }
        m.put("versions", vs);
        return m;
    }

    static Experiment fromJson(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        Experiment e = new Experiment();
        e.id = MiniJson.str(m.get("id"), "");
        e.product = MiniJson.str(m.get("product"), "");
        e.at = (long) MiniJson.num(m.get("at"), 0);
        for (Object x : MiniJson.list(m.get("versions"))) {
            Map<String, Object> vm = MiniJson.obj(x);
            Version v = new Version();
            v.code = MiniJson.str(vm.get("code"), "");
            v.angle = MiniJson.str(vm.get("angle"), "");
            v.text = MiniJson.str(vm.get("text"), "");
            e.versions.add(v);
        }
        return e;
    }

    /** The saved experiments (files/agent/experiments.json), newest last. */
    public static List<Experiment> load(File file) {
        List<Experiment> out = new ArrayList<Experiment>();
        try {
            if (file.isFile()) {
                for (Object o : MiniJson.list(MiniJson.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)))) {
                    out.add(fromJson(o));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // an unreadable file starts empty
        }
        return out;
    }

    public static void save(File file, List<Experiment> all) throws IOException {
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
        return new File(c.getFilesDir(), "agent/experiments.json");
    }
}
