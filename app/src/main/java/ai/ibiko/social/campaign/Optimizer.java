package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * A running campaign gets better as it goes, not only the next one. Its posts are written in two styles by turns (an
 * A/B test); once both have been out long enough, the rest are written again in the one people answered more. The
 * posts still to come move to the part of the day that drew the most response, and a theme that clearly does worst
 * gives its remaining posts to the best one. Only on clear evidence (enough posts out, enough response, a real gap),
 * at most once a day, never a post due within two hours; every change is said in the campaign's own conversation.
 * Pure Java: the counts ({@link Results}) and the clock are passed in.
 */
public final class Optimizer {
    private Optimizer() {
    }

    /** The two styles of the test. */
    public static final String[] STYLES = {"A", "B"};

    /** What each style asks of the writer. */
    public static String describe(String style) {
        return "B".equals(style) ? "style B: open with a short real-life moment or story, then the offer"
                : "style A: short and direct, open with a question to the reader";
    }

    /** The style of the {@code i}th post planned: every other post in the other style. */
    public static String styleFor(int i) {
        return STYLES[Math.floorMod(i, 2)];
    }

    /** Posts out (and with response counted) before anything is changed. */
    static final int MIN_POSTED = 4;
    /** Response (reactions, comments and shares worth 3) across them before anything is changed. */
    static final int MIN_SCORE = 5;
    /** How much better the best must be than the rest: a real difference, not noise. */
    static final double CLEAR = 1.3;
    /** Between two rounds of changes. */
    static final long WAIT_MS = 24 * 3_600_000L;
    /** A post this close to going out is left as it is. */
    static final long SOON_MS = 2 * 3_600_000L;
    /** Two posts from one account are kept at least this far apart when one is moved. */
    static final long GAP_MS = 90 * 60_000L;

    /** What one round changed: the posts moved or marked to be written again, and the notes for the person. */
    public static final class Change {
        public final List<String> notes = new ArrayList<String>();
        public final List<Campaign.Item> rewrite = new ArrayList<Campaign.Item>();
        public int moved;

        public boolean any() {
            return moved > 0 || !rewrite.isEmpty();
        }
    }

    /** One round of tuning a running campaign (the campaign is changed in place; save it when {@link Change#any}). */
    public static Change tune(Campaign c, Results r, TimeZone zone, long now) {
        return tune(c, r, null, zone, now);
    }

    /** A chat a post started is worth this much response: someone wrote to the business. */
    static final int CHAT_WORTH = 10;

    private static Funnel chats;

    /** A post's response: its reactions and comments, and the chats it started ({@link Funnel}). */
    static int score(Results r, Campaign.Item it) {
        Funnel f = chats;
        return r.of(it.id).score() + (f == null ? 0 : CHAT_WORTH * f.chatsFrom(it.id));
    }

    /** The same, counting the chats each post started (the strongest sign of all) when {@code funnel} is given. */
    public static synchronized Change tune(Campaign c, Results r, Funnel funnel, TimeZone zone, long now) {
        chats = funnel;
        Change ch = new Change();
        if (!c.optimize || c.status != Campaign.Status.ACTIVE || now - c.tunedAt < WAIT_MS) {
            return ch;
        }
        List<Campaign.Item> out = new ArrayList<Campaign.Item>();
        int total = 0;
        for (Campaign.Item it : c.items) {
            if (it.state == Campaign.State.POSTED && !it.handoff) {
                out.add(it);
                total += score(r, it);
            }
        }
        if (out.size() < MIN_POSTED || total < MIN_SCORE) {
            return ch; // too little to go on yet
        }
        times(c, r, zone, now, out, ch);
        styles(c, r, now, out, ch);
        themes(c, r, now, out, ch);
        if (ch.any()) {
            c.tunedAt = now;
        }
        return ch;
    }

    /** Average score for each group, as {sum, count}. */
    private static Map<String, int[]> groups(List<Campaign.Item> out, Results r, java.util.function.Function<Campaign.Item, String> key) {
        Map<String, int[]> g = new LinkedHashMap<String, int[]>();
        for (Campaign.Item it : out) {
            String k = key.apply(it);
            if (k == null || k.isEmpty()) {
                continue;
            }
            int[] v = g.computeIfAbsent(k, x -> new int[2]);
            v[0] += score(r, it);
            v[1]++;
        }
        return g;
    }

