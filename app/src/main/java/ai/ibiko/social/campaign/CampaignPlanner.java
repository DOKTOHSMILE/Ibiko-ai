package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * The brain builds the whole campaign from a short brief, in two steps: first the outline (a name, the themes, the
 * searches for people who may need the offer, and a calendar of slots: day, time, account, theme, angle), then each
 * post (its words and a picture as HTML). Everything the brain writes is checked: only the accounts chosen, days and
 * times that exist, words within each network's length, a picture that is HTML with no script, and at most
 * {@link #MOST_POSTS} posts. Pure Java: the brain is passed in.
 */
public final class CampaignPlanner {
    /** The brain the planner asks: a system prompt, the request, and how long the answer may be. */
    public interface Brain {
        String ask(String system, String prompt, int tokens);
    }

    /** A chosen account, as the brain sees it. */
    public static final class Seat {
        public final String id, network, label;

        public Seat(String id, String network, String label) {
            this.id = id;
            this.network = network;
            this.label = label;
        }
    }

    /** What the planner is doing, for the screen ("Writing post 3 of 14"). */
    public interface Progress {
        void at(String what);

        /**
         * Posts are written into the campaign as they come back: {@code ready} of {@code total} so far, in time order,
         * so they can be read while the rest are still being written. Called on the planning thread.
         */
        default void ready(Campaign c, int ready, int total) {
        }
    }

    /** How long one call for a batch of posts may take before its posts are counted as not written. */
    static final long POST_WAIT_MINUTES = 8;

    public static final int MOST_POSTS = 120, MOST_DAYS = 90, MOST_PER_DAY = 10;
    /** A picture's HTML larger than this is dropped (the post goes out with words only). */
    static final int MOST_HTML = 48_000;

    private static final String OUTLINE_SYSTEM = "You are a social media campaign strategist for a small business. You plan"
            + " honest, useful campaigns that attract real customers: value first, a clear offer, a call to action, no"
            + " spam, no fake claims, no fake reviews, no engagement bait. " + Grounded.RULE
            + " Reply with one JSON object only, no prose.";

    private CampaignPlanner() {
    }

    /** The request for the outline. */
    static String outlinePrompt(Campaign.Brief brief, List<Seat> seats, int days, int perDay) {
        return outlinePrompt(brief, seats, days, perDay, -1, -1);
    }

    /** As above, and when {@code fromMin} and {@code toMin} are a real window, every post must fall inside it. */
    static String outlinePrompt(Campaign.Brief brief, List<Seat> seats, int days, int perDay, int fromMin, int toMin) {
        java.util.Set<String> nets = new java.util.LinkedHashSet<String>();
        for (Seat seat : seats) {
            nets.add(seat.network);
        }
        StringBuilder s = new StringBuilder();
        s.append(brief.words()).append("\n\nNetworks: ").append(String.join(", ", nets)).append(". The campaign runs ").append(days)
                .append(" days with ").append(perDay).append(" post(s) a day on each account (")
                .append(days * perDay * seats.size()).append(" posts). Plan its strategy as JSON (the calendar is made from it):\n")
                .append("{\"name\":\"short campaign name\",\"themes\":[{\"name\":\"a content theme\",\"angles\":[\"what one")
                .append(" post on it says, in one line\"]}],\"searches\":[\"3 to 8 short searches that find public posts by people who")
                .append(" need this offer\"],\"times\":{\"<network>\":[\"09:30\",\"19:00\"]}}\n")
                .append("3 to 6 themes about the product itself (what it is, where, its features, its price, how to buy or see it), each with ").append(Math.max(3, Math.min(8, days * perDay * seats.size() / 4 + 1)))
                .append(" different angles; for each network the 2 to 4 times of day its audience is most active. Short lines only.")
                .append(brief.lessons.isEmpty() ? "" : " Lean on what worked in earlier campaigns.");
        if (openWindow(fromMin, toMin)) {
            s.append(" Every post must fall between ").append(clock(fromMin)).append(" and ").append(clock(toMin))
                    .append(" local time. Do not suggest a time outside that window.");
        }
        return s.toString();
    }

    /** True when the two minutes are a same-day window of at least half an hour. */
    public static boolean openWindow(int fromMin, int toMin) {
        return fromMin >= 0 && toMin > fromMin && toMin <= 24 * 60 && toMin - fromMin >= 30;
    }

    private static String clock(int minute) {
        int h = Math.floorMod(minute, 24 * 60) / 60;
        int m = Math.floorMod(minute, 60);
        return (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
    }

    /** When a network's audience is usually about, if the brain gave no times for it. */
    static List<Integer> usualTimes(String network) {
        String[] t;
        switch (network == null ? "" : network) {
            case "x":
                t = new String[]{"08:30", "12:30", "18:00", "21:00"};
                break;
            case "instagram":
                t = new String[]{"11:00", "19:00", "21:00"};
                break;
            case "linkedin":
                t = new String[]{"08:00", "12:00", "17:30"};
                break;
            default:
                t = new String[]{"09:00", "13:00", "19:30"};
        }
        List<Integer> out = new ArrayList<Integer>();
        for (String x : t) {
            out.add(minute(x));
        }
        return out;
    }

    /**
     * The calendar, made from the strategy: each account its posts a day at its network's active times (spread over the
     * day and shifted a little day to day), the themes taken in turn, each theme's angles in turn, and the products
     * spread across about two posts in three.
     */
    static void schedule(Outline o, List<Seat> seats, int days, int perDay, int products) {
        schedule(o, seats, days, perDay, products, -1, -1);
    }

    /**
     * As above. When {@code fromMin} and {@code toMin} are a window, every slot is placed inside it: the network's
     * active times that fall in the window are used, and when there aren't enough the posts are spread across the window.
     */
    static void schedule(Outline o, List<Seat> seats, int days, int perDay, int products, int fromMin, int toMin) {
        if (o.themes.isEmpty()) {
            return;
        }
        boolean window = openWindow(fromMin, toMin);
        int pd = Math.max(1, perDay);
        int n = 0;
        java.util.Map<String, Integer> angleAt = new java.util.HashMap<String, Integer>();
        // one post per time slot, shared by every account: the same theme, angle and product at the same time on
        // each network (the words are then shared where they fit), never a different post on each network at once
        Seat lead = seats.isEmpty() ? null : seats.get(0);
        int g = 0;
        for (int day = 1; day <= days && lead != null; day++) {
            List<Integer> times = o.times.containsKey(lead.network) ? new ArrayList<Integer>(o.times.get(lead.network))
                    : usualTimes(lead.network);
            if (window) {
                times = within(times, fromMin, toMin, pd);
            }
            for (int k = 0; k < perDay; k++) {
                if (o.slots.size() + seats.size() > MOST_POSTS) {
                    return;
                }
                int base = pd <= times.size() ? times.get((k * times.size() / pd + day) % times.size())
                        : window ? fromMin + k * (toMin - fromMin) / pd
                        : 8 * 60 + k * (14 * 60 / pd); // more posts than active times: spread 08:00 to 22:00
                int minute = base + ((day * 7) % 21) - 10;
                // a window the owner set is a hard bound: jitter that would leave it is dropped, not piled on the edge
                if (window && (minute < fromMin || minute > toMin)) {
                    minute = base;
                }
                minute = window ? Math.max(fromMin, Math.min(toMin, minute)) : Math.max(0, Math.min(23 * 60 + 50, minute));
                String theme = o.themes.get(n % o.themes.size());
                List<String> angles = o.angles.containsKey(theme) ? o.angles.get(theme) : new ArrayList<String>();
                int at = angleAt.getOrDefault(theme, 0);
                angleAt.put(theme, at + 1);
                String angle = angles.isEmpty() ? "a post on " + theme : angles.get(at % angles.size());
                angle = at >= Math.max(1, angles.size()) ? angle + " (a fresh take, unlike earlier posts on it)" : angle;
                int product = products > 0 && n % 3 != 2 ? (n - n / 3) % products : -1;
                for (Seat seat : seats) {
                    Slot slot = new Slot();
                    slot.day = day;
                    slot.minute = minute;
                    slot.account = seat.id;
                    slot.theme = theme;
                    slot.angle = angle;
                    slot.product = product;
                    slot.group = g;
                    o.slots.add(slot);
                }
                g++;
                n++;
            }
        }
        o.slots.sort((x, y) -> x.day != y.day ? Integer.compare(x.day, y.day) : Integer.compare(x.minute, y.minute));
    }

    /** Times inside the window, or a spread across it when the network's usual times don't cover the posts asked for. */
    private static List<Integer> within(List<Integer> times, int from, int to, int perDay) {
        List<Integer> inside = new ArrayList<Integer>();
        if (times != null) {
            for (int t : times) {
                if (t >= from && t <= to && !inside.contains(t)) {
                    inside.add(t);
                }
            }
        }
        if (inside.size() >= Math.max(1, perDay)) {
            return inside;
        }
        List<Integer> spread = new ArrayList<Integer>();
        int span = to - from;
        int n = Math.max(1, perDay);
        for (int k = 0; k < n; k++) {
            spread.add(from + (n <= 1 ? span / 2 : k * span / n));
        }
        return spread;
    }

    /** Posts written in one call: small, so the first ones are back sooner and the calls run side by side. */
    static final int BATCH = 6;
    /** Calls at once on an API (the phone's own model takes one at a time). */
    public static final int WORKERS = 8;

    private static final String POSTS_SYSTEM = "You are a top social media copywriter for a small business. Every post"
            + " stops the scroll: a first line that hooks with the product itself (what it is, where, its price or its"
            + " best feature from the brief, or a question to someone who needs it), then short lines with air between"
            + " them and one clear call to action. Vary the format across posts: the offer with its price, its features"
            + " one by one, where it is and how to see it, a question to a buyer who needs it, how to buy step by step."
            + " " + Grounded.RULE + " Sound like a person, warm and confident, never"
            + " corporate filler (no \"in today's fast-paced world\", no \"unlock\", no \"elevate\"). Fit the network:"
            + " X short and punchy (under 260 characters, at most one emoji, one or two hashtags); Facebook"
            + " conversational, 50 to 120 words, 1 to 3 fitting emojis, ends with a question or the call to action;"
            + " Instagram a caption of 60 to 130 words with emojis as bullets, the call to action, then 5 to 8 hashtags"
            + " on their own line; LinkedIn professional storytelling, 100 to 180 words, short paragraphs, an insight,"
            + " at most 2 emojis, 3 hashtags. Honest: no made-up facts, prices, numbers or reviews."
            + " Reply with one JSON object only, no prose.";

    private static final String TEMPLATE_SYSTEM = "You design one picture template for a campaign theme, as a single"
            + " self-contained HTML document. Reply with the HTML only.";

    /** How a post is written on each network: one idea, in the form that network's people read. */
    static String format(String network) {
        switch (network == null ? "" : network.toLowerCase(java.util.Locale.ROOT)) {
            case "x":
                return "one punchy tweet, the hook first, 1-2 hashtags at most";
            case "instagram":
                return "a caption: a strong first line, short lines with breaks, the call to action, then 5-10 fitting hashtags at the end";
            case "whatsapp":
                return "a WhatsApp Status caption: one or two short lines and the link, no hashtags; the picture does the talking";
            case "telegram":
                return "2-3 short lines and the link, no hashtags";
            case "linkedin":
                return "professional and insight-led: a lesson or result first, short paragraphs, 3-5 hashtags at the end";
            case "tiktok":
                return "a TikTok caption over a short video: a hook in the first line, 1-2 short lines, 3-5 hashtags";
            case "threads":
                return "a Threads post: conversational, 1-3 short lines, a question to start a reply, at most 1 hashtag";
            case "reddit":
                return "helpful and plain, like a member of the community, no hashtags and no hard selling";
            default:
                return "a short story in 2-4 short paragraphs, ending with a question to the reader, 1-3 hashtags";
        }
    }

    /**
     * The language line for a tone that names one: Nigerian English (naira prices, local
     * phrasing); "" otherwise. Prices always stay exactly as the brief gives them.
     */
    static String language(String tone) {
        return PlainEnglish.RULE; // standard English for every business, whatever the tone says
    }

    /** The request for a batch of posts: each slot's network, theme and angle, numbered. */
    static String postsPrompt(Campaign.Brief brief, List<String[]> slots) {
        StringBuilder s = new StringBuilder(brief.words()).append("\n\nWrite these posts (number, network, theme, angle):\n");
        for (int i = 0; i < slots.size(); i++) {
            String[] sl = slots.get(i);
            s.append(i + 1).append(". ").append(sl[0]).append(" (at most ").append(maxChars(sl[0])).append(" characters; ")
                    .append(format(sl[0])).append(")").append(" | ").append(sl[1]).append(" | ").append(sl[2]).append('\n');
        }
        s.append("\nEach post in the brief's tone and in the style given for it, written for its network, with a clear call to action")
                .append(brief.link.isEmpty() ? "" : " and the link")
                .append(brief.chat().isEmpty() ? "" : "; where it fits, invite people to chat on WhatsApp with the WhatsApp chat link exactly as given")
                .append("; no two alike in opening or format.")
                .append(language(brief.tone))
                .append(" For each also a picture headline (3 to 6 punchy words, no business name) that sells the product: its name,"
                        + " size, place, price or a feature from the brief; and a short line under it (at most 9 words) with another"
                        + " fact from the brief, not a repeat. No invented selling points.\n")
                // no design written out per post: the formula designs each picture fresh (no two alike), so the
                // model writes only words, and a batch comes back in a fraction of the time
                .append("Optionally a \"mood\" (dark or light) for its picture.\n")
                .append(AdDirector.POST_HOW).append("\n")
                .append("JSON: {\"posts\":[{\"n\":1,\"text\":\"the post\",\"headline\":\"...\",\"line\":\"...\"}]}");
        return s.toString();
    }

    /** The picture's design from a post: its "design" object if the model wrote one, else just its "mood", if any. */
    static String designOf(java.util.Map<String, Object> post) {
        Object d = post.get("design");
        if (d == null && post.get("mood") != null) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
            m.put("mood", post.get("mood"));
            d = m;
        }
        String json = DesignGen.Spec.of(d).json();
        Object poster = post.get("poster");
        if (poster instanceof java.util.Map) { // the model's direction for the post's poster, kept with its design
            java.util.Map<String, Object> m = MiniJson.obj(MiniJson.parse(json));
            m.put("poster", poster);
            json = MiniJson.write(m);
        }
        return json;
    }

    /** The request for one theme's picture template. */
    static String templatePrompt(Campaign.Brief brief, String theme) {
        String what = "the whole campaign".equals(theme) ? "the whole campaign (every post's picture uses it)"
                : "the theme \u201c" + theme + "\u201d";
        return brief.words() + "\n\nDesign the picture template for " + what + ": one HTML document,"
                + " 1080 by 1080 pixels, its own <style> only (no script, no outside images; Google Fonts may be linked)."
                + " Bold and readable, on-brand colours. Put these placeholders where the words go, exactly as written:"
                + " {{HEADLINE}} (large), {{LINE}} (smaller, under it) and {{BRAND}} (the business name, small)."
                + (hasPhotos(brief) ? " Also show the product photo large and clear, as <img src=\"{{PHOTO}}\"> with"
                + " object-fit:cover in a fixed-size box; the words must stay readable beside or over it." : "");
    }

    /** A seat whose id starts with this is a network the person posts on from its app (Instagram, LinkedIn). */
    public static final String HANDOFF = "handoff:";

    static boolean hasPhotos(Campaign.Brief b) {
        for (Product p : b.products) {
            if (!p.photo.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** The most characters a post may have on a network (X's limit; the others kept readable). */
    static int maxChars(String network) {
        if ("x".equalsIgnoreCase(network)) {
            return 280;
        }
        if ("threads".equalsIgnoreCase(network)) {
            return 500;
        }
        if ("tiktok".equalsIgnoreCase(network)) {
            return 300; // a caption read over the video
        }
        return "whatsapp".equalsIgnoreCase(network) ? 600 : "telegram".equalsIgnoreCase(network) ? 1000 : 1200;
    }

    /** One slot of the outline, checked. */
    static final class Slot {
        int day;
        int minute;
        String account, theme, angle;
        /** The product it shows (index into the brief's products), or -1. */
        int product = -1;
        /** The time slot it belongs to: every account's post in one slot carries the same post. */
        int group = -1;
    }

    /** The outline as the brain wrote it, checked. */
    static final class Outline {
        String name = "";
        final List<String> themes = new ArrayList<String>(), searches = new ArrayList<String>();
        final List<Slot> slots = new ArrayList<Slot>();
        /** Each theme's angles, and each network's active times (minutes past midnight), from the strategy. */
        final Map<String, List<String>> angles = new java.util.HashMap<String, List<String>>();
        final Map<String, List<Integer>> times = new java.util.HashMap<String, List<Integer>>();
    }

    /** The first JSON object in a reply (the brain may wrap it in a code block or a sentence), or null. */
    static Map<String, Object> json(String reply) {
        if (reply == null) {
            return null;
        }
        String r = reply.replaceAll("(?s)<think>.*?(</think>|$)", "");
        int a = r.indexOf('{'), b = r.lastIndexOf('}');
        if (a < 0 || b <= a) {
            return null;
        }
        try {
            Object o = MiniJson.parse(r.substring(a, b + 1));
            return o instanceof Map ? MiniJson.obj(o) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The outline, keeping only what checks out. Null when the reply holds no usable slot. */
    static Outline outline(String reply, List<Seat> seats, int days, int perDay) {
        return outline(reply, seats, days, perDay, 0);
    }

    /** As above, for a brief with {@code products} products (a slot may name one, P1 to Pn). */
    static Outline outline(String reply, List<Seat> seats, int days, int perDay, int products) {
        return outline(reply, seats, days, perDay, products, -1, -1);
    }

    /** As above, folding every slot into {@code fromMin}–{@code toMin} when that is a real posting window. */
    static Outline outline(String reply, List<Seat> seats, int days, int perDay, int products, int fromMin, int toMin) {
        Map<String, Object> m = json(reply);
        if (m == null) {
            return null;
        }
        java.util.Set<String> ids = new java.util.HashSet<String>();
        for (Seat s : seats) {
            ids.add(s.id);
        }
        Outline o = new Outline();
        o.name = clip(MiniJson.str(m.get("name"), ""), 60);
        for (Object x : MiniJson.list(m.get("themes"))) {
            String t = x instanceof String ? (String) x : MiniJson.str(MiniJson.obj(x).get("name"), "");
            t = clip(t.trim(), 80);
            if (t.isEmpty() || o.themes.size() >= 8 || o.themes.contains(t)) {
                continue;
            }
            o.themes.add(t);
            if (!(x instanceof String)) {
                List<String> as = new ArrayList<String>();
                for (String a : MiniJson.strings(MiniJson.obj(x).get("angles"))) {
                    if (!a.trim().isEmpty() && as.size() < 12) {
                        as.add(clip(a.trim(), 200));
                    }
                }
                o.angles.put(t, as);
            }
        }
        for (Map.Entry<String, Object> e : MiniJson.obj(m.get("times")).entrySet()) {
            List<Integer> ts = new ArrayList<Integer>();
            for (String t : MiniJson.strings(e.getValue())) {
                int mm = minute(t);
                if (mm >= 0 && ts.size() < 6 && !ts.contains(mm)) {
                    ts.add(mm);
                }
            }
            if (!ts.isEmpty()) {
                o.times.put(e.getKey().trim().toLowerCase(Locale.ROOT), ts);
            }
        }
        for (String t : MiniJson.strings(m.get("searches"))) {
            if (!t.trim().isEmpty() && o.searches.size() < 10) {
                o.searches.add(clip(t.trim(), 100));
            }
        }
        java.util.Map<String, Integer> perAccountDay = new java.util.HashMap<String, Integer>();
        for (Object x : MiniJson.list(m.get("slots"))) {
            Map<String, Object> s = MiniJson.obj(x);
            Slot slot = new Slot();
            slot.day = (int) MiniJson.num(s.get("day"), -1);
            slot.minute = minute(MiniJson.str(s.get("time"), ""));
            slot.account = MiniJson.str(s.get("account"), "");
            slot.theme = clip(MiniJson.str(s.get("theme"), ""), 80);
            slot.angle = clip(MiniJson.str(s.get("angle"), ""), 200);
            java.util.regex.Matcher pm = java.util.regex.Pattern.compile("(?i)^\\s*p?(\\d{1,3})\\s*$")
                    .matcher(MiniJson.str(s.get("product"), String.valueOf((long) MiniJson.num(s.get("product"), 0))));
            slot.product = pm.matches() ? Integer.parseInt(pm.group(1)) - 1 : -1;
            if (slot.product >= products) {
                slot.product = -1; // a product that isn't in the brief
            }
            if (slot.day < 1 || slot.day > days || slot.minute < 0 || !ids.contains(slot.account) || slot.angle.isEmpty()) {
                continue; // a day past the end, a time that doesn't exist, an account not chosen
            }
            if (openWindow(fromMin, toMin)) {
                slot.minute = Math.max(fromMin, Math.min(toMin, slot.minute));
            }
            String key = slot.account + "@" + slot.day;
            int n = perAccountDay.getOrDefault(key, 0);
            if (n >= perDay) {
                continue; // no more than asked a day on one account
            }
            perAccountDay.put(key, n + 1);
            o.slots.add(slot);
            if (o.slots.size() >= MOST_POSTS) {
                break;
            }
        }
        if (o.slots.isEmpty() && !m.containsKey("slots")) {
            schedule(o, seats, days, perDay, products, fromMin, toMin); // the strategy only: the calendar is made here, not written out
        }
        return o.slots.isEmpty() ? null : o;
    }

    /** "09:30" as minutes past midnight, or -1. */
    static int minute(String hhmm) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*(\\d{1,2}):(\\d{2})\\s*$").matcher(hhmm == null ? "" : hhmm);
        if (!m.matches()) {
            return -1;
        }
        int h = Integer.parseInt(m.group(1)), min = Integer.parseInt(m.group(2));
        return h < 24 && min < 60 ? h * 60 + min : -1;
    }

    /** A batch's posts, checked: index in the batch to {text, headline, line}; a missing or empty post is left out. */
    static java.util.Map<Integer, String[]> posts(String reply, List<String[]> slots) {
        java.util.Map<Integer, String[]> out = new java.util.HashMap<Integer, String[]>();
        List<Object> found = postObjects(reply);
        for (int i = 0; i < found.size(); i++) {
            Map<String, Object> p = MiniJson.obj(found.get(i));
            // the post's number as a number or as words ("1"); none given: its place in the list
            Object nv = p.get("n");
            int n = nv instanceof Number ? ((Number) nv).intValue()
                    : nv instanceof String && ((String) nv).trim().matches("\\d{1,3}") ? Integer.parseInt(((String) nv).trim()) : i + 1;
            if (n < 1 || n > slots.size() || out.containsKey(n - 1)) {
                continue;
            }
            String text = MiniJson.str(p.get("text"), "").trim();
            if (text.isEmpty()) {
                text = MiniJson.str(p.get("post"), MiniJson.str(p.get("caption"), "")).trim();
            }
            if (text.isEmpty()) {
                continue;
            }
            int most = maxChars(slots.get(n - 1)[0]);
            String fitted = "x".equalsIgnoreCase(slots.get(n - 1)[0]) ? CampaignRunner.fitX(text, most) : null;
            if (fitted != null && fitted.replace("\u2026", "").trim().length() > 0) {
                text = fitted; // X's own count: a link is 23, and a long link isn't cut off
            } else if (text.length() > most) {
                int cut = text.lastIndexOf(' ', most - 1);
                text = text.substring(0, cut > most / 2 ? cut : most - 1).trim() + "\u2026";
            }
            out.put(n - 1, new String[]{text, clip(MiniJson.str(p.get("headline"), ""), 60), clip(MiniJson.str(p.get("line"), ""), 90),
                    designOf(p)});
        }
        return out;
    }

    /**
     * The post objects in a reply: the "posts" list (or the first list, or a bare list); and when the reply was cut off
     * or isn't whole JSON, every complete {…} with a "text" in it, one by one, so the posts that did come back are kept.
     */
    static List<Object> postObjects(String reply) {
        List<Object> out = new ArrayList<Object>();
        if (reply == null) {
            return out;
        }
        String r = reply.replaceAll("(?s)<think>.*?(</think>|$)", "");
        Map<String, Object> m = json(r);
        if (m != null) {
            Object list = m.get("posts");
            if (!(list instanceof List)) {
                for (Object v : m.values()) {
                    if (v instanceof List) {
                        list = v;
                        break;
                    }
                }
            }
            if (list instanceof List && !((List<?>) list).isEmpty()) {
                out.addAll(MiniJson.list(list));
                return out;
            }
        }
        int a = r.indexOf('[');
        if (a >= 0 && (r.indexOf('{') < 0 || a < r.indexOf('{'))) {
            try {
                Object o = MiniJson.parse(r.substring(a, r.lastIndexOf(']') + 1));
                if (o instanceof List && !((List<?>) o).isEmpty()) {
                    out.addAll(MiniJson.list(o));
                    return out;
                }
            } catch (RuntimeException ignored) {
                // not a whole list: the objects one by one below
            }
        }
        // one by one: each balanced {…} (strings respected) that parses and has words in it
        int depth = 0, start = -1;
        boolean inString = false, escaped = false;
        for (int i = 0; i < r.length(); i++) {
            char ch = r.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (ch == '\\') {
                    escaped = true;
                } else if (ch == '"') {
                    inString = false;
                }
                continue;
            }
            if (ch == '"') {
                inString = true;
            } else if (ch == '{') {
                if (depth == 0 || r.substring(Math.max(0, start), i).matches("(?s).*\"posts\"\\s*:\\s*\\[\\s*$")) {
                    start = i;
                    depth = 0;
                }
                depth++;
            } else if (ch == '}' && depth > 0) {
                depth--;
                if (depth == 0 && start >= 0) {
                    try {
                        Object o = MiniJson.parse(r.substring(start, i + 1));
                        if (o instanceof Map && (MiniJson.obj(o).containsKey("text") || MiniJson.obj(o).containsKey("post"))) {
                            out.add(o);
                        }
                    } catch (RuntimeException ignored) {
                        // a broken one is left out
                    }
                    start = -1;
                }
            }
        }
        return out;
    }

    /** A theme's template, made safe; the built-in card when the brain's has no headline slot. */
    static String template(String reply) {
        String h = picture(reply == null ? "" : reply.replaceAll("(?s)^.*?(<!doctype|<html)", "$1").replaceAll("(?s)```.*$", ""));
        return h.contains("{{HEADLINE}}") ? h : "";
    }

    /** The card used when a theme has no template of its own: plain, bold, readable. */
    static final String CARD = "<!doctype html><html><head><style>body{margin:0;width:1080px;height:1080px;display:flex;"
            + "flex-direction:column;justify-content:center;padding:96px;box-sizing:border-box;background:linear-gradient(135deg,"
            + "#3b1f8f,#8b5cf6);color:#fff;font-family:sans-serif}h1{font-size:96px;line-height:1.05;margin:0 0 32px}"
            + "p{font-size:44px;margin:0;opacity:.9}</style></head>"
            + "<body><h1>{{HEADLINE}}</h1><p>{{LINE}}</p></body></html>";



    /** The card for a post that shows a product photo, when the theme's template has no place for one. */
    static final String CARD_PHOTO = "<!doctype html><html><head><style>body{margin:0;width:1080px;height:1080px;"
            + "position:relative;overflow:hidden;background:#140b33;color:#fff;font-family:sans-serif}"
            + "img{position:absolute;inset:0;width:1080px;height:1080px;object-fit:cover}"
            + ".s{position:absolute;left:0;right:0;bottom:0;padding:72px 80px 64px;background:linear-gradient(transparent,"
            + "rgba(20,11,51,.92) 38%)}h1{font-size:84px;line-height:1.05;margin:0 0 20px}p{font-size:40px;margin:0 0 28px;"
            + "opacity:.92}b{font-size:32px;opacity:.85}</style></head><body><img src=\"{{PHOTO}}\"><div class=\"s\">"
            + "<h1>{{HEADLINE}}</h1><p>{{LINE}}</p></div></body></html>";

    /**
     * Ibiko's image generator for every post: the model designs each post's own picture as a page (as it does for a
     * picture asked for in the chat), side by side on an API. A design that doesn't come back keeps the formula's.
     */
    /** How many times the model is asked to design a poster before Ibiko's own layout draws it. */
    static final int POSTER_TRIES = 3;

    static void designAll(Campaign c, Brain brain, Progress progress, java.util.function.BooleanSupplier stop,
            java.util.concurrent.ExecutorService pool) {
        List<java.util.concurrent.Future<String>> asked = new ArrayList<java.util.concurrent.Future<String>>();
        for (final Campaign.Item it : c.items) {
            if (!c.posters && !it.product.isEmpty()) {
                asked.add(java.util.concurrent.CompletableFuture.completedFuture("")); // a product post keeps its real photo
                continue;
            }
            if (c.posters) {
                // the model designs the whole poster as a page: every part of it, with the business's real facts
                final int[] wh = CampaignImage.size(c, it);
                final List<String> photos = posterPhotos(c, it);
                final String ask = designBrief(c, it) + posterFacts(c, it) + AdDirector.slotsHow(photos.size());
                final String head = it.headline, phone = AdPoster.phone(c.brief.whatsapp);
                asked.add(pool.submit(() -> {
                    // the model designs it; what's wrong is told back and it designs again, so Ibiko's own layout is
                    // only the very last resort
                    String why = "";
                    for (int round = 0; round < POSTER_TRIES; round++) {
                        String raw;
                        try {
                            raw = brain.ask(ai.ibiko.design.HtmlDraw.system(wh[0], wh[1]) + " " + AdDirector.FOR_POSTERS,
                                    why.isEmpty() ? ask : ask + "\nYOUR LAST DESIGN COULDN'T BE USED: " + why + " Design it again, fixing that.", 6000);
                        } catch (RuntimeException e) {
                            raw = "";
                        }
                        String page = CampaignImage.page(raw);
                        boolean boxes = photos.isEmpty() || page.contains("data-photo") || page.contains("<img");
                        why = !page.isEmpty() && !boxes ? "The photo boxes weren't there. Leave an empty <div data-photo=\"N\"></div> for each photo."
                                : AdDirector.posterProblem(page, head, phone);
                        if (why.isEmpty()) {
                            return AdDirector.fillSlots(page, photos);
                        }
                    }
                    return ""; // every try failed: Ibiko's own layout draws it
                }));
                continue;
            }
            final String ask = designBrief(c, it);
            asked.add(pool.submit(() -> CampaignImage.page(brain.ask(ai.ibiko.design.HtmlDraw.system(CampaignImage.SIDE, CampaignImage.SIDE)
                    + " " + ai.ibiko.design.HtmlDraw.FOR_POSTS, ask, 5000))));
        }
        for (int i = 0; i < asked.size(); i++) {
            if (stop != null && stop.getAsBoolean()) {
                return;
            }
            say(progress, "Designing pictures " + (i + 1) + " of " + asked.size());
            try {
                String page = asked.get(i).get(5, java.util.concurrent.TimeUnit.MINUTES);
                if (page != null && !page.isEmpty()) {
                    c.items.get(i).imageHtml = page;
                    c.items.get(i).designed = true;
                }
            } catch (Exception e) {
                // the formula's picture stands
            }
        }
    }

    /** The brain directs each video post's storyboard ({@link VideoPlan}), side by side on an API; Ibiko writes the rest. */
    static void storyAll(Campaign c, Brain brain, Progress progress, java.util.function.BooleanSupplier stop,
            java.util.concurrent.ExecutorService pool) {
        List<Campaign.Item> videos = new ArrayList<Campaign.Item>();
        List<java.util.concurrent.Future<VideoPlan>> asked = new ArrayList<java.util.concurrent.Future<VideoPlan>>();
        for (final Campaign.Item it : c.items) {
            if (CampaignRunner.isVideo(c, it)) {
                final String ask = VideoPlan.askFor(c, it);
                videos.add(it);
                asked.add(pool.submit(() -> VideoPlan.direct(brain, ask, c.brief, VideoPlan.POST_SECONDS, VideoPlan.formatFor(it.network))));
            }
        }
        for (int i = 0; i < asked.size(); i++) {
            if (stop != null && stop.getAsBoolean()) {
                return;
            }
            say(progress, "Directing videos " + (i + 1) + " of " + asked.size());
            try {
                Campaign.Item it = videos.get(i);
                VideoPlan p = asked.get(i).get(8, java.util.concurrent.TimeUnit.MINUTES);
                if (p != null) {
                    p.of = VideoPlan.fingerprint(it);
                    it.story = p.json();
                }
            } catch (Exception e) {
                // Ibiko writes this one's storyboard from the post
            }
        }
    }

    /** What the designer is told about one post's picture. */
    public static String designBrief(Campaign c, Campaign.Item it) {
        String words = it.text.replaceAll("\\s+", " ").trim();
        StringBuilder s = new StringBuilder("Design the picture for this ").append(CampaignRunner.shown(it.network))
                .append(" post.\n");
        if (!it.ask.isEmpty()) {
            s.append("THE OWNER ASKED FOR THIS PICTURE (follow every detail; it overrides the rest): ").append(it.ask).append('\n');
        }
        s.append("Headline on the picture: ").append(it.headline)
                .append("\nLine under it: ").append(it.line)
                .append("\nTheme: ").append(it.theme)
                .append("\nWhat the business does: ").append(c.brief.offer.isEmpty() ? c.brief.business : c.brief.offer)
                .append("\nThe post: ").append(words.length() > 400 ? words.substring(0, 400) + "\u2026" : words);
        if (!it.design.isEmpty() && !it.design.equals(new DesignGen.Spec().json())) {
            s.append("\nYour design idea for it: ").append(it.design);
        }
        if (!it.product.isEmpty()) {
            s.append("\nShow the product photo large, as <img src=\"").append(Catalog.photoOf(c, it))
                    .append("\"> with object-fit:cover; it is the real product.");
        }
        return s.toString();
    }

    /** The business's facts a poster the model designs must carry: its name, call to act, phone, price and photo. */
    static String posterFacts(Campaign c, Campaign.Item it) {
        StringBuilder s = new StringBuilder("\nBusiness name: ").append(c.brief.business.trim());
        String phone = AdPoster.phone(c.brief.whatsapp);
        String cta = AdDirector.honest(MiniJson.str(AdDirector.posterOf(it.design).get("cta"), "").trim(), c.brief);
        if (cta.isEmpty() || cta.matches("(?i).*(https?:|www\\.|\\.com\\b).*")) {
            cta = AdPoster.CALLS[(int) Math.floorMod(it.seed, (long) AdPoster.CALLS.length)];
        }
        s.append("\nCall to act: ").append(cta);
        if (!phone.isEmpty()) {
            s.append("\nPhone number (call or WhatsApp): ").append(phone);
        }
        for (Product p : c.brief.products) {
            if (p.id.equals(it.product) && !p.price.isEmpty()) {
                s.append("\nPrice of ").append(p.name).append(": ").append(p.price).append(" (exactly this)");
            }
        }
        String poster = it.design.isEmpty() ? "" : MiniJson.write(AdDirector.posterOf(it.design));
        if (poster.length() > 2) {
            s.append("\nYour poster idea for it: ").append(poster);
        }
        return s.append('\n').toString();
    }

    /**
     * The real photos for a poster's collage, at most {@link AdDirector#MOST_PHOTOS}: the post's own (the owner's, or
     * its product's), then the owner's other pictures for the campaign. Stills only.
     */
    static List<String> posterPhotos(Campaign c, Campaign.Item it) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<String>();
        for (String p : it.ownPhoto.split("\n")) {
            out.add(p.trim());
        }
        out.add(it.product.isEmpty() ? "" : Catalog.photoOf(c, it));
        for (String p : it.photos) {
            out.add(p);
        }
        for (String p : c.media) {
            out.add(p);
        }
        List<String> kept = new ArrayList<String>();
        for (String p : out) {
            if (p != null && !p.trim().isEmpty() && !CampaignMedia.moving(p) && kept.size() < AdDirector.MOST_PHOTOS) {
                // a file on the phone goes by the address the poster page can show (a campaign picture's own name)
                String a = p.trim().startsWith("/") ? CampaignMedia.address(p.trim()) : p.trim();
                if (!kept.contains(a)) {
                    kept.add(a);
                }
            }
        }
        return kept;
    }

    /** A post's picture for its campaign: an advertising poster when the campaign makes posters, else a card. */
    public static String picture(Campaign c, Campaign.Item it, String photo) {
        int[] wh = CampaignImage.size(c, it); // drawn at the shape of where it goes
        if (c != null && it != null && !it.ownPhoto.isEmpty()) {
            return AdPoster.make(c, it, CampaignMedia.framedArt(c, it), wh[0], wh[1]); // the person's photos in the banner
        }
        if (c != null && (c.posters || realPhoto(it, photo))) {
            // a product's own photo always goes on the poster layout as it is, with its real price: never redrawn
            return AdPoster.make(c, it, photo, wh[0], wh[1]);
        }
        return picture(it, photo, wh[0], wh[1], c == null ? "" : AdPoster.ground(c.brief));
    }

    /** The post shows a catalog product and its real photo is on hand: the photo is placed, never redrawn. */
    static boolean realPhoto(Campaign.Item it, String photo) {
        return it != null && !it.product.isEmpty() && photo != null && !photo.isEmpty();
    }

    /** A post's picture from its words, the model's design and its seed ({@code photo}: a product photo, or ""). */
    public static String picture(Campaign.Item it, String photo) {
        return picture(it, photo, CampaignImage.SIDE, CampaignImage.SIDE);
    }

    /** As above, {@code w} by {@code h}. */
    static String picture(Campaign.Item it, String photo, int w, int h) {
        return picture(it, photo, w, h, "");
    }

    /** As above, laid on {@code ground} (a plain dark colour; "" for the formula's own). */
    static String picture(Campaign.Item it, String photo, int w, int h, String ground) {
        Object spec = null;
        try {
            spec = it.design.isEmpty() ? null : MiniJson.parse(it.design);
        } catch (RuntimeException ignored) {
            // the formula chooses
        }
        DesignGen.Spec sp = DesignGen.Spec.of(spec);
        sp.ground = ground == null ? "" : ground;
        return DesignGen.make(it.seed, it.headline, it.line, it.theme, photo, w, h, sp);
    }

    /** True when the campaign already has these words for this account. */
    static boolean repeats(Campaign c, Campaign.Item it) {
        String k = PostedLog.key(it.text);
        for (Campaign.Item o : c.items) {
            if (o.account.equals(it.account) && PostedLog.key(o.text).equals(k)) {
                return true;
            }
        }
        return false;
    }

    /** True when another post for this account already shows this headline on its picture. */
    static boolean sameHeadline(Campaign c, Campaign.Item it) {
        String k = PostedLog.key(it.headline);
        if (k.isEmpty()) {
            return false;
        }
        for (Campaign.Item o : c.items) {
            if (o.account.equals(it.account) && PostedLog.key(o.headline).equals(k)) {
                return true;
            }
        }
        return false;
    }

    /** The template with this post's words in it (as text: nothing the brain wrote becomes markup). */
    static String fill(String template, String headline, String line, String brand) {
        return fill(template, headline, line, brand, "");
    }

    /**
     * As above, with the photo of product {@code photoId} ("" for none) in the template's {@code {{PHOTO}}} place, or
     * on the photo card when the template has none. The photo itself goes in when the picture is drawn
     * ({@link Catalog#inline}).
     */
    static String fill(String template, String headline, String line, String brand, String photoId) {
        return fill(template, headline, line, brand, photoId, "");
    }

    /** As above, with the theme shown as the picture's small tag. */
    static String fill(String template, String headline, String line, String brand, String photoId, String theme) {
        String t = template == null || template.isEmpty() ? CARD : template;
        boolean photo = photoId != null && !photoId.isEmpty();
        if (photo && !t.contains("{{PHOTO}}")) {
            t = CARD_PHOTO;
        }
        String src = photo ? Catalog.PHOTO + Catalog.safe(photoId) : Catalog.BLANK;
        // the business's name is not written on the picture: the post comes from its own account already
        return t.replace("{{HEADLINE}}", esc(headline)).replace("{{LINE}}", esc(line)).replace("{{BRAND}}", "")
                .replace("{{THEME}}", esc(theme == null ? "" : theme)).replace("{{PHOTO}}", src);
    }

    static String esc(String s) {
        return (s == null ? "" : s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /**
     * The picture's HTML, made safe to draw: scripts, frames, forms and event handlers are taken out (it is drawn once
     * into an image, and the page only ever reaches public font and library CDNs). Empty when it isn't HTML or is too big.
     */
    static String picture(String html) {
        String h = html == null ? "" : html.trim();
        if (h.length() > MOST_HTML || !h.toLowerCase(Locale.US).contains("<")) {
            return "";
        }
        h = h.replaceAll("(?is)<script\\b.*?(</script\\s*>|$)", "")
                .replaceAll("(?is)<(iframe|object|embed|form)\\b.*?(</\\1\\s*>|$)", "")
                .replaceAll("(?i)(?<=[\\s/\"'])on[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", " ")
                .replaceAll("(?i)javascript:", "");
        return h.toLowerCase(Locale.US).contains("<html") || h.toLowerCase(Locale.US).contains("<body") || h.contains("<div") ? h : "";
    }

    /**
     * Builds the whole plan into {@code c} (a DRAFT): the outline, then each post. Returns null when it worked, or why
     * it couldn't. {@code stop} is checked between posts.
     */
    public static String build(Campaign c, List<Seat> seats, Brain brain, Progress progress, java.util.function.BooleanSupplier stop,
            TimeZone zone) {
        return build(c, seats, brain, progress, stop, zone, 1);
    }

    /** As above, with {@code workers} calls at once (an API can take several; the phone's model one). */
    public static String build(Campaign c, List<Seat> seats, Brain brain, Progress progress, java.util.function.BooleanSupplier stop,
            TimeZone zone, int workers) {
        if (seats.isEmpty()) {
            return "Choose at least one signed-in account.";
        }
        c.days = Math.max(1, Math.min(MOST_DAYS, c.days));
        c.perDay = Math.max(1, Math.min(MOST_PER_DAY, c.perDay));
        say(progress, "Planning the campaign");
        final java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(Math.max(1, workers));
        // on an API the campaign's picture design is made while the strategy is (it needs only the brief); the phone's
        // own model, one call at a time, uses the built-in cards instead of spending a long call on a design
        // the pictures use Ibiko's designed layouts (one a theme in turn): more polished than a design written in one
        // call, and no call spent on it
        String reply;
        try {
            reply = brain.ask(OUTLINE_SYSTEM, outlinePrompt(c.brief, seats, c.days, c.perDay, c.postFrom, c.postTo), 1500);
        } catch (RuntimeException e) {
            pool.shutdownNow();
            throw e;
        }
        Outline o = outline(reply, seats, c.days, c.perDay, c.brief.products.size(), c.postFrom, c.postTo);
        if (o == null) {
            pool.shutdownNow();
            return reply == null ? "The brain didn't answer." : "The brain's plan couldn't be read. Try again.";
        }
        if (!c.nameSet || c.name == null || c.name.trim().isEmpty()) {
            c.name = o.name.isEmpty() ? clip(c.brief.offer.isEmpty() ? c.brief.business : c.brief.offer, 40) : o.name;
        }
        c.themes.clear();
        c.themes.addAll(o.themes);
        c.searches.clear();
        c.searches.addAll(o.searches);
        c.items.clear();
        java.util.Map<String, String> network = new java.util.HashMap<String, String>();
        for (Seat s : seats) {
            network.put(s.id, s.network);
        }
        final String brand = clip(c.brief.business.replaceAll("[,.(].*$", ""), 40);
        String lastWhy = ""; // why the last batch that came back empty did
        final java.util.Map<String, Integer> groupOf = new java.util.HashMap<String, Integer>();
        try {
            // every batch is asked at once (as many at a time as the brain takes) and handled as it comes back, not in
            // order: a slow batch never holds back the finished ones, and each one's posts are in the plan at once
            final java.util.concurrent.CompletionService<Done> back = new java.util.concurrent.ExecutorCompletionService<Done>(pool);
            int pending = 0;
            for (int at = 0; at < o.slots.size(); at += BATCH) {
                final List<Integer> slots = new ArrayList<Integer>();
                for (int i = at; i < Math.min(o.slots.size(), at + BATCH); i++) {
                    slots.add(i);
                }
                back.submit(ask(brain, c, o, network, slots, false));
                pending++;
            }
            int n = 0;
            final int total = o.slots.size();
            say(progress, "Writing " + total + " posts");
            while (pending > 0) {
                if (stop != null && stop.getAsBoolean()) {
                    return "Stopped.";
                }
                java.util.concurrent.Future<Done> f;
                try {
                    f = back.poll(POST_WAIT_MINUTES, java.util.concurrent.TimeUnit.MINUTES);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (f == null) {
                    lastWhy = "the model took longer than " + POST_WAIT_MINUTES + " minutes to write the posts";
                    break; // nothing came back in the time a batch may take: what is left is counted as not written
                }
                pending--;
                Done d;
                try {
                    d = f.get();
                } catch (Exception e) {
                    lastWhy = "writing the posts failed: " + clip(String.valueOf(e.getMessage()), 160);
                    continue;
                }
                if (!d.why.isEmpty()) {
                    lastWhy = d.why;
                }
                List<Integer> missing = new ArrayList<Integer>();
                for (int k = 0; k < d.slots.size(); k++) {
                    String[] p = d.got.get(k);
                    if (p == null) {
                        missing.add(d.slots.get(k));
                        continue;
                    }
                    Slot slot = o.slots.get(d.slots.get(k));
                    n++;
                    Campaign.Item it = new Campaign.Item();
                    it.id = c.id + "-" + n;
                    it.account = slot.account;
                    it.network = network.get(slot.account);
                    it.theme = slot.theme;
                    it.style = Optimizer.styleFor(d.slots.get(k));
                    it.text = WhatsApp.withLink(p[0], c.brief.chat(), maxChars(it.network));
                    Product shown = slot.product >= 0 ? c.brief.products.get(slot.product) : null;
                    it.product = shown == null ? "" : shown.id;
                    it.handoff = slot.account.startsWith(HANDOFF);
                    // the model designed the picture; the formula draws it fresh (no two alike)
                    it.headline = p[1].isEmpty() ? slot.theme : p[1];
                    it.line = p[2];
                    it.design = p.length > 3 ? p[3] : "";
                    // no repeats in one campaign: the same words for the same account are written again (asked once
                    // more, with the rest), and the same picture headline gets the post's own first words instead
                    if (repeats(c, it)) {
                        missing.add(d.slots.get(k));
                        n--;
                        continue;
                    }
                    // a price the business never gave is written again (asked once more); still there, it is
                    // flagged on the post for the person to fix before approving
                    List<String> wrong = Brand.madeUpPrices(it.text, c.brief);
                    if (!wrong.isEmpty()) {
                        if (!d.again) {
                            missing.add(d.slots.get(k));
                            n--;
                            continue;
                        }
                        it.result = "Check the price: " + String.join(", ", wrong)
                                + " isn't one of the business's prices. Edit the post before approving.";
                    }
                    // a selling claim the business never made ("no middleman", "prices are rising", "real photos")
                    // is written again (asked once more); still there, it is flagged like a made-up price, and the
                    // picture's words fall back to what is sold
                    String words = c.brief.words();
                    String claim = Grounded.unbacked(it.text, words);
                    if (!claim.isEmpty()) {
                        if (!d.again) {
                            missing.add(d.slots.get(k));
                            n--;
                            continue;
                        }
                        it.result = (it.result == null || it.result.isEmpty() ? "" : it.result + " ") + "Check \"" + claim
                                + "\": the business never said it. Edit the post before approving.";
                    }
                    if (!Grounded.unbacked(it.headline, words).isEmpty() || it.headline.trim().isEmpty()) {
                        String h = Grounded.headline(c.brief, shown);
                        it.headline = h.isEmpty() ? it.headline : h;
                    }
                    if (!Grounded.unbacked(it.line, words).isEmpty()) {
                        it.line = Grounded.line(shown);
                    }
                    if (sameHeadline(c, it)) {
                        String own = CampaignRunner.firstWords(it.text, 6);
                        if (!own.isEmpty()) {
                            it.headline = own;
                        }
                    }
                    it.seed = DesignGen.freshSeed(it.id);
                    it.imageHtml = picture(it, shown == null || shown.photo.isEmpty() ? "" : Catalog.PHOTO + Catalog.safe(shown.photoFor(it.id)));
                    CampaignMedia.fromPool(c, it); // a picture the person uploaded, waiting for a post: this one takes it
                    it.at = fit(c.startAt, slot.day, slot.minute, zone, c.postFrom, c.postTo);
                    c.items.add(it);
                    groupOf.put(it.id, slot.group);
                }
                if (!missing.isEmpty()) {
                    if (!d.again && (stop == null || !stop.getAsBoolean())) {
                        // posts the brain left out or couldn't write (a busy server, a cut-off reply): asked once more,
                        // alongside the rest, never waited for in line
                        back.submit(ask(brain, c, o, network, missing, true));
                        pending++;
                    } else {
                        c.unwritten += missing.size();
                    }
                }
                c.items.sort((x, y) -> Long.compare(x.at, y.at));
                say(progress, "Writing posts: " + c.items.size() + " of " + total + " ready to read");
                if (progress != null && !d.got.isEmpty()) {
                    progress.ready(c, c.items.size(), total);
                }
            }
            c.unwritten = Math.max(c.unwritten, total - c.items.size());
            if (workers > 1) {
                // the model designs each picture, posters included, as a page; one that doesn't come back, or whose
                // words aren't the business's own, is drawn by Ibiko's layout instead
                designAll(c, brain, progress, stop, pool);
            }
            if (workers > 1) {
                storyAll(c, brain, progress, stop, pool);
            }
            sameAcross(c, groupOf); // after the designs, so one slot's networks show the same picture too
        } finally {
            pool.shutdownNow();
        }
        c.items.sort((a, b) -> Long.compare(a.at, b.at));
        // when none came back, why: the error the model's service gave, an empty answer, or a reply that couldn't be read
        return c.items.isEmpty() ? "No post could be written" + (lastWhy.isEmpty() ? "" : ": " + lastWhy) + ". Try again"
                + (lastWhy.contains("service said") ? ", or choose another model" : "") + "." : null;
    }

    /**
     * Each time slot goes out as one post: the words (and picture) of its post on the network that allows the most
     * are put on the slot's other networks wherever they fit, so the same post goes out everywhere at that time. A
     * network with a shorter limit (X) keeps its own shorter version of the same post.
     */
    static void sameAcross(Campaign c, java.util.Map<String, Integer> groupOf) {
        java.util.Map<Integer, List<Campaign.Item>> slots = new java.util.HashMap<Integer, List<Campaign.Item>>();
        for (Campaign.Item it : c.items) {
            Integer g = groupOf.get(it.id);
            if (g != null && g >= 0) {
                slots.computeIfAbsent(g, x -> new ArrayList<Campaign.Item>()).add(it);
            }
        }
        for (List<Campaign.Item> same : slots.values()) {
            Campaign.Item lead = null;
            for (Campaign.Item it : same) {
                if (lead == null || maxChars(it.network) > maxChars(lead.network)) {
                    lead = it;
                }
            }
            for (Campaign.Item it : same) {
                if (it == lead || lead.text.length() > maxChars(it.network)) {
                    continue;
                }
                it.text = lead.text;
                it.headline = lead.headline;
                it.line = lead.line;
                it.design = lead.design;
                it.seed = lead.seed;
                it.imageHtml = lead.imageHtml;
                it.story = lead.story;
                it.at = lead.at;
            }
        }
    }

    /** One batch's answer: which slots it was for, the posts that came back (by place in the batch), and if a retry. */
    static final class Done {
        final List<Integer> slots;
        final java.util.Map<Integer, String[]> got;
        final boolean again;

        /** Why nothing came back, when nothing did: the error, an empty reply, or one that couldn't be read. */
        String why = "";

        Done(List<Integer> slots, java.util.Map<Integer, String[]> got, boolean again) {
            this.slots = slots;
            this.got = got;
            this.again = again;
        }
    }

    /** The call that writes the posts for these slots; never throws (a failed call is a batch with nothing back). */
    private static java.util.concurrent.Callable<Done> ask(final Brain brain, final Campaign c, final Outline o,
            final java.util.Map<String, String> network, final List<Integer> slots, final boolean again) {
        final List<String[]> part = new ArrayList<String[]>();
        for (int i : slots) {
            Slot slot = o.slots.get(i);
            part.add(new String[]{network.get(slot.account), slot.theme, slot.angle
                    + (slot.product >= 0 ? " (shows P" + (slot.product + 1) + ": " + c.brief.products.get(slot.product).name + ")" : "")
                    + " | " + Optimizer.describe(Optimizer.styleFor(i))}); // the A/B test: every other post in the other style
        }
        return () -> {
            java.util.Map<Integer, String[]> got;
            String why = "";
            try {
                String reply = brain.ask(POSTS_SYSTEM, postsPrompt(c.brief, part), 2600);
                got = posts(reply, part);
                if (got.isEmpty()) {
                    why = reply == null || reply.trim().isEmpty() ? "the model sent back an empty answer"
                            : "the model's answer had no posts in a form that could be read";
                }
            } catch (RuntimeException e) {
                got = new java.util.HashMap<Integer, String[]>();
                why = "the model's service said: " + clip(String.valueOf(e.getMessage()), 160);
            }
            Done d = new Done(slots, got == null ? new java.util.HashMap<Integer, String[]>() : got, again);
            d.why = why;
            return d;
        };
    }

    /** The moment of day {@code day} (1 is the start day) at {@code minute}, in the phone's time zone. */
    static long at(long start, int day, int minute, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone);
        cal.setTimeInMillis(start);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_MONTH, day - 1);
        cal.add(Calendar.MINUTE, minute);
        long t = cal.getTimeInMillis();
        return t < start ? start + 15 * 60_000L : t; // a slot already past on day 1 goes out soon instead (the runner spaces them)
    }

    /** Minutes past midnight of {@code at} in {@code zone}. */
    static int minuteOf(long at, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(at);
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
    }

    /** True when {@code at} falls inside the window, or when there is no window. */
    static boolean inWindow(long at, TimeZone zone, int fromMin, int toMin) {
        if (!openWindow(fromMin, toMin)) {
            return true;
        }
        int m = minuteOf(at, zone);
        return m >= fromMin && m <= toMin;
    }

    /** The next {@code fromMin} on the clock at or after {@code from}. */
    static long nextOpen(long from, TimeZone zone, int fromMin) {
        TimeZone z = zone == null ? TimeZone.getDefault() : zone;
        Calendar cal = Calendar.getInstance(z);
        cal.setTimeInMillis(from);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        int bounded = Math.max(0, Math.min(24 * 60 - 1, fromMin));
        cal.set(Calendar.HOUR_OF_DAY, bounded / 60);
        cal.set(Calendar.MINUTE, bounded % 60);
        if (cal.getTimeInMillis() < from) {
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }
        return cal.getTimeInMillis();
    }

    /**
     * Day {@code day} at {@code minute}, never before {@code start}. With no window this is {@link #at}. With a window
     * the time is inside it: a slot already past, or one outside the hours, moves to the next open minute of that window
     * rather than fifteen minutes after the start (which can fall in the middle of the night).
     */
    static long fit(long start, int day, int minute, TimeZone zone, int fromMin, int toMin) {
        if (!openWindow(fromMin, toMin)) {
            return at(start, day, minute, zone);
        }
        TimeZone z = zone == null ? TimeZone.getDefault() : zone;
        int use = Math.max(fromMin, Math.min(Math.min(toMin, 24 * 60 - 1), minute)); // a window to midnight ends at 23:59, not tomorrow
        Calendar cal = Calendar.getInstance(z);
        cal.setTimeInMillis(start);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_MONTH, Math.max(0, day - 1));
        cal.set(Calendar.HOUR_OF_DAY, use / 60);
        cal.set(Calendar.MINUTE, use % 60);
        long desired = cal.getTimeInMillis();
        if (desired >= start && inWindow(desired, z, fromMin, toMin)) {
            return desired;
        }
        long cursor = Math.max(desired, start);
        if (inWindow(cursor, z, fromMin, toMin)) {
            return cursor;
        }
        return nextOpen(cursor, z, fromMin);
    }

    /** {@code at} when it is inside the window; otherwise the next time that window opens. */
    static long respect(long at, TimeZone zone, int fromMin, int toMin) {
        if (!openWindow(fromMin, toMin) || inWindow(at, zone, fromMin, toMin)) {
            return at;
        }
        return nextOpen(at, zone, fromMin);
    }

    private static void say(Progress p, String what) {
        if (p != null) {
            p.at(what);
        }
    }

    static String clip(String s, int most) {
        String t = s == null ? "" : s.trim();
        return t.length() <= most ? t : t.substring(0, most).trim();
    }
}
