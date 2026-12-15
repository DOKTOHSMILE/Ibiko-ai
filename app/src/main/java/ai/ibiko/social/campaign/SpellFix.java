package ai.ibiko.social.campaign;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mistakes in a campaign's posts, fixed after it's made: a word replaced in every post still to go (a misspelt
 * business name), or the AI correcting spelling and typos only. Posts already out stay as they are.
 */
public final class SpellFix {
    private SpellFix() {
    }

    public static final String SYSTEM = "You correct spelling mistakes and obvious typos in a small business's social"
            + " media post. Change nothing else: keep the wording, tone, emojis, line breaks, hashtags, @names, links,"
            + " prices, numbers, phone numbers and the business's name exactly as they are, and keep Nigerian Pidgin"
            + " and local words. Reply with the corrected post only, no notes.";

    /** True for a post that may still change (not out yet, not the owner's own words). */
    static boolean open(Campaign.Item it) {
        return (it.state == Campaign.State.PLANNED || it.state == Campaign.State.FAILED || ContentCalendar.held(it)) && !it.own;
    }

    /** Replaces {@code from} with {@code to} (whole words, any case) in every post still to go; the posts changed. */
    public static int replace(Campaign c, String from, String to) {
        return replace(c, from, to, null);
    }

    /** As above; posts whose picture words changed are added to {@code redraw}. */
    public static int replace(Campaign c, String from, String to, List<Campaign.Item> redraw) {
        String f = from == null ? "" : from.trim();
        if (f.isEmpty() || f.equals(to == null ? "" : to.trim())) {
            return 0;
        }
        Pattern p = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])" + Pattern.quote(f) + "(?![\\p{L}\\p{N}])");
        String t = Matcher.quoteReplacement(to == null ? "" : to.trim());
        int n = 0;
        for (Campaign.Item it : c.items) {
            if (!open(it)) {
                continue;
            }
            String text = p.matcher(it.text).replaceAll(t), head = p.matcher(it.headline).replaceAll(t), line = p.matcher(it.line).replaceAll(t);
            if (!text.equals(it.text) || !head.equals(it.headline) || !line.equals(it.line)) {
                if (redraw != null && (!head.equals(it.headline) || !line.equals(it.line))) {
                    redraw.add(it);
                }
                it.text = text;
                it.headline = head;
                it.line = line;
                n++;
            }
        }
        return n;
    }

    private static final Pattern KEEP = Pattern.compile("https?://\\S+|(?:wa\\.me|t\\.me)/\\S+|[@#][\\w.]+|[₦$£€]\\s?\\d[\\d,.]*|\\+?\\d[\\d ,.-]*\\d|\\d");

    /** The AI's spelling fix of {@code text}, or the text as it was when the answer changed more than spelling. */
    public static String fix(CampaignPlanner.Brain brain, String text) {
        if (text == null || text.trim().isEmpty() || brain == null) {
            return text;
        }
        String got;
        try {
            got = brain.ask(SYSTEM, text, Math.min(3000, text.length() + 400));
        } catch (RuntimeException e) {
            return text;
        }
        return safe(text, got);
    }

    /** {@code fixed} when it only fixed spelling: the links, prices, numbers and tags all still there, length close. */
    static String safe(String original, String fixed) {
        if (fixed == null) {
            return original;
        }
        String f = fixed.trim().replaceAll("^```\\w*\\s*|\\s*```$", "").trim();
        if (f.isEmpty() || Math.abs(f.length() - original.trim().length()) > Math.max(12, original.length() / 8)) {
            return original;
        }
        Matcher m = KEEP.matcher(original);
        while (m.find()) {
            if (!f.contains(m.group())) {
                return original;
            }
        }
        return f;
    }

    /** Fixes spelling in every post still to go; the posts changed. */
    public static int fixAll(Campaign c, CampaignPlanner.Brain brain, List<Campaign.Item> redraw) {
        int n = 0;
        for (Campaign.Item it : c.items) {
            if (!open(it)) {
                continue;
            }
            String text = fix(brain, it.text);
            String head = it.headline.trim().isEmpty() ? it.headline : fix(brain, it.headline);
            String line = it.line.trim().isEmpty() ? it.line : fix(brain, it.line);
            if (!text.equals(it.text) || !head.equals(it.headline) || !line.equals(it.line)) {
                if (redraw != null && (!head.equals(it.headline) || !line.equals(it.line))) {
                    redraw.add(it); // its picture shows the old words
                }
                it.text = text;
                it.headline = head;
                it.line = line;
                n++;
            }
        }
        return n;
    }

    /** Draws these posts' pictures again with their fixed words (as a new logo does). */
    public static void redraw(Campaign c, List<Campaign.Item> items) {
        for (Campaign.Item it : items) {
            it.designed = false;
            it.imageHtml = CampaignPlanner.picture(c, it, it.product.isEmpty() ? "" : Catalog.PHOTO + Catalog.safe(it.product));
            it.imagePath = "";
        }
    }
}