    /** {best, worst} with at least two posts each, when the best is clearly better; null otherwise. */
    private static String[] clearWinner(Map<String, int[]> g) {
        String best = null, worst = null;
        double b = -1, w = Double.MAX_VALUE;
        for (Map.Entry<String, int[]> e : g.entrySet()) {
            if (e.getValue()[1] < 2) {
                continue;
            }
            double avg = e.getValue()[0] / (double) e.getValue()[1];
            if (avg > b) {
                b = avg;
                best = e.getKey();
            }
            if (avg < w) {
                w = avg;
                worst = e.getKey();
            }
        }
        if (best == null || best.equals(worst) || b <= 0 || b < CLEAR * Math.max(w, 0.0001) || b - w < 1) {
            return null;
        }
        return new String[]{best, worst};
    }

    static String avg(Map<String, int[]> g, String k) {
        int[] v = g.get(k);
        return String.format(Locale.US, "%.1f", v[0] / (double) v[1]);
    }

    /** The posts to come move to the part of the day people answered most, at the hour the best posts went out. */
    private static void times(Campaign c, Results r, TimeZone zone, long now, List<Campaign.Item> out, Change ch) {
        Map<String, int[]> g = groups(out, r, it -> Results.partOfDay(it.at, zone));
        String[] w = clearWinner(g);
        if (w == null) {
            return;
        }
        // the hour and minute of the best-scoring post in that part of the day
        Campaign.Item model = null;
        for (Campaign.Item it : out) {
            if (Results.partOfDay(it.at, zone).equals(w[0]) && (model == null || score(r, it) > score(r, model))) {
                model = it;
            }
        }
        java.util.Calendar m = java.util.Calendar.getInstance(zone);
        m.setTimeInMillis(model.at);
        if (CampaignPlanner.openWindow(c.postFrom, c.postTo)) {
            int modelMin = m.get(java.util.Calendar.HOUR_OF_DAY) * 60 + m.get(java.util.Calendar.MINUTE);
            if (modelMin < c.postFrom || modelMin > c.postTo) {
                return; // people answered outside the hours the owner allowed; those hours stay
            }
        }
        int moved = 0;
        for (Campaign.Item it : c.planned()) {
            if (it.tuned || it.handoff || it.at - now < SOON_MS || Results.partOfDay(it.at, zone).equals(w[0])) {
                continue;
            }
            java.util.Calendar t = java.util.Calendar.getInstance(zone);
            t.setTimeInMillis(it.at);
            t.set(java.util.Calendar.HOUR_OF_DAY, m.get(java.util.Calendar.HOUR_OF_DAY));
            t.set(java.util.Calendar.MINUTE, m.get(java.util.Calendar.MINUTE));
            long to = t.getTimeInMillis();
            for (int step = 0; step < 6 && clash(c, it, to); step++) {
                long next = to + 30 * 60_000L; // kept apart from that account's other posts
                if (CampaignPlanner.openWindow(c.postFrom, c.postTo)
                        && !CampaignPlanner.inWindow(next, zone, c.postFrom, c.postTo)) {
                    break;
                }
                to = next;
            }
            if (to - now < SOON_MS || clash(c, it, to) || !Results.partOfDay(to, zone).equals(w[0])) {
                continue;
            }
            if (CampaignPlanner.openWindow(c.postFrom, c.postTo)
                    && !CampaignPlanner.inWindow(to, zone, c.postFrom, c.postTo)) {
                continue;
            }
            it.at = to;
            it.tuned = true;
            moved++;
        }
        if (moved > 0) {
            c.items.sort((a, b) -> Long.compare(a.at, b.at));
            ch.moved += moved;
            ch.notes.add("Moved " + moved + (moved == 1 ? " post" : " posts") + " to " + w[0] + ": posts there drew "
                    + avg(g, w[0]) + " responses each, in " + w[1] + " " + avg(g, w[1]) + ".");
        }
    }

    private static boolean clash(Campaign c, Campaign.Item it, long at) {
        for (Campaign.Item o : c.items) {
            if (o != it && o.account.equals(it.account) && o.state != Campaign.State.SKIPPED && Math.abs(o.at - at) < GAP_MS) {
                return true;
            }
        }
        return false;
    }

    /** The A/B test: once one style is clearly better, the posts to come in the other are written again in it. */
    private static void styles(Campaign c, Results r, long now, List<Campaign.Item> out, Change ch) {
        String[] w = clearWinner(groups(out, r, it -> it.style));
        if (w == null) {
            return;
        }
        Map<String, int[]> g = groups(out, r, it -> it.style);
        int n = 0;
        for (Campaign.Item it : c.planned()) {
            if (w[1].equals(it.style) && it.rewrite.isEmpty() && !it.handoff && it.at - now >= SOON_MS) {
                it.style = w[0];
                it.rewrite = describe(w[0]);
                ch.rewrite.add(it);
                n++;
            }
        }
        if (n > 0) {
            ch.notes.add("Style " + w[0] + " is winning the test (" + avg(g, w[0]) + " responses a post, style " + w[1] + " "
                    + avg(g, w[1]) + "): " + n + (n == 1 ? " post" : " posts") + " still to come will be written in it ("
                    + describe(w[0]).replaceFirst("^style [AB]: ", "") + ").");
        }
    }

