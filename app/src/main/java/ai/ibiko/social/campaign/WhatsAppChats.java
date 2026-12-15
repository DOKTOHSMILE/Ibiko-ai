package ai.ibiko.social.campaign;

/**
 * Counts the chats the campaigns' posts start, and runs the sales bot in them: with the person's permission (Android's
 * notification access, turned on from the campaign's screen), WhatsApp's new-message notifications are looked at. A
 * message carrying a campaign's reference ("ref Q4-7") starts a chat from that post ({@link Funnel}); later messages from
 * the same person within a week go on in it. Any other message is ignored and nothing of it is kept. In those chats the
 * sales bot ({@link SalesBot}) answers through WhatsApp's own Reply on the notification, alone for simple questions when
 * the campaign allows, else the person gets the drafted reply to send with a tap. Nothing is sent anywhere else.
 */
public final class WhatsAppChats extends android.service.notification.NotificationListenerService {
    /** WhatsApp and WhatsApp Business. */
    static final java.util.Set<String> APPS = new java.util.HashSet<String>(java.util.Arrays.asList("com.whatsapp", "com.whatsapp.w4b"));

    /** Each chat's Reply on its latest notification (good while the notification is there), by chat id. */
    static final java.util.Map<String, android.app.Notification.Action> REPLY = new java.util.concurrent.ConcurrentHashMap<String,
            android.app.Notification.Action>();

    @Override
    public void onNotificationPosted(android.service.notification.StatusBarNotification sbn) {
        if (sbn == null || !APPS.contains(sbn.getPackageName())) {
            return;
        }
        android.app.Notification n = sbn.getNotification();
        android.os.Bundle x = n.extras;
        if (x == null || x.getBoolean(android.app.Notification.EXTRA_IS_GROUP_CONVERSATION, false)) {
            return; // groups are never answered
        }
        CharSequence title = x.getCharSequence(android.app.Notification.EXTRA_TITLE);
        CharSequence text = x.getCharSequence(android.app.Notification.EXTRA_TEXT);
        final String message = text == null ? "" : text.toString();
        final String who = title == null ? "" : title.toString();
        final long at = sbn.getPostTime();
        if (message.isEmpty() || message.matches("(?i)\\d+ new messages?.*")) {
            return; // a summary, not a message
        }
        final android.content.Context app = getApplicationContext();
        final android.app.Notification.Action reply = replyAction(n);
        // off the main thread (the funnel reads files, and a stall here freezes the whole app), one message at a time:
        // two handled at once both drafted and sent an answer
        ONE_AT_A_TIME.execute(() -> {
            try {
                ai.ibiko.marketing.WhatsAppInbox.record(app, who, message, at); // only when the owner turned it on
            } catch (RuntimeException ignored) {
                // the campaign's chat below still runs
            }
            Funnel f = CampaignRunner.funnel(app);
            if (Funnel.refIn(message) == null && f.open(who, at) == null) {
                return; // not a campaign's chat: not read any further, not kept
            }
            handle(app, f, who, message, at, reply);
        });
    }

    private static final java.util.concurrent.ExecutorService ONE_AT_A_TIME = java.util.concurrent.Executors
            .newSingleThreadExecutor(r -> new Thread(r, "ibiko-whatsapp-chat"));

    /** How long the same words from the same person count as WhatsApp showing that message again, not a new one. */
    static final long SAME_MESSAGE_MS = 10 * 60_000L;

    /**
     * True when the chat's last message is the person's, these words, a moment ago: the notification shown again. Once
     * the business has answered, the same words are a new message.
     */
    static boolean again(Funnel.Chat ch, String message, long at) {
        for (int i = ch.log.size() - 1; i >= 0; i--) {
            String[] l = ch.log.get(i);
            if (!"them".equals(l[0])) {
                return false;
            }
            long when;
            try {
                when = Long.parseLong(l[2]);
            } catch (RuntimeException e) {
                when = 0;
            }
            return l[1].replaceAll("\\s+", " ").trim().equals(message.replaceAll("\\s+", " ").trim())
                    && Math.abs(at - when) < SAME_MESSAGE_MS;
        }
        return false;
    }

    /** The notification's Reply (the action that takes typed words), or null. */
    static android.app.Notification.Action replyAction(android.app.Notification n) {
        if (n.actions == null) {
            return null;
        }
        for (android.app.Notification.Action a : n.actions) {
            if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) {
                return a;
            }
        }
        return null;
    }

    private static void handle(android.content.Context app, Funnel f, String who, String message, long at,
            android.app.Notification.Action reply) {
        java.util.List<Campaign> all = CampaignRunner.store(app).all();
        Funnel.Chat ch;
        if (f.heard(who, message, at, all)) {
            ch = f.open(who, at);
        } else {
            ch = f.open(who, at);
            if (ch == null || again(ch, message, at)) {
                return; // WhatsApp showed the same message again: already heard (and answered)
            }
            f.said(ch, "them", message, at);
        }
        if (ch == null) {
            return;
        }
        if (reply != null) {
            REPLY.put(ch.id, reply);
        }
        Campaign c = CampaignRunner.store(app).get(ch.campaign);
        if (c != null && !"off".equals(c.botMode)) {
            Object[] step = SalesBot.next(c, ch, brainFor(app), at);
            SalesBot.Draft d = (SalesBot.Draft) step[0];
            String what = (String) step[1];
            if (d != null && "send".equals(what) && send(app, ch.id, d.reply)) {
                SalesBot.sent(f, ch, d.reply, System.currentTimeMillis());
            } else if (d != null && !"none".equals(what)) {
                ch.pending = d.reply;
                BotReplies.ask(app, c, ch, d);
            }
        }
        try {
            f.save();
        } catch (java.io.IOException ignored) {
            // kept when the next message comes
        }
    }

    /** Sends {@code words} in the chat through WhatsApp's Reply; false when that chat's Reply isn't there any more. */
    static boolean send(android.content.Context c, String chatId, String words) {
        android.app.Notification.Action a = REPLY.get(chatId);
        if (a == null || a.actionIntent == null) {
            return false;
        }
        android.content.Intent fill = new android.content.Intent();
        android.os.Bundle b = new android.os.Bundle();
        for (android.app.RemoteInput ri : a.getRemoteInputs()) {
            b.putCharSequence(ri.getResultKey(), words);
        }
        android.app.RemoteInput.addResultsToIntent(a.getRemoteInputs(), fill, b);
        try {
            a.actionIntent.send(c, 0, fill);
            return true;
        } catch (android.app.PendingIntent.CanceledException e) {
            REPLY.remove(chatId);
            return false;
        }
    }

    /** Whether the person has let Ibiko see notifications (Android's notification access for this app). */
    public static boolean allowed(android.content.Context c) {
        String on = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return on != null && on.contains(c.getPackageName() + "/");
    }

    /** Opens Android's notification access settings, where the person turns it on for Ibiko. */
    public static void ask(android.content.Context c) {
        android.content.Intent i = new android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (RuntimeException e) {
            c.startActivity(new android.content.Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    /** The app's one brain (its API order, else the phone's model), as every campaign tool uses it. */
    static CampaignPlanner.Brain brainFor(android.content.Context app) {
        CampaignPlanner.Brain b = CampaignStudio.brain(app);
        return b != null ? b : CampaignStudio.background(ai.ibiko.llm.ModelHub.get(app).model);
    }
}
