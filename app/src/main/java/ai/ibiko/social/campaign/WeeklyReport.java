package ai.ibiko.social.campaign;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The week in one picture, to keep or send to a client or partner: posts out, views, reactions, comments, new leads, the
 * best post and the best time of day, each campaign's line. Built as one HTML page (drawn to a 1080 x 1350 picture by
 * {@link CampaignImage}); pure Java, so the numbers are tested without a phone.
 */
public final class WeeklyReport {
    private WeeklyReport() {
    }

    public static final int WIDTH = 1080, HEIGHT = 1350;
    static final long WEEK_MS = 7 * 86_400_000L;

    /** The week's numbers. */
    public static final class Week {
        public int posts, views, reactions, talk, leads, failed;
        public long from, to;
        public Campaign.Item best;
        public Campaign bestOf;
        public int bestScore;
        public int bestHour = -1;
        public final List<String[]> campaigns = new ArrayList<String[]>(); // {name, posts out, response}
        /** The week before, for the change on each number; null on that week itself. */
        public Week before;
    }

    /** This week's numbers, with last week's beside them. */
    public static Week of(List<Campaign> all, List<Lead> leads, Results r, long now, TimeZone zone) {
        Week w = span(all, leads, r, now, zone);
        w.before = span(all, leads, r, now - WEEK_MS, zone);
        return w;
    }

    /**
     * The business the week's picture is labelled with: the one whose campaigns (live or archived) posted most in the
     * week, the latest post breaking a tie; "" when nothing posted.
     */
    public static String business(List<Campaign> all, long now) {
        java.util.Map<String, int[]> posted = new java.util.LinkedHashMap<String, int[]>();
        java.util.Map<String, Long> latest = new java.util.HashMap<String, Long>();
        for (Campaign c : all) {
            String b = c.brief == null || c.brief.business == null ? "" : c.brief.business.trim();
            if (b.isEmpty()) {
                continue;
            }
            for (Campaign.Item it : c.items) {
                if (it.state == Campaign.State.POSTED && it.at >= now - WEEK_MS && it.at <= now) {
                    posted.computeIfAbsent(b, k -> new int[1])[0]++;
                    latest.merge(b, it.at, Math::max);
                }
            }
        }
        String best = "";
        for (java.util.Map.Entry<String, int[]> e : posted.entrySet()) {
            int n = e.getValue()[0];
            int top = best.isEmpty() ? -1 : posted.get(best)[0];
            if (n > top || n == top && latest.get(e.getKey()) > latest.get(best)) {
                best = e.getKey();
            }
        }
        return best;
    }

    /**
     * The change from last week, as shown beside a number: "▲ 25%", "▼ 10%", "new" when last week had none, "" when
     * neither week had any or it held steady.
     */
    public static String change(int now, int before) {
        if (now == before) {
            return "";
        }
        if (before <= 0) {
            return "new";
        }
        long pct = Math.round((now - before) * 100.0 / before);
        return pct == 0 ? "" : (pct > 0 ? "\u25B2 " : "\u25BC ") + Math.abs(pct) + "%";
    }

    private static Week span(List<Campaign> all, List<Lead> leads, Results r, long now, TimeZone zone) {
        Week w = new Week();
        w.to = now;
        w.from = now - WEEK_MS;
        int[] hourScore = new int[24], hourPosts = new int[24];
        Calendar cal = Calendar.getInstance(zone);
        for (Campaign c : all) {
            int out = 0, response = 0;
            for (Campaign.Item it : c.items) {
                if (it.at < w.from || it.at > now) {
                    continue;
                }
                if (it.state == Campaign.State.FAILED) {
                    w.failed++;
                }
                if (it.state != Campaign.State.POSTED) {
                    continue;
                }
                out++;
                Results.Count n = r == null ? null : r.of(it.id);
                int score = n == null ? 0 : n.score();
                w.views = (int) Math.min(Integer.MAX_VALUE, (long) w.views + (n == null ? 0 : n.views));
                w.reactions += n == null ? 0 : n.reactions;
                w.talk += n == null ? 0 : n.talk;
                response += n == null ? 0 : n.reactions + n.talk;
                if (score > w.bestScore) {
                    w.bestScore = score;
                    w.best = it;
                    w.bestOf = c;
                }
                cal.setTimeInMillis(it.at);
                hourScore[cal.get(Calendar.HOUR_OF_DAY)] += score;
                hourPosts[cal.get(Calendar.HOUR_OF_DAY)]++;
            }
            w.posts += out;
            if (out > 0) {
                w.campaigns.add(new String[]{c.name.isEmpty() ? "Campaign" : c.name, String.valueOf(out), String.valueOf(response)});
            }
        }
        double top = 0;
        for (int h = 0; h < 24; h++) {
            if (hourPosts[h] > 0 && (double) hourScore[h] / hourPosts[h] > top) {
                top = (double) hourScore[h] / hourPosts[h];
                w.bestHour = h;
            }
        }
        for (Lead l : leads) {
            w.leads += l.at >= w.from && l.at <= now && l.kind == Lead.Kind.LEAD ? 1 : 0;
        }
        return w;
    }