    /** A theme that does clearly worst gives its posts still to come to the best theme. */
    private static void themes(Campaign c, Results r, long now, List<Campaign.Item> out, Change ch) {
        Map<String, int[]> g = groups(out, r, it -> it.theme);
        String[] w = clearWinner(g);
        if (w == null) {
            return;
        }
        int[] worst = g.get(w[1]), best = g.get(w[0]);
        if (worst[0] / (double) worst[1] > 0.5 * best[0] / (double) best[1]) {
            return; // a theme is only dropped when it gets less than half the best one's response
        }
        int n = 0;
        for (Campaign.Item it : c.planned()) {
            if (w[1].equals(it.theme) && !it.handoff && it.at - now >= SOON_MS) {
                it.theme = w[0];
                it.rewrite = (it.rewrite.isEmpty() ? "" : it.rewrite + "; ") + "for the theme “" + w[0] + "”";
                if (!ch.rewrite.contains(it)) {
                    ch.rewrite.add(it);
                }
                n++;
            }
        }
        if (n > 0) {
            ch.notes.add("The theme “" + w[1] + "” drew " + avg(g, w[1]) + " responses a post, “" + w[0] + "” "
                    + avg(g, w[0]) + ": its " + n + (n == 1 ? " post" : " posts") + " still to come will be about “" + w[0]
                    + "” instead.");
        }
    }

    static final String REWRITE_SYSTEM = "You rewrite one social media post for a small business. Keep every product name,"
            + " price, link and the WhatsApp chat link exactly as they are. Never make up facts, prices or reviews."
            + PlainEnglish.RULE + " Reply with the post only, no quotes, no prose around it.";

    /**
     * A post written again as the optimizer asked, or null when the brain's version isn't usable (empty, too long,
     * or a link, price or the WhatsApp link of the original lost).
     */
    public static String rewritten(Campaign c, Campaign.Item it, CampaignPlanner.Brain brain) {
        int most = CampaignPlanner.maxChars(it.network);
        String reply;
        try {
            reply = brain.ask(REWRITE_SYSTEM, c.brief.words() + "\n\nRewrite this " + CampaignRunner.shown(it.network)
                    + " post (at most " + most + " characters) " + it.rewrite + ":\n\n" + it.text, 900);
        } catch (RuntimeException e) {
            return null;
        }
        return checked(it.text, reply, most);
    }

    /**
     * The picture's headline and the line under it written again in standard English, as {headline, line}, or null
     * when the brain's reply isn't usable.
     */
    public static String[] plainHeadline(Campaign.Item it, CampaignPlanner.Brain brain) {
        String reply;
        try {
            reply = brain.ask("You rewrite the words on a social media picture for a small business." + PlainEnglish.RULE
                    + " Reply with two lines only: the headline (3 to 6 punchy words), then the line under it (at most 9 words).",
                    "Headline: " + it.headline + "\nLine under it: " + it.line, 200);
        } catch (RuntimeException e) {
            return null;
        }
        if (reply == null) {
            return null;
        }
        String[] l = reply.replaceAll("(?s)<think>.*?(</think>|$)", "").trim().split("\\s*\n+\\s*");
        if (l.length < 2) {
            return null;
        }
        String h = l[0].replaceAll("(?i)^headline:\\s*", "").replaceAll("^[\"“]|[\"”]$", "").trim();
        String u = l[1].replaceAll("(?i)^line( under it)?:\\s*", "").replaceAll("^[\"“]|[\"”]$", "").trim();
        if (h.isEmpty() || h.length() > 60 || u.length() > 90 || PlainEnglish.pidgin(h + " " + u)) {
            return null;
        }
        return new String[] {h, u};
    }

    /** The rewrite when it keeps every link and price of the original and fits; else null. */
    static String checked(String original, String reply, int most) {
        if (reply == null) {
            return null;
        }
        String t = reply.replaceAll("(?s)<think>.*?(</think>|$)", "").trim().replaceAll("^[\"“]|[\"”]$", "").trim();
        if (t.length() < 20 || t.length() > most || PlainEnglish.pidgin(t)) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://\\S+|(?:wa\\.me|chat\\.whatsapp\\.com)/\\S+|[$₦£€]\\s?\\d[\\d,.]*").matcher(original);
        while (m.find()) {
            String keep = m.group().replaceAll("[.,!?)]+$", "");
            if (!t.contains(keep)) {
                return null; // a link or a price would be lost
            }
        }
        if (SalesBot.madeUp(original, t)) {
            return null; // a price, amount or date the original never had
        }
        return t;
    }
}
