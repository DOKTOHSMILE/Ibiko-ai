package ai.ibiko.social.campaign;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Per-channel queue: for each network, the next posts waiting to go out and how much of today's daily limit is used.
 * A network's limit is {@link CampaignPlanner#MOST_PER_DAY} for each of its accounts. Pure Java.
 */
public final class ChannelQueue {
    private ChannelQueue() {
    }

    /** One network's lane. */
    public static final class Lane {
        public final String network;
        /** Posts today on this network: out already, or still due today. */
        public int today;
        public int limit;
        /** All posts still waiting, from now on; {@link #next} holds the first few. */
        public int waiting;
        public final List<Campaign.Item> next = new ArrayList<Campaign.Item>();
        final Set<String> accounts = new LinkedHashSet<String>();

        Lane(String network) {
            this.network = network;
        }

        public boolean full() {
            return limit > 0 && today >= limit;
        }

        public String todayLine() {
            return today + " of " + limit + " today" + (full() ? ": today's limit is reached; more wait for tomorrow." : "");
        }
    }

    static long dayStart(long now, TimeZone zone) {
        Calendar c = Calendar.getInstance(zone);
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** The lanes of running campaigns, busiest first; each shows at most {@code show} next posts. */
    public static List<Lane> of(List<Campaign> all, long now, TimeZone zone, int show) {
        long from = dayStart(now, zone), to = from + 24 * 3600_000L;
        Map<String, Lane> lanes = new LinkedHashMap<String, Lane>();
        List<Campaign.Item> waiting = new ArrayList<Campaign.Item>();
        for (Campaign c : all) {
            if (c.status != Campaign.Status.ACTIVE) {
                continue;
            }
            for (Campaign.Item it : c.items) {
                if (it.network.isEmpty() || it.state == Campaign.State.SKIPPED) {
                    continue;
                }
                Lane l = lanes.get(it.network);
                if (l == null) {
                    l = new Lane(it.network);
                    lanes.put(it.network, l);
                }
                l.accounts.add(it.account);
                long when = it.state == Campaign.State.POSTED && it.postedAt > 0 ? it.postedAt : it.at;
                if (when >= from && when < to && it.state != Campaign.State.FAILED) {
                    l.today++;
                }
                if (it.state == Campaign.State.PLANNED && it.at >= now) {
                    waiting.add(it);
                }
            }
        }
        waiting.sort((a, b) -> Long.compare(a.at, b.at));
        for (Campaign.Item it : waiting) {
            Lane l = lanes.get(it.network);
            l.waiting++;
            if (l.next.size() < show) {
                l.next.add(it);
            }
        }
        List<Lane> out = new ArrayList<Lane>();
        for (Lane l : lanes.values()) {
            l.limit = CampaignPlanner.MOST_PER_DAY * Math.max(1, l.accounts.size());
            if (l.waiting > 0 || l.today > 0) {
                out.add(l);
            }
        }
        out.sort((a, b) -> Integer.compare(b.waiting, a.waiting));
        return out;
    }
}
