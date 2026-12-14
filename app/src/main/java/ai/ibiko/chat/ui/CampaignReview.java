package ai.ibiko.chat.ui;

import android.app.Activity;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * A planned campaign, to read before anything runs: every post with its time, account and picture. Tap a post to see
 * its picture, edit its words or take it out. Then
 * Approve and start, or Discard. Shown from the chat when a plan is ready, and from Social accounts for a plan
 * waiting there.
 */
public final class CampaignReview {
    private CampaignReview() {
    }

    /** Shows the plan; {@code done} runs after Approve or Discard (to redraw a list). */
    public static void show(final Activity a, final Campaign c, final Runnable done) {
        Ui.init(a);
        final android.app.Dialog[] sheet = {null};
        final Runnable again = () -> {
            if (sheet[0] != null) {
                sheet[0].dismiss();
            }
            show(a, c, done);
        };
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 16);
        list.setPadding(pad, 0, pad, pad);
        java.text.DateFormat when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
        TextView about = Ui.text(a, c.items.size() + " posts over " + c.days + " days"
                + (c.themes.isEmpty() ? "" : "\nThemes: " + String.join(" · ", c.themes))
                + (c.searches.isEmpty() || !c.prospect ? "" : "\nFinds people searching: " + String.join(" · ", c.searches))
                + "\n\nNothing is posted until you approve. Posts go out by themselves at these times, from these accounts,"
                + " within each account's daily limits" + (c.handoff.isEmpty() ? "." : "; posts for "
                + String.join(" and ", shownAll(c)) + " are handed to you to share when due.")
                + " Tap a post to see its picture, edit it or take it out.", 13, Ui.SUB, false);
        about.setPadding(0, 0, 0, Ui.dp(a, 8));
        list.addView(about);
        SocialAccounts accounts = SocialWeb.accounts(a);
        for (final Campaign.Item it : c.items) {
            SocialAccounts.Account acc = accounts.get(it.account);
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
            String where = it.handoff ? CampaignRunner.shown(it.network) + " (you share it)"
                    : acc == null ? CampaignRunner.shown(it.network) : acc.label + " (" + acc.platform.shown + ")";
            row.addView(Ui.text(a, when.format(new java.util.Date(it.at)) + " · " + where, 13, Ui.SUB, false));
            row.addView(Ui.text(a, it.text, 14, Ui.TEXT, false), Ui.wide(a, 2));
            if (!it.product.isEmpty()) {
                ai.ibiko.social.campaign.Product p = null;
                for (ai.ibiko.social.campaign.Product q : c.brief.products) {
                    if (q.id.equals(it.product)) {
                        p = q;
                    }
                }
                if (p != null) {
                    row.addView(Ui.text(a, "Shows " + p.name + (p.price.isEmpty() ? "" : " · " + p.price), 12, Ui.SUB, false), Ui.wide(a, 2));
                }
            }
            row.addView(Ui.text(a, "Tap for its picture, to edit or take it out", 13, Ui.ACCENT, false), Ui.wide(a, 4));
            Ui.press(row);
            row.setOnClickListener(v -> PostActions.menu(a, c, it, again));
            list.addView(row);
        }
        TextView start = Ui.text(a, "Approve and start", 16, Ui.ON_CORAL, true);
        start.setBackground(Ui.round(a, Ui.CORAL, 0, 24));
        start.setGravity(Gravity.CENTER);
        start.setMinHeight(Ui.dp(a, 48));
        start.setOnClickListener(v -> {
            if (c.items.isEmpty()) {
                android.widget.Toast.makeText(a, "There are no posts left in this plan.", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            if (ai.ibiko.social.campaign.CampaignDraft.planning(c.id) != null) {
                // the rest are still being written: these can be read and edited now, approved once all are in
                android.widget.Toast.makeText(a, "Still writing the rest of the posts. Read and edit these now; approve when"
                        + " planning is done.", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            java.util.List<ai.ibiko.social.campaign.CampaignHealth.Issue> issues =
                    ai.ibiko.social.campaign.CampaignHealth.check(a, c);
            if (ai.ibiko.social.campaign.CampaignHealth.problems(issues) == 0) {
                begin(a, c, sheet[0], done);
                return;
            }
            // something would stop its posts: shown with each fix before it starts
            android.widget.ScrollView sv = new android.widget.ScrollView(a);
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            int bp = Ui.dp(a, 16);
            box.setPadding(bp, bp, bp, 0);
            box.addView(HealthCard.of(a, c, issues, null));
            sv.addView(box);
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setView(sv)
                    .setPositiveButton("Start anyway", (d, w) -> begin(a, c, sheet[0], done))
                    .setNegativeButton("Fix first", null)
                    .show();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(a, 12);
        list.addView(start, lp);
        TextView discard = Ui.text(a, "Discard", 15, Ui.SUB, false);
        discard.setGravity(Gravity.CENTER);
        discard.setMinHeight(Ui.dp(a, 48));
        discard.setOnClickListener(v -> {
            if (sheet[0] != null) {
                sheet[0].dismiss();
            }
            CampaignRunner.erase(a, c); // a plan never approved: everything of it, for good: planning stopped, nothing brings it back
            android.widget.Toast.makeText(a, "Campaign discarded. Nothing was posted.", android.widget.Toast.LENGTH_SHORT).show();
            if (done != null) {
                done.run();
            }
        });
        list.addView(discard);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(list);
        sheet[0] = BottomSheet.showView(a, c.name.isEmpty() ? "Your campaign" : c.name, scroll);
    }

    private static java.util.List<String> shownAll(Campaign c) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (String n : c.handoff) {
            out.add(CampaignRunner.shown(n));
        }
        return out;
    }

    private static void begin(final Activity a, final Campaign c, android.app.Dialog sheet, final Runnable done) {
        if (sheet != null) {
            sheet.dismiss();
        }
        android.widget.Toast.makeText(a, "Starting “" + c.name + "”: drawing its pictures…", android.widget.Toast.LENGTH_LONG).show();
        final android.content.Context app = a.getApplicationContext();
        ai.ibiko.Background.job(() -> {
            String why = CampaignRunner.start(app, c);
            a.runOnUiThread(() -> {
                android.widget.Toast.makeText(a, why == null ? "“" + c.name + "” is running: " + c.progress() : why,
                        android.widget.Toast.LENGTH_LONG).show();
                if (why == null && !a.isFinishing()) {
                    ai.ibiko.main.NotifyAsk.ask(a, "A running campaign tells you when a post goes out, when one needs you"
                            + " to share it, and when a lead writes back.");
                    ai.ibiko.main.StayAwake.askOnStart(a); // before its first post is due, not after one is missed
                }
                if (done != null) {
                    done.run();
                }
            });
        }, "ibiko-campaign-start").start();
    }
}
