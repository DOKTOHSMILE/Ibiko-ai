package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.LatePosts;

/**
 * A campaign's own menu, wherever it is listed (the Campaigns screen's ⋮, a long press in the menu): open its page,
 * pause or resume it, or delete it after a confirmation.
 */
public final class CampaignMenu {
    private CampaignMenu() {
    }

    public static final String PAGE = "Open its page", PAUSE = "Pause", RESUME = "Resume", DELETE = "Delete",
            ERASE = "Erase its history", FORMAT = "Make posts as…",
            REPLIES = "Comment replies…", LATE = "Late posts…";

    /** The choices for this campaign, in order. */
    static List<String> choices(Campaign c) {
        List<String> out = new ArrayList<String>();
        out.add(PAGE);
        if (c.deletedAt > 0) {
            out.add(ERASE); // deleted already: only its history is left
            return out;
        }
        if (c.status == Campaign.Status.ACTIVE) {
            out.add(PAUSE);
        } else if (c.status == Campaign.Status.PAUSED) {
            out.add(RESUME);
        }
        if (c.status != Campaign.Status.DONE) {
            out.add(FORMAT); // pictures, videos or text: the posts still to go are remade
            out.add(REPLIES); // off, ask first, simple ones alone, or all alone
            out.add(LATE); // a post the phone held up: now, skipped, or the next day
        }
        out.add(DELETE);
        return out;
    }

