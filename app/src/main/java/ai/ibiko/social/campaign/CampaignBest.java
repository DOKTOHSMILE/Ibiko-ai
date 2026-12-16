package ai.ibiko.social.campaign;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * What worked best in a campaign so far: its best post (by response: reactions, comments and shares worth three, then
 * views) and the time of day its posts did best. Pure Java over the campaign and its counts.
 */
public final class CampaignBest {
    private CampaignBest() {
    }

    /** Posts out before a best time is named: fewer say nothing. */
    static final int MIN_FOR_TIME = 3;

    public static final class Found {
        /** The best post, or null when none has had a response yet. */
        public Campaign.Item post;
        public int score, views;
        /** The best part of the day ("morning", "afternoon", "evening", "night") and its hour, or "" when not known yet. */
        public String part = "";
        public int hour = -1;
    }

    static String partOf(int hour) {
        return hour < 5 ? "night" : hour < 12 ? "morning" : hour < 17 ? "afternoon" : hour < 21 ? "evening" : "night";
    }

    public static Found of(Campaign c, Results r, TimeZone zone) {
        Found f = new Found();
        int[] hourScore = new int[24];
        int[] hourPosts = new int[24];
        int out = 0;
        Calendar cal = Calendar.getInstance(zone);
        for (Campaign.Item it : c.items) {
            if (it.state != Campaign.State.POSTED) {
                continue;
            }
            out++;
            Results.Count n = r == null ? null : r.of(it.id);
            int score = n == null ? 0 : n.score(), views = n == null ? 0 : n.views;
            if (score + views > 0 && (f.post == null || score > f.score || (score == f.score && views > f.views))) {
                f.post = it;
                f.score = score;
                f.views = views;
            }
            cal.setTimeInMillis(it.at);
            int h = cal.get(Calendar.HOUR_OF_DAY);
            hourScore[h] += score * 10 + Math.min(views, 1000) / 100; // response first, views break ties
            hourPosts[h]++;
        }
        if (out >= MIN_FOR_TIME) {
            double best = 0;
            for (int h = 0; h < 24; h++) {
                if (hourPosts[h] > 0 && (double) hourScore[h] / hourPosts[h] > best) {
                    best = (double) hourScore[h] / hourPosts[h];
                    f.hour = h;
                }
            }
            if (f.hour >= 0) {
                f.part = partOf(f.hour);
            }
        }
        return f;
    }

    /**
     * The request for the next campaign, built on this one: same business and offer, what did best (its best post, its
     * best time, its networks) kept, the lessons carried. Goes in the chat's box for the owner to change and send.
     */
    public static String followUp(Campaign c, Results r, TimeZone zone) {
        Found f = of(c, r, zone);
        java.util.LinkedHashSet<String> nets = new java.util.LinkedHashSet<String>();
        for (Campaign.Item it : c.items) {
            if (!it.network.isEmpty()) {
                nets.add(CampaignRunner.shown(it.network));
            }
        }
        StringBuilder s = new StringBuilder("Plan a marketing campaign for my business: ");
        s.append(c.brief.business.isEmpty() ? (c.name.isEmpty() ? "the same business" : c.name) : c.brief.business);
        if (!c.brief.offer.isEmpty()) {
            s.append(". Offer: ").append(c.brief.offer);
        }
        s.append(". A follow-up to \u201c").append(c.name.isEmpty() ? "my last campaign" : c.name).append("\u201d, ").append(c.days)
                .append(" days, on ").append(String.join(", ", nets.isEmpty() ? java.util.Collections.singleton("the same networks") : nets));
        if (f.post != null) {
            s.append(". Its best post was \u201c").append(CampaignRunner.firstWords(f.post.text, 12))
                    .append("\u2026\u201d: write more in that style");
        }
        if (f.hour >= 0) {
            s.append(". Post mostly in the ").append(f.part).append(", around ").append(String.format(Locale.US, "%02d:00", f.hour));
        }
        if (c.mixed) {
            s.append(". Mix short videos and pictures");
        } else if (c.clips) {
            s.append(". Make the posts short videos");
        }
        return s.append(".").toString();
    }

