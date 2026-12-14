package ai.ibiko.social.campaign;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The campaign's own controls, done on the campaign itself (no model needed, so they work offline and at once):
 * post the next one now, skip it, retry what failed, move the whole schedule, copy the campaign to run again, rename it,
 * and its posts as text to share or keep. Each says what it did, in words for the chat. Pure Java over {@link Campaign};
 * the caller saves and re-arms the runner.
 */
public final class CampaignControls {
    private CampaignControls() {
    }

    /** The next post waiting to go out, or null. */
    public static Campaign.Item next(Campaign c) {
        List<Campaign.Item> p = c.planned();
        return p.isEmpty() ? null : p.get(0);
    }

    /** Brings the next planned post forward to now; what was done, or null when nothing is waiting. */
    public static String postNextNow(Campaign c, long now) {
        Campaign.Item it = next(c);
        if (it == null) {
            return null;
        }
        it.at = now;
        return "The next post (" + network(it) + ": “" + CampaignRunner.firstWords(it.text, 8) + "…”) goes out now"
                + (c.status == Campaign.Status.ACTIVE ? "." : ", as soon as the campaign is running.");
    }

    /** Skips the next planned post (kept, marked skipped); what was done, or null. */
    public static String skipNext(Campaign c) {
        Campaign.Item it = next(c);
        if (it == null) {
            return null;
        }
        it.state = Campaign.State.SKIPPED;
        it.result = "Skipped by you";
        return "Skipped the next post (" + network(it) + ", " + when(it.at) + "). The others keep their times.";
    }

    /** Failed posts, back in line: each a quarter of an hour after the last, from {@code now}. How many. */
    public static int retryFailed(Campaign c, long now) {
        int n = 0;
        for (Campaign.Item it : c.items) {
            if (it.state == Campaign.State.FAILED) {
                it.state = Campaign.State.PLANNED;
                it.result = "";
                it.at = now + (++n) * 15 * 60_000L;
            }
        }
        return n;
    }

    /** How many posts failed. */
    public static int failed(Campaign c) {
        int n = 0;
        for (Campaign.Item it : c.items) {
            n += it.state == Campaign.State.FAILED ? 1 : 0;
        }
        return n;
    }

    /**
     * Moves every post still to go out by {@code by} milliseconds (later, or earlier when negative), never into the
     * past: a post that would land before {@code now} goes out a few minutes from now instead. How many moved.
     */
    public static int shift(Campaign c, long by, long now) {
        int n = 0;
        for (Campaign.Item it : c.items) {
            if (it.state == Campaign.State.PLANNED) {
                it.at = Math.max(now + 5 * 60_000L, it.at + by);
                // the campaign's posting hours still hold: a time moved outside them goes at the next opening
                java.util.TimeZone zone = java.util.TimeZone.getDefault();
                if (!CampaignPlanner.inWindow(it.at, zone, c.postFrom, c.postTo)) {
                    it.at = CampaignPlanner.nextOpen(it.at, zone, c.postFrom);
                }
                n++;
            }
        }
        if (c.startAt > 0) {
            c.startAt = Math.max(now, c.startAt + by);
        }
        return n;
    }

    /**
     * A copy to run again: the same brief, accounts, settings and themes, a new name, no posts yet (it is planned fresh,
     * from the lessons the first one taught). Starts as a draft, from {@code now}.
     */
    public static Campaign duplicate(Campaign c, long now) {
        Campaign copy = Campaign.of(c.json());
        copy.id = "c" + now;
        copy.name = (c.name.isEmpty() ? "Campaign" : c.name.replaceFirst("\\s*\\(again(?: \\d+)?\\)$", "")) + " (again)";
        copy.items.clear();
        copy.chat = "";
        copy.status = Campaign.Status.DRAFT;
        copy.deletedAt = 0; // a copy of an archived campaign is a live one
        copy.tunedAt = 0;
        copy.createdAt = now;
        copy.startAt = now;
        return copy;
    }

    /** A tidy name, or null when it isn't one. */
    public static String name(String asked) {
        String n = asked == null ? "" : asked.trim().replaceAll("\\s+", " ");
        return n.isEmpty() || n.length() > 60 ? null : n;
    }

    /** Every post with its time, network and state, as text to share or keep. */
    public static String export(Campaign c) {
        StringBuilder b = new StringBuilder(c.name.isEmpty() ? "Campaign" : c.name);
        b.append("\n").append(c.progress()).append("\n");
        List<Campaign.Item> all = new ArrayList<Campaign.Item>(c.items);
        all.sort((x, y) -> Long.compare(x.at, y.at));
        for (Campaign.Item it : all) {
            b.append("\n— ").append(when(it.at)).append(" · ").append(network(it)).append(" · ").append(state(it.state)).append("\n");
            b.append(it.text.trim()).append("\n");
            if (!it.url.isEmpty()) {
                b.append(it.url).append("\n");
            }
        }
        return b.toString().trim();
    }

    /** One line on where the campaign stands, for the Campaign sheet: "3 posted · 11 to go · next today 18:00". */
    public static String standing(Campaign c, long now) {
        Campaign.Item it = next(c);
        String nextAt = it == null ? "" : " · next " + when(it.at);
        return c.progress() + nextAt;
    }

    static String state(Campaign.State s) {
        switch (s) {
            case POSTED: return "posted";
            case FAILED: return "failed";
            case SKIPPED: return "skipped";
            default: return "planned";
        }
    }

