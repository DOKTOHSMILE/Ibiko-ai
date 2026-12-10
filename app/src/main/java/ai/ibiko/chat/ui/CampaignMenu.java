package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * A campaign's own menu, wherever it is listed (the Campaigns screen's ⋮, a long press in the menu): open its page,
 * pause or resume it, or delete it after a confirmation.
 */
public final class CampaignMenu {
    private CampaignMenu() {
    }

    public static final String PAGE = "Open its page", PAUSE = "Pause", RESUME = "Resume", DELETE = "Delete";

    /** The choices for this campaign, in order. */
    static List<String> choices(Campaign c) {
        List<String> out = new ArrayList<String>();
        out.add(PAGE);
        if (c.status == Campaign.Status.ACTIVE) {
            out.add(PAUSE);
        } else if (c.status == Campaign.Status.PAUSED) {
            out.add(RESUME);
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
                    } else {
                        confirmDelete(a, c, changed);
                    }
                })
                .show();
    }

    /** Asks first, then deletes the campaign for good. */
    public static void confirmDelete(final Activity a, final Campaign c, final Runnable done) {
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setMessage("Delete “" + (c.name.isEmpty() ? "this campaign" : c.name) + "”? Posts already out stay"
                        + " on the networks; the rest won't go out.")
                .setPositiveButton("Delete", (d, w) -> {
                    CampaignRunner.delete(a, c);
                    android.widget.Toast.makeText(a, "Campaign deleted.", android.widget.Toast.LENGTH_SHORT).show();
                    if (done != null) {
                        done.run();
                    }
                })
                .setNegativeButton("Keep", null)
                .show();
    }
}
