package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignHealth;

/**
 * The campaign's health as a card: a coloured band and a status pill on top ("Ready to post" in green, or how many
 * things to fix in amber), then each issue on its own row with a dot (amber for a problem, blue for a tip) and its fix.
 */
final class HealthCard {
    private HealthCard() {
    }

    static View of(final Activity a, final Campaign c, List<CampaignHealth.Issue> issues, final Runnable redraw) {
        int problems = CampaignHealth.problems(issues);
        int tone = problems > 0 ? Ui.AMBER : Ui.GREEN;
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setTag("campaign_health");
        GradientDrawable bg = Ui.round(a, Ui.SURFACE, 0, 20);
        bg.setStroke(Ui.dp(a, 1), (tone & 0x00FFFFFF) | 0x66000000);
        card.setBackground(bg);
        int p = Ui.dp(a, 16);
        card.setPadding(p, p, p, p);

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(a, problems > 0 ? "Before it posts" : "Ready to post", 16, Ui.TEXT, true);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView pill = Ui.text(a, problems > 0 ? problems + (problems == 1 ? " to fix" : " to fix") : "✓ All set", 12,
                0xFF1B1B1B, true);
        pill.setBackground(Ui.round(a, tone, 0, 12));
        pill.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
        head.addView(pill);
        card.addView(head);
        if (issues.isEmpty()) {
            card.addView(Ui.text(a, "Accounts signed in, pictures drawn, and your phone lets Ibiko post on time.", 13,
                    Ui.SUB, false), Ui.wide(a, 6));
            return card;
        }
        for (final CampaignHealth.Issue i : issues) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            View dot = new View(a);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(i.problem ? Ui.AMBER : Ui.BLUE);
            dot.setBackground(d);
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(Ui.dp(a, 8), Ui.dp(a, 8));
            dp.rightMargin = Ui.dp(a, 12);
            row.addView(dot, dp);
            LinearLayout words = new LinearLayout(a);
            words.setOrientation(LinearLayout.VERTICAL);
            words.addView(Ui.text(a, i.text, 14, i.problem ? Ui.TEXT : Ui.SUB, false));
            TextView fix = Ui.text(a, i.button() + "  ›", 13, Ui.ACCENT, true);
            fix.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 2));
            fix.setOnClickListener(v -> fix(a, c, i, redraw));
            Ui.press(fix);
            words.addView(fix);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            card.addView(row, Ui.wide(a, 12));
        }
        return card;
    }

    static void fix(final Activity a, final Campaign c, CampaignHealth.Issue i, final Runnable redraw) {
        try {
            switch (i.fix) {
                case ACCOUNTS:
                    a.startActivity(new Intent(a, SocialActivity.class));
                    break;
                case PICTURES: {
                    android.widget.Toast.makeText(a, "Drawing the pictures…", android.widget.Toast.LENGTH_SHORT).show();
                    final android.content.Context app = a.getApplicationContext();
                    new Thread(() -> {
                        int n = CampaignHealth.draw(app, c.id);
                        a.runOnUiThread(() -> {
                            android.widget.Toast.makeText(a, n + (n == 1 ? " picture drawn." : " pictures drawn."),
                                    android.widget.Toast.LENGTH_SHORT).show();
                            if (redraw != null) {
                                redraw.run();
                            }
                        });
                    }, "ibiko-draw").start();
                    break;
                }
                case KEEP_RUNNING:
                    a.startActivity(new Intent(a, SettingsWorkActivity.class));
                    break;
                case NOTIFICATIONS:
                    a.startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
                    break;
                case ALARMS:
                    a.startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:" + a.getPackageName())));
                    break;
                case CALENDAR:
                case CAMPAIGN:
                default:
                    if (a instanceof CampaignActivity) {
                        ((CampaignActivity) a).fixFromHealth(i.fix);
                    } else {
                        a.startActivity(new Intent(a, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, c.id));
                    }
            }
        } catch (RuntimeException e) {
            a.startActivity(ai.ibiko.main.StayAwake.appPage(a));
        }
    }
}
