package ai.ibiko;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/**
 * The home screen widget: how many campaign posts wait for the person's approval, and how many new leads wait for
 * them; each line opens its screen. Refreshed when the counts are read in the app, and every half hour.
 */
public class NeedsWidget extends AppWidgetProvider {
    /** "3 posts to approve" / "No posts waiting". */
    static String posts(int n) {
        return n <= 0 ? "No posts waiting" : n + (n == 1 ? " post to approve" : " posts to approve");
    }

    /** "2 new leads" / "No new leads". */
    static String leads(int n) {
        return n <= 0 ? "No new leads" : n + (n == 1 ? " new lead" : " new leads");
    }

    /** The widget's today line: late posts first ("2 late · tap to post"), else the next post and what is out. */
    static String today(ai.ibiko.social.campaign.TodaySummary t, java.text.DateFormat time) {
        if (t.late > 0) {
            return t.late + (t.late == 1 ? " post late" : " posts late") + " \u00b7 tap to post now";
        }
        return t.headline(time) + (t.posted > 0 ? " \u00b7 " + t.posted + " out today" : "");
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        draw(context, manager, ids);
    }

    /** Redraws every Ibiko widget on the home screen with the counts now. Cheap when there is none. */
    public static void refresh(Context context) {
        try {
            Context app = context.getApplicationContext();
            AppWidgetManager m = AppWidgetManager.getInstance(app);
            int[] ids = m == null ? null : m.getAppWidgetIds(new ComponentName(app, NeedsWidget.class));
            if (ids != null && ids.length > 0) {
                draw(app, m, ids);
            }
        } catch (RuntimeException ignored) {
            // no widget host on this phone: nothing to draw
        }
    }

    private static void draw(Context c, AppWidgetManager manager, int[] ids) {
        int posts = 0, leads = 0;
        String today = "Today: nothing planned";
        try {
            ai.ibiko.social.campaign.TodaySummary t = ai.ibiko.social.campaign.TodaySummary.of(
                    ai.ibiko.social.campaign.CampaignRunner.store(c).all(), System.currentTimeMillis(),
                    java.util.TimeZone.getDefault());
            today = today(t, android.text.format.DateFormat.getTimeFormat(c));
        } catch (RuntimeException ignored) {
            // shown as nothing planned
        }
        try {
            posts = ai.ibiko.social.campaign.CampaignRunner.needsYou(c);
            leads = ai.ibiko.social.campaign.LeadSender.needYou(c);
        } catch (RuntimeException ignored) {
            // a count that can't be read shows as none
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent openPosts = PendingIntent.getActivity(c, 7101,
                new Intent(c, ai.ibiko.chat.ui.CampaignsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags);
        PendingIntent openLeads = PendingIntent.getActivity(c, 7102,
                ai.ibiko.chat.ui.SocialActivity.leads(c, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags);
        PendingIntent openApp = PendingIntent.getActivity(c, 7103,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags);
        // tapping today's line opens Ibiko and posts what is due (it also wakes Ibiko if the phone paused it)
        PendingIntent runNow = PendingIntent.getActivity(c, 7104,
                new Intent(c, ai.ibiko.chat.ui.RunNowActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags);
        for (int id : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_needs);
            v.setTextViewText(R.id.widget_next, today);
            v.setOnClickPendingIntent(R.id.widget_next, runNow);
            v.setTextViewText(R.id.widget_posts, posts(posts));
            v.setTextViewText(R.id.widget_leads, leads(leads));
            v.setOnClickPendingIntent(R.id.widget_posts, openPosts);
            v.setOnClickPendingIntent(R.id.widget_leads, openLeads);
            v.setOnClickPendingIntent(R.id.widget_title, openApp);
            manager.updateAppWidget(id, v);
        }
    }
}
