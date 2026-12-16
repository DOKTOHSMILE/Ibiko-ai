package ai.ibiko.social.campaign;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/**
 * One post's facts for the top of its menu, each a {label, value} pair: where it went and from which account, its
 * state, when it went out (and how late), its link, the campaign, product, theme, format, style and what happened.
 * Pure Java.
 */
public final class PostDetails {
    private PostDetails() {
    }

    public static List<String[]> of(Campaign c, Campaign.Item it, String account, String product, TimeZone zone) {
        List<String[]> out = new ArrayList<String[]>();
        DateFormat df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        df.setTimeZone(zone);
        String where = CampaignRunner.shown(it.network) + (account == null || account.trim().isEmpty() ? "" : " · " + account.trim());
        out.add(new String[] {"Where", where});
        out.add(new String[] {"State", state(it)});
        if (it.state == Campaign.State.POSTED && it.postedAt > 0) {
            String late = late(it);
            out.add(new String[] {"Went out", df.format(new Date(it.postedAt)) + (late.isEmpty() ? "" : " (" + late + ")")});
        } else {
            out.add(new String[] {it.state == Campaign.State.POSTED ? "Went out" : "Planned for", df.format(new Date(it.at))});
        }
        if (it.state == Campaign.State.POSTED && !it.handoff) {
            out.add(new String[] {"Link", it.url.isEmpty() ? "Not found yet: tap “Open the post” and Ibiko looks for it" : it.url});
        }
        out.add(new String[] {"Campaign", c.name});
        if (product != null && !product.trim().isEmpty()) {
            out.add(new String[] {"Product", product.trim()});
        }
        if (!it.theme.trim().isEmpty()) {
            out.add(new String[] {"Theme", it.theme.trim()});
        }
        String format = c.formatOf(it);
        out.add(new String[] {"Format", (format.isEmpty() ? "Picture" : Character.toUpperCase(format.charAt(0)) + format.substring(1))
                + (it.photos.isEmpty() ? "" : ", " + it.photos.size() + " added photo" + (it.photos.size() == 1 ? "" : "s"))});
        if (!it.style.isEmpty()) {
            out.add(new String[] {"Test", "Writing style " + it.style});
        }
        out.add(new String[] {"Words", it.text.length() + " characters"});
        String said = it.result.trim();
        if (!said.isEmpty()) {
            out.add(new String[] {"What happened", said.length() > 220 ? said.substring(0, 220) + "…" : said});
        }
        return out;
    }

    /** "Posted and checked", "Posted, not confirmed yet", "Planned", "Failed"… */
    static String state(Campaign.Item it) {
        switch (it.state) {
            case POSTED:
                if (it.handoff) {
                    return it.shared ? "Shared by you" : "Waiting for you to share it";
                }
                return it.checked == 1 ? "Posted and checked" : it.checked == -1 ? "Posted, but not found on the profile"
                        : "Posted, not confirmed yet";
            case FAILED:
                return "Didn't go out";
            case SKIPPED:
                return "Skipped";
            default:
                String s = it.state.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
                return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
    }

    /** "on time", "12 min late", "2 h late"; "" when the first planned time isn't known. */
    static String late(Campaign.Item it) {
        if (it.firstAt <= 0 || it.postedAt <= 0) {
            return "";
        }
        long min = (it.postedAt - it.firstAt) / 60_000L;
        if (min <= 5) {
            return "on time";
        }
        return min < 120 ? min + " min late" : (min / 60) + " h late";
    }
}
