package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The media library and the results list, worked out from the campaigns. Pure Java.
 * <ul>
 * <li>Media: every picture and video the campaigns hold (the owner's own, the ones drawn for posts, the ones waiting in a
 * pool), once each, newest campaign first, with where each one is used.</li>
 * <li>Results: every post that went out, best first by its score (a comment or share counts three), with its numbers
 * and its link.</li>
 * </ul>
 */
public final class Library {
    /** One file and the posts that use it. */
    public static final class Media {
        public final String path;
        public final List<String> usedBy = new ArrayList<String>();
        /** The campaign it came from first. */
        public String campaign = "";

        Media(String path) {
            this.path = path;
        }
    }

    /** One post that went out, with its campaign and numbers. */
    public static final class Row {
        public final Campaign campaign;
        public final Campaign.Item item;
        public final Results.Count count;

        Row(Campaign campaign, Campaign.Item item, Results.Count count) {
            this.campaign = campaign;
            this.item = item;
            this.count = count;
        }
    }

    private Library() {
    }

    /** Every file in the campaigns (paths that exist, as {@code exists} says), each once. */
    public static List<Media> media(List<Campaign> campaigns, java.util.function.Predicate<String> exists) {
        return media(campaigns, exists, null);
    }

    /** As above, with each post's made video too ({@code video}: its file's path, or null when it isn't made). */
    public static List<Media> media(List<Campaign> campaigns, java.util.function.Predicate<String> exists,
            java.util.function.BiFunction<Campaign, Campaign.Item, String> video) {
        Map<String, Media> out = new LinkedHashMap<String, Media>();
        List<Campaign> newest = new ArrayList<Campaign>(campaigns);
        newest.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));
        for (Campaign c : newest) {
            for (Campaign.Item it : c.items) {
                if (video != null) {
                    add(out, c, video.apply(c, it), c.name + ": " + CampaignRunner.shown(it.network) + " " + it.code(), exists);
                }
                add(out, c, it.imagePath, c.name + ": " + CampaignRunner.shown(it.network) + " " + it.code(), exists);
                for (String p : it.photos) {
                    add(out, c, p, c.name + ": " + CampaignRunner.shown(it.network) + " " + it.code(), exists);
                }
            }
            for (String p : c.media) {
                add(out, c, p, c.name + ": waiting for the next post", exists);
            }
        }
        return new ArrayList<Media>(out.values());
    }

    private static void add(Map<String, Media> out, Campaign c, String path, String use,
            java.util.function.Predicate<String> exists) {
        if (path == null || path.isEmpty() || !exists.test(path)) {
            return;
        }
        Media m = out.get(path);
        if (m == null) {
            m = new Media(path);
            m.campaign = c.id;
            out.put(path, m);
        }
        if (!m.usedBy.contains(use)) {
            m.usedBy.add(use);
        }
    }

    /** Every post that went out (not handed over to share by hand), best first; ties newest first. */
    public static List<Row> results(List<Campaign> campaigns, Results results) {
        return results(campaigns, results::of);
    }

    /** As above, each post's numbers from {@code counts}. */
    static List<Row> results(List<Campaign> campaigns, java.util.function.Function<String, Results.Count> counts) {
        List<Row> out = new ArrayList<Row>();
        for (Campaign c : campaigns) {
            for (Campaign.Item it : c.items) {
                if (it.state == Campaign.State.POSTED && !it.handoff) {
                    out.add(new Row(c, it, counts.apply(it.id)));
                }
            }
        }
        out.sort((a, b) -> a.count.score() != b.count.score() ? Integer.compare(b.count.score(), a.count.score())
                : Long.compare(b.item.at, a.item.at));
        return out;
    }
}