    /** Shows the menu; {@code changed} runs after a pause, resume or delete (to redraw a list). */
    public static void show(final Activity a, final Campaign c, final Runnable changed) {
        final List<String> items = choices(c);
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle(c.name.isEmpty() ? "Campaign" : c.name)
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    String pick = items.get(which);
                    if (PAGE.equals(pick)) {
                        a.startActivity(new Intent(a, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, c.id));
                    } else if (PAUSE.equals(pick) || RESUME.equals(pick)) {
                        CampaignRunner.setRunning(a, c.id, RESUME.equals(pick));
                        if (changed != null) {
                            changed.run();
                        }
                    } else if (FORMAT.equals(pick)) {
                        chooseFormat(a, c, changed);
                    } else if (REPLIES.equals(pick)) {
                        chooseReplies(a, c, changed);
                    } else if (LATE.equals(pick)) {
                        chooseLate(a, c, changed);
                    } else if (ERASE.equals(pick)) {
                        confirmErase(a, c, changed);
                    } else {
                        confirmDelete(a, c, changed);
                    }
                })
                .show();
    }

    /**
     * Asks first, then deletes the campaign: it stops for good and leaves the list, and its history (posts, results,
     * leads, chats) is kept under Past. "Erase everything" removes the history too, after asking again.
     */
    public static void confirmDelete(final Activity a, final Campaign c, final Runnable done) {
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("Delete \u201c" + (c.name.isEmpty() ? "this campaign" : c.name) + "\u201d?")
                .setMessage("It stops for good and leaves your campaigns; posts already out stay on the networks. Its"
                        + " history is kept: its posts, results, leads and chats, under Past \u203A Deleted.")
                .setPositiveButton("Delete", (d, w) -> {
                    CampaignRunner.delete(a, c);
                    android.widget.Toast.makeText(a, "Campaign deleted. Its history is kept under Past.",
                            android.widget.Toast.LENGTH_SHORT).show();
                    if (done != null) {
                        done.run();
                    }
                })
                .setNeutralButton("Erase everything", (d, w) -> confirmErase(a, c, done))
                .setNegativeButton("Keep", null)
                .show();
    }

    static final String[] FORMATS = { Campaign.FORMAT_PICTURE, Campaign.FORMAT_VIDEO, Campaign.FORMAT_TEXT };

    /** Pictures, videos or text only for the posts still to go; the one now is ticked. */
    public static void chooseFormat(final Activity a, final Campaign c, final Runnable done) {
        String now = c.format();
        int at = java.util.Arrays.asList(FORMATS).indexOf(now);
        String[] shown = { "Pictures · a designed picture with each post", "Videos · short clips with music, for Reels,"
                + " Shorts and TikTok", "Text only · words alone (Instagram and TikTok keep a picture)" };
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("Make its posts as")
                .setSingleChoiceItems(shown, at, (d, which) -> {
                    d.dismiss();
                    if (which == at) {
                        return;
                    }
                    boolean ok = CampaignRunner.setFormat(a, c.id, FORMATS[which]);
                    android.widget.Toast.makeText(a, ok ? "The posts still to go are now " + FORMATS[which].toLowerCase(java.util.Locale.ROOT)
                            + ". Posts already out stay as they are." : "This campaign can't change now.", android.widget.Toast.LENGTH_SHORT).show();
                    if (done != null) {
                        done.run();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    static final String[] REPLY_MODES = { "off", "ask", "simple", "all" };

    /** The mode now: "off" when it doesn't answer comments. */
    static String replyMode(Campaign c) {
        return !c.engage ? "off" : java.util.Arrays.asList(REPLY_MODES).contains(c.replyMode) ? c.replyMode : "simple";
    }

    /** How comments on its posts are answered; the one now is ticked. Drafts always wait under Leads to approve. */
    public static void chooseReplies(final Activity a, final Campaign c, final Runnable done) {
        final int at = java.util.Arrays.asList(REPLY_MODES).indexOf(replyMode(c));
        String[] shown = { "Off · don't answer comments", "Ask me first · every reply waits under Leads for you",
                "Simple ones alone · thanks, price and how to order go out; the rest wait",
                "All alone · every reply goes out" };
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("Answering comments")
                .setSingleChoiceItems(shown, at, (d, which) -> {
                    d.dismiss();
                    if (which == at) {
                        return;
                    }
                    boolean ok = CampaignRunner.setReplies(a, c.id, REPLY_MODES[which]);
                    android.widget.Toast.makeText(a, ok ? "Comment replies: " + shown[which].split(" · ")[0].toLowerCase(java.util.Locale.ROOT)
                            + "." : "This campaign can't change now.", android.widget.Toast.LENGTH_SHORT).show();
                    if (done != null) {
                        done.run();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** What a post does when the phone held it up past its time (paused Ibiko); the one now is ticked. */
    public static void chooseLate(final Activity a, final Campaign c, final Runnable done) {
        final int at = java.util.Arrays.asList(LatePosts.MODES).indexOf(LatePosts.mode(c));
        final String[] shown = { "Post it as soon as Ibiko can", "Skip it · it isn't posted",
                "Move it to the same time the next day" };
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("A post more than half an hour late")
                .setSingleChoiceItems(shown, at, (d, which) -> {
                    d.dismiss();
                    if (which == at) {
                        return;
                    }
                    boolean ok = CampaignRunner.setLatePosts(a, c.id, LatePosts.MODES[which]);
                    android.widget.Toast.makeText(a, ok ? "Late posts: " + shown[which].split(" · ")[0].toLowerCase(java.util.Locale.ROOT)
                            + "." : "This campaign can't change now.", android.widget.Toast.LENGTH_SHORT).show();
                    if (done != null) {
                        done.run();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Asks first, then erases the campaign and all its history for good. */
    public static void confirmErase(final Activity a, final Campaign c, final Runnable done) {
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setMessage("Erase \u201c" + (c.name.isEmpty() ? "this campaign" : c.name) + "\u201d and all its history:"
                        + " its posts, results, leads and chats? This can't be undone.")
                .setPositiveButton("Erase", (d, w) -> {
                    CampaignRunner.erase(a, c);
                    android.widget.Toast.makeText(a, "Erased.", android.widget.Toast.LENGTH_SHORT).show();
                    if (done != null) {
                        done.run();
                    }
                })
                .setNegativeButton("Keep", null)
                .show();
    }
}