    /** In words, for the campaign's page; "" when there's nothing to say yet. */
    public static String words(Campaign c, Results r, TimeZone zone) {
        Found f = of(c, r, zone);
        StringBuilder s = new StringBuilder();
        if (f.post != null) {
            SimpleDateFormat when = new SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault());
            when.setTimeZone(zone);
            s.append("Best post: “").append(CampaignRunner.firstWords(f.post.text, 10)).append("…” on ")
                    .append(CampaignRunner.shown(f.post.network)).append(", ").append(when.format(new Date(f.post.at)))
                    .append(" · ").append(f.score).append(f.score == 1 ? " point" : " points")
                    .append(f.views > 0 ? ", " + f.views + " views" : "").append('.');
        }
        if (f.hour >= 0) {
            s.append(s.length() > 0 ? "\n" : "").append("Best time: the ").append(f.part).append(", around ")
                    .append(String.format(Locale.US, "%02d:00", f.hour)).append('.')
                    .append(c.optimize ? " Posts still to go move toward it as more results come in." : "");
        }
        return s.toString();
    }

    /** One post that drew people in: WhatsApp chats it started, sales put down to it, and response on the network. */
    public static final class Winner {
        public Campaign.Item post;
        public int chats, sales, score, views;
        /** What it was made of, in a few words: "video, Highlife at 104 beats a minute, style B". */
        public String made = "";

        int rank() {
            return sales * 100 + chats * 20 + score * 2 + Math.min(views, 1000) / 100;
        }
    }

    /** The posts that drew most, best first (at most {@code most}); only ones with a chat, a sale or a response. */
    public static java.util.List<Winner> winners(Campaign c, Results r, java.util.List<Funnel.Chat> chats,
            java.util.List<Sales.Sale> sales, int most) {
        java.util.List<Winner> out = new java.util.ArrayList<Winner>();
        for (Campaign.Item it : c.items) {
            if (it.state != Campaign.State.POSTED) {
                continue;
            }
            Winner w = new Winner();
            w.post = it;
            for (int i = 0; chats != null && i < chats.size(); i++) {
                w.chats += it.id.equals(chats.get(i).item) ? 1 : 0;
            }
            for (int i = 0; sales != null && i < sales.size(); i++) {
                w.sales += it.id.equals(sales.get(i).item) ? 1 : 0;
            }
            Results.Count n = r == null ? null : r.of(it.id);
            w.score = n == null ? 0 : n.score();
            w.views = n == null ? 0 : n.views;
            if (w.rank() > 0) {
                w.made = made(c, it);
                out.add(w);
            }
        }
        java.util.Collections.sort(out, (a, b) -> Integer.compare(b.rank(), a.rank()));
        return out.size() > most ? new java.util.ArrayList<Winner>(out.subList(0, most)) : out;
    }

    /** What a post was made of: its format, its music (for a video) and its writing style. */
    static String made(Campaign c, Campaign.Item it) {
        java.util.List<String> parts = new java.util.ArrayList<String>();
        String format = c.formatOf(it);
        boolean video = Campaign.FORMAT_VIDEO.equals(format);
        parts.add(video ? "video" : Campaign.FORMAT_TEXT.equals(format) ? "words only" : it.own ? "your own picture" : "picture");
        if (video && !it.story.isEmpty()) {
            VideoPlan plan = VideoPlan.read(it.story);
            if (plan != null && plan.sound.contains("\"instruments\"")) {
                parts.add("its own composed music");
            } else if (plan != null && !plan.groove.isEmpty()) {
                parts.add(plan.groove + (plan.tempo > 0 ? " at " + plan.tempo + " beats a minute" : ""));
            }
        }
        if (!it.style.isEmpty()) {
            parts.add("B".equals(it.style) ? "story style" : "question style");
        }
        return String.join(", ", parts);
    }

    /** The winners in words, for the campaign's page; "" when no post has drawn anyone yet. */
    public static String selling(java.util.List<Winner> ws) {
        StringBuilder s = new StringBuilder();
        for (Winner w : ws) {
            java.util.List<String> did = new java.util.ArrayList<String>();
            if (w.sales > 0) {
                did.add(w.sales + (w.sales == 1 ? " sale" : " sales"));
            }
            if (w.chats > 0) {
                did.add(w.chats + (w.chats == 1 ? " WhatsApp chat" : " WhatsApp chats"));
            }
            if (w.score > 0) {
                did.add(w.score + (w.score == 1 ? " point" : " points"));
            }
            if (did.isEmpty() && w.views > 0) {
                did.add(w.views + " views");
            }
            s.append(s.length() > 0 ? "\n" : "").append(w.post.code()).append(" on ").append(CampaignRunner.shown(w.post.network))
                    .append(" (").append(w.made).append("): ").append(String.join(", ", did)).append('.');
        }
        return s.toString();
    }

    /** The request for a new campaign built on one post that worked: its words' angle, its format and its music. */
    public static String reuse(Campaign c, Winner w) {
        StringBuilder s = new StringBuilder("Plan a marketing campaign for my business: ");
        s.append(c.brief.business.isEmpty() ? (c.name.isEmpty() ? "the same business" : c.name) : c.brief.business);
        if (!c.brief.offer.isEmpty()) {
            s.append(". Offer: ").append(c.brief.offer);
        }
        s.append(". Build it on my post ").append(w.post.code()).append(" on ").append(CampaignRunner.shown(w.post.network))
                .append(", which drew the most people: \u201c").append(CampaignRunner.firstWords(w.post.text, 25)).append("\u2026\u201d");
        s.append(". Keep what made it work: ").append(w.made);
        if (Campaign.FORMAT_VIDEO.equals(c.formatOf(w.post))) {
            s.append(". Make the posts short videos with music in the same spirit");
        }
        return s.append(".").toString();
    }
}
