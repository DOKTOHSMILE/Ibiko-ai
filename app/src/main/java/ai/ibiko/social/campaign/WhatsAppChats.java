package ai.ibiko.social.campaign;

/**
 * Counts the chats the campaigns' posts start: with the person's permission (Android's notification access, turned on
 * from the campaign's screen), WhatsApp's new-message notifications are looked at, and only one carrying a campaign's
 * reference ("ref Q4-7") is kept, as a chat from that post ({@link Funnel}). Any other message is ignored and nothing
 * of it is kept. Nothing is sent anywhere.
 */
public final class WhatsAppChats extends android.service.notification.NotificationListenerService {
    /** WhatsApp and WhatsApp Business. */
    static final java.util.Set<String> APPS = new java.util.HashSet<String>(java.util.Arrays.asList("com.whatsapp", "com.whatsapp.w4b"));

    @Override
    public void onNotificationPosted(android.service.notification.StatusBarNotification sbn) {
        if (sbn == null || !APPS.contains(sbn.getPackageName())) {
            return;
        }
        android.os.Bundle x = sbn.getNotification().extras;
        if (x == null) {
            return;
        }
        CharSequence title = x.getCharSequence(android.app.Notification.EXTRA_TITLE);
        CharSequence text = x.getCharSequence(android.app.Notification.EXTRA_TEXT);
        String message = text == null ? "" : text.toString();
        if (Funnel.refIn(message) == null) {
            return; // not a campaign's chat: not read any further, not kept
        }
        final String who = title == null ? "" : title.toString();
        final long at = sbn.getPostTime();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            Funnel f = CampaignRunner.funnel(app);
            if (f.heard(who, message, at, CampaignRunner.store(app).all())) {
                try {
                    f.save();
                } catch (java.io.IOException ignored) {
                    // counted when the next message comes
                }
            }
        }, "ibiko-whatsapp-chat").start();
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
}
