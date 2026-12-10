package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * The posts that did best across every campaign, to use again: posted once more in their campaign, or written afresh
 * in its chat. Pure Java, so the ranking and the copy are tested without a phone.
 */
public final class BestPosts {
    private BestPosts() {
    }

    /** One post that did well, with the campaign it came from. */
    public static final class Pick {
        public final Campaign campaign;
        public final Campaign.Item item;
        public final int score, views;

        Pick(Campaign campaign, Campaign.Item item, int score, int views) {
            this.campaign = campaign;
            this.item = item;
            this.score = score;
            this.views = views;
        }

        /** "12 points · 900 views", as shown. */
        public String shown() {
            return score + " points" + (views > 0 ? String.format(java.util.Locale.US, " \u00B7 %,d views", views) : "");
        }
    }

    /** The {@code most} posts out with the best response (views, reactions and comments), best first. */
    public static List<Pick> top(List<Campaign> all, Results r, int most) {
        List<Pick> out = new ArrayList<Pick>();
        if (r == null) {
            return out;
        }
        for (Campaign c : all) {
            for (Campaign.Item it : c.items) {
                Results.Count n = it.state == Campaign.State.POSTED ? r.of(it.id) : null;
                if (n != null && (n.score() > 0 || n.views > 0)) {
                    out.add(new Pick(c, it, n.score(), n.views));
                }
            }
        }
        out.sort((a, b) -> a.score != b.score ? Integer.compare(b.score, a.score) : Integer.compare(b.views, a.views));
        return out.size() > most ? new ArrayList<Pick>(out.subList(0, most)) : out;
    }

    /**
     * The same post again, to go out at the hour of day the first one did (the next such hour, at least an hour from
     * now): its words, picture and format, as a new post still to go.
     */
    public static Campaign.Item again(Campaign.Item it, long now, TimeZone zone) {
        Campaign.Item n = new Campaign.Item();
        n.id = it.id + "-again-" + now;
        n.account = it.account;
        n.network = it.network;
        n.text = it.text;
        n.imageHtml = it.imageHtml;
        n.imagePath = it.imagePath;
        n.theme = it.theme;
        n.headline = it.headline;
        n.line = it.line;
        n.design = it.design;
        n.seed = it.seed;
        n.designed = it.designed;
        n.product = it.product;
        n.own = it.own;
        n.style = it.style;
        n.format = it.format;
        n.photos.addAll(it.photos);
        n.state = Campaign.State.PLANNED;
        Calendar then = Calendar.getInstance(zone);
        then.setTimeInMillis(it.at);
        Calendar at = Calendar.getInstance(zone);
        at.setTimeInMillis(now);
        at.set(Calendar.HOUR_OF_DAY, then.get(Calendar.HOUR_OF_DAY));
        at.set(Calendar.MINUTE, then.get(Calendar.MINUTE));
        at.set(Calendar.SECOND, 0);
        at.set(Calendar.MILLISECOND, 0);
        while (at.getTimeInMillis() < now + 3_600_000L) {
            at.add(Calendar.DAY_OF_MONTH, 1);
        }
        n.at = at.getTimeInMillis();
        return n;
    }

    /** Puts {@code it} again into {@code c}, in time order; a finished campaign runs again for it. */
    public static Campaign.Item postAgain(Campaign c, Campaign.Item it, long now, TimeZone zone) {
        Campaign.Item n = again(it, now, zone);
        c.items.add(n);
        c.items.sort((x, y) -> Long.compare(x.at, y.at));
        if (c.status == Campaign.Status.DONE) {
            c.status = Campaign.Status.ACTIVE;
        }
        return n;
    }

    /** The request for the campaign's chat: a fresh version of a post that did well, added to the plan. */
    public static String newVersion(Pick p) {
        return "Write a fresh version of this " + CampaignRunner.shown(p.item.network) + " post, which did well ("
                + p.shown() + "): “" + CampaignRunner.firstWords(p.item.text, 60) + "”. Keep what worked,"
                + " change the opening and the words, and add it to the plan.";
    }
}
