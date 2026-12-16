package ai.ibiko.social.campaign;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A new campaign's brief on its way from the Social accounts screen to the brain (the screen has no brain of its own),
 * and the campaigns being planned now: each one's progress, and a stop. Planning runs on its own, apart from every
 * chat, so it never clashes with work going on there; a notification shows how far it is.
 */
public final class CampaignDraft {
    /** Briefs waiting for {@link CampaignStudio#startWaiting}, in the order they were offered. */
    private static final java.util.Queue<Campaign> queue = new java.util.concurrent.ConcurrentLinkedQueue<Campaign>();
    private static final Map<String, String> progress = new ConcurrentHashMap<String, String>();
    private static final Set<String> stopped = ConcurrentHashMap.newKeySet();
    /** Each plan being made, as a worker on the Workload sheet (campaign id to its worker's code). */
    private static final Map<String, String> workers = new ConcurrentHashMap<String, String>();
    /** Every step of a campaign's planning, in order, kept after it ends: a chat away meanwhile shows them all on return. */
    private static final Map<String, java.util.List<String>> history = new ConcurrentHashMap<String, java.util.List<String>>();

    /** The planning steps so far (all of them, also after it ended). */
    public static java.util.List<String> steps(String id) {
        java.util.List<String> h = history.get(id);
        if (h == null) {
            return new java.util.ArrayList<String>();
        }
        synchronized (h) {
            return new java.util.ArrayList<String>(h);
        }
    }

    private static void record(String id, String line) {
        java.util.List<String> h = history.computeIfAbsent(id, k -> new java.util.ArrayList<String>());
        synchronized (h) {
            if (h.isEmpty() || !h.get(h.size() - 1).equals(line)) {
                h.add(line);
            }
        }
    }
    static final String CHANNEL = "campaign_planning";

    private CampaignDraft() {
    }

    /** Keeps a brief until {@link CampaignStudio#startWaiting} takes it. More than one can wait; none is dropped. */
    public static void offer(Campaign c) {
        if (c != null) {
            queue.add(c);
        }
    }

    public static Campaign take() {
        return queue.poll();
    }

    /** What a campaign being planned is doing now ("Writing posts 9–16 of 70"), or null when it isn't being planned. */
    public static String planning(String id) {
        return progress.get(id);
    }

    /** When each campaign's planning started and ended (0 while it runs), for the card's clock. */
    private static final Map<String, long[]> clock = new ConcurrentHashMap<String, long[]>();

    /** The planning's time so far, or how long it took once it ended; -1 when unknown (planned before the app started). */
    public static long took(String id, long now) {
        long[] t = clock.get(id);
        return t == null ? -1 : (t[1] > 0 ? t[1] : now) - t[0];
    }

    public static void started(String id) {
        clock.put(id, new long[] {System.currentTimeMillis(), 0});
        stopped.remove(id);
        progress.put(id, "Planning the campaign");
        history.remove(id);
        record(id, "Planning the campaign");
    }

    public static void at(Context c, String id, String name, String line) {
        progress.put(id, line);
        record(id, line);
        String w = workers.get(id);
        if (w == null) {
            w = ai.ibiko.agent.AgentBoard.start("Campaign planner", "Planning \u201c" + name + "\u201d");
            workers.put(id, w);
        }
        ai.ibiko.agent.AgentBoard.step(w, line);
        show(c, id, "Planning “" + name + "”", line, true);
    }

    public static void finished(Context c, String id) {
        String w = workers.remove(id);
        if (w != null) {
            ai.ibiko.agent.AgentBoard.end(w, stopped.contains(id) ? ai.ibiko.agent.AgentBoard.Outcome.STOPPED
                    : ai.ibiko.agent.AgentBoard.Outcome.DONE);
        }
        progress.remove(id);
        stopped.remove(id);
        long[] t = clock.get(id);
        if (t != null && t[1] == 0) {
            t[1] = System.currentTimeMillis();
        }
    }

    /** The person stopped this campaign's planning. */
    public static void stop(String id) {
        stopped.add(id);
    }

    public static boolean isStopped(String id) {
        return stopped.contains(id);
    }

    /** Takes the campaign's planning notification away (it was deleted). */
    public static void cancel(Context c, String id) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(("plan-" + id).hashCode());
        }
    }

    /** The planning notification: ongoing while it works, then one that opens Social accounts to review the plan. */
    public static void show(Context c, String id, String title, String text, boolean ongoing) {
        if (CampaignStore.deleted(new java.io.File(c.getFilesDir(), "campaigns"), id)) {
            return; // deleted while planning: no notice brings it back to mind
        }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Campaign planning", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("A campaign being planned, and when its plan is ready to review");
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(c, id.hashCode(),
                ai.ibiko.CampaignRoom.intent(c, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(ai.ibiko.R.drawable.ic_calendar)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setOngoing(ongoing)
                .setOnlyAlertOnce(true)
                .setAutoCancel(!ongoing)
                .build();
        try {
            ai.ibiko.main.Notices.log(c, ("plan-" + id).hashCode(), n);
            nm.notify(("plan-" + id).hashCode(), n);
        } catch (SecurityException noPermission) {
            // notifications off: Social accounts › Campaigns shows it
        }
    }
}