    static String esc(String s) {
        return (s == null ? "" : s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** The report page; {@code business} heads it ("" for none). */
    public static String html(Week w, String business, TimeZone zone) {
        SimpleDateFormat d = new SimpleDateFormat("d MMM", Locale.getDefault());
        d.setTimeZone(zone);
        StringBuilder s = new StringBuilder("<!doctype html><html><head><meta charset='utf-8'><style>")
                .append("*{box-sizing:border-box;margin:0}body{width:1080px;height:1350px;background:#14121f;color:#f4f2ff;")
                .append("font-family:sans-serif;padding:56px 60px;display:flex;flex-direction:column;gap:26px}")
                .append("h1{font-size:64px;line-height:1.1}.sub{font-size:30px;color:#a9a3c9;margin-top:10px}")
                .append(".tiles{display:grid;grid-template-columns:repeat(3,1fr);gap:20px}")
                .append(".t{background:#221f35;border-radius:28px;padding:22px 26px}.n{font-size:54px;font-weight:700}")
                .append(".l{font-size:26px;color:#a9a3c9;margin-top:6px}.card{background:#221f35;border-radius:28px;padding:26px 30px}")
                .append(".h{font-size:26px;color:#8f7cff;font-weight:700;margin-bottom:12px}.b{font-size:30px;line-height:1.3}")
                .append(".row{display:flex;justify-content:space-between;font-size:28px;padding:8px 0;border-bottom:1px solid #2f2b48;gap:20px}.row span:first-child{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.row span:last-child{white-space:nowrap}")
                .append("</style></head><body><div><h1>").append(esc(business.isEmpty() ? "Your week in marketing" : business + " · your week"))
                .append("</h1><div class='sub'>").append(esc(d.format(new Date(w.from)) + " – " + d.format(new Date(w.to))
                        + (w.before != null && w.before.posts > 0 ? " · arrows compare with the week before" : "")))
                .append("</div></div><div class='tiles'>");
        Week b = w.before;
        String[][] tiles = {{String.valueOf(w.posts), "posts out", b == null ? "" : change(w.posts, b.posts)},
                {String.format(Locale.US, "%,d", w.views), "views", b == null ? "" : change(w.views, b.views)},
                {String.valueOf(w.reactions), "reactions", b == null ? "" : change(w.reactions, b.reactions)},
                {String.valueOf(w.talk), "comments & shares", b == null ? "" : change(w.talk, b.talk)},
                {String.valueOf(w.leads), "new leads", b == null ? "" : change(w.leads, b.leads)},
                {String.valueOf(w.failed), "didn't go out", ""}};
        for (String[] t : tiles) {
            String color = t[2].startsWith("\u25BC") ? "#ff8a8a" : "#7ee0a5";
            s.append("<div class='t'><div class='n'>").append(esc(t[0]));
            if (!t[2].isEmpty()) {
                s.append(" <span style='font-size:26px;font-weight:600;color:").append(color).append("'>").append(esc(t[2])).append("</span>");
            }
            s.append("</div><div class='l'>").append(esc(t[1])).append("</div></div>");
        }

        s.append("</div>");
        if (w.best != null) {
            s.append("<div class='card'><div class='h'>Best post</div><div class='b'>“")
                    .append(esc(CampaignRunner.firstWords(w.best.text, 16))).append("…”</div><div class='l'>")
                    .append(esc(CampaignRunner.shown(w.best.network) + " · " + w.bestScore + " points"))
                    .append("</div></div>");
        }
        if (w.bestHour >= 0 && w.bestScore > 0) {
            s.append("<div class='card'><div class='h'>Best time</div><div class='b'>The ").append(CampaignBest.partOf(w.bestHour))
                    .append(", around ").append(String.format(Locale.US, "%02d:00", w.bestHour)).append("</div></div>");
        }
        if (!w.campaigns.isEmpty()) {
            s.append("<div class='card'><div class='h'>Campaigns</div>");
            for (int i = 0; i < w.campaigns.size() && i < 3; i++) {
                String[] c = w.campaigns.get(i);
                s.append("<div class='row'><span>").append(esc(c[0])).append("</span><span>").append(c[1]).append(" posts · ")
                        .append(c[2]).append(" responses</span></div>");
            }
            s.append("</div>");
        }
        return s.append("</body></html>").toString();
    }
}