    static String network(Campaign.Item it) {
        return CampaignRunner.shown(it.network);
    }

    static String when(long at) {
        return new SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(new Date(at));
    }

    /** "Post the next post now": the next planned post should go out, not have its time moved. */
    public static boolean postNowAsked(String text) {
        String t = norm(text);
        return t.matches("(?:please |can you |could you )?(?:post|send|publish|put)(?: the| my)? next(?: post| one)?(?: out)? now")
                || t.matches("(?:please )?(?:post|send|publish) (?:it|this|the next one) now")
                || t.matches("post now")
                || t.matches("(?:please )?(?:post|send|publish) the next(?: post| one)?");
    }

    /** "Show me the content and the media": the posts' words and pictures, not a claim that they are already listed. */
    public static boolean contentAsked(String text) {
        String t = norm(text);
        if (t.matches("(?:show(?: me)?|list|see)(?: the| all(?: the)?)? posts|the posts|posts")) {
            return true;
        }
        boolean show = t.matches("(?s).*(show|see|list|give|display|open).*");
        if (!show || t.matches("(?s).*\\b(how|why|when)\\b.*")
                || t.matches("(?s).*\\b(new|change|make|create|write|redraw|draw|add|edit|remove|replace|generate|design|better)\\b.*")) {
            // an order to make or change something goes to the studio, not a listing
            return false;
        }
        // "the list of post", "my post", "the pictures": singular, plural and the media words, never a post to write
        return t.matches("(?s).*\\b(content|media|posts|list of posts?|(?:my|the|all|each|every) posts?|pictures|photos|images|videos|clips)\\b.*")
                || t.matches("(?:show(?: me)?|see|list)(?: me)? the (?:pictures|photos|media|content)(?: and the (?:pictures|photos|media|content))?");
    }

    /** "How did my campaigns do today?": a count, not a lesson and not a change to the plan. */
    public static boolean howAsked(String text) {
        String t = norm(text);
        // "how are my campaigns doing?" stays a campaign report (it names them). This is only today's count, or the
        // campaign's own "how is it doing?"
        return t.matches("(?s).*how did\\b.*\\b(today|campaigns?)\\b.*")
                || t.matches("(?s).*how (?:are|is|have)\\b.*\\btoday\\b.*")
                || t.matches("(?s).*how.s it (going|doing).*")
                || t.equals("how is it doing")
                || t.matches("(?s)^status\\b.*");
    }

    /**
     * The one campaign a bare order means: the only one that is running, or the only one there is. Null when naming
     * one would be a guess (two are running).
     */
    public static Campaign theOne(List<Campaign> all) {
        Campaign running = null;
        int live = 0;
        Campaign only = null;
        for (Campaign c : all) {
            if (c.deletedAt != 0) {
                continue;
            }
            live++;
            only = c;
            if (c.status == Campaign.Status.ACTIVE) {
                if (running != null) {
                    return null;
                }
                running = c;
            }
        }
        return running != null ? running : live == 1 ? only : null;
    }

    /** The posts as the chat should show them: when, where, the words, and whether a picture is saved with each. */
    public static String listing(Campaign c) {
        if (c == null || c.items.isEmpty()) {
            return "No posts yet: the plan isn't made. Tell me about the campaign and I'll plan it.";
        }
        StringBuilder b = new StringBuilder();
        b.append(c.name == null || c.name.isEmpty() ? "Campaign" : c.name).append("\n").append(c.progress()).append("\n");
        List<Campaign.Item> all = new ArrayList<Campaign.Item>(c.items);
        all.sort((x, y) -> Long.compare(x.at, y.at));
        int shown = 0;
        boolean comingShown = false;
        long now = System.currentTimeMillis();
        for (Campaign.Item it : all) {
            if (shown == 24) {
                b.append("\n… and ").append(all.size() - shown).append(" more. Open the campaign to see every post.\n");
                break;
            }
            shown++;
            if (!comingShown && it.state != Campaign.State.POSTED && it.at >= now) {
                b.append("\nComing up:");
                comingShown = true;
            }
            b.append("\n— ").append(when(it.at)).append(" · ").append(network(it)).append(" · ").append(state(it.state));
            if (it.theme != null && !it.theme.trim().isEmpty()) {
                b.append(" · ").append(it.theme.trim());
            }
            b.append("\n").append(it.text == null ? "" : it.text.trim());
            boolean file = it.imagePath != null && !it.imagePath.isEmpty();
            b.append(file ? "\n(picture with this post)" : "\n(no picture saved with this post yet)");
            if (it.url != null && !it.url.isEmpty()) {
                b.append("\n[Open the post on ").append(network(it)).append("](").append(it.url).append(")");
            }
            b.append("\n");
        }
        return b.toString().trim();
    }

    /** Picture files actually on disk, earliest post first, at most {@code most}. */
    public static List<String> pictures(Campaign c, int most) {
        List<String> out = new ArrayList<String>();
        if (c == null || most <= 0) {
            return out;
        }
        List<Campaign.Item> all = new ArrayList<Campaign.Item>(c.items);
        all.sort((x, y) -> Long.compare(x.at, y.at));
        for (Campaign.Item it : all) {
            if (it.imagePath != null && !it.imagePath.isEmpty() && new java.io.File(it.imagePath).isFile()) {
                out.add(it.imagePath);
                if (out.size() >= most) {
                    break;
                }
            }
        }
        return out;
    }

    private static String norm(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT).replaceAll("[.!?]+$", "").replaceAll("\\s+", " ");
    }
}
