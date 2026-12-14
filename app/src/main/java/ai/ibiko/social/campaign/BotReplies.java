package ai.ibiko.social.campaign;

/**
 * A reply the sales bot drafted that waits for the person: a notification with the customer's message, the drafted
 * answer, and Send (sent through WhatsApp's own Reply) or Open WhatsApp (to answer themselves; the draft is copied).
 */
public final class BotReplies extends android.content.BroadcastReceiver {
    static final String SEND = "ai.ibiko.BOT_SEND", CHAT = "chat";
    private static final String CHANNEL = "whatsapp_bot";

    static void ask(android.content.Context c, Campaign camp, Funnel.Chat ch, SalesBot.Draft d) {
        android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
        if (nm == null) {
            return;
        }
        nm.createNotificationChannel(new android.app.NotificationChannel(CHANNEL, "WhatsApp sales replies to approve",
                android.app.NotificationManager.IMPORTANCE_DEFAULT));
        String last = ch.log.isEmpty() ? "" : ch.log.get(ch.log.size() - 1)[1];
        int id = ch.id.hashCode();
        android.app.PendingIntent send = android.app.PendingIntent.getBroadcast(c, id,
                new android.content.Intent(c, BotReplies.class).setAction(SEND).putExtra(CHAT, ch.id),
                android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
        android.content.Intent wa = c.getPackageManager().getLaunchIntentForPackage("com.whatsapp");
        if (wa == null) {
            wa = c.getPackageManager().getLaunchIntentForPackage("com.whatsapp.w4b");
        }
        android.app.PendingIntent open = wa == null ? null : android.app.PendingIntent.getActivity(c, id + 1, wa,
                android.app.PendingIntent.FLAG_IMMUTABLE);
        String why = d.handover ? "It needs you (" + d.kind + "): the bot has stepped back from this chat." : "Approve this reply:";
        android.app.Notification.Builder b = new android.app.Notification.Builder(c, CHANNEL)
                .setSmallIcon(ai.ibiko.R.drawable.ic_stat_download)
                .setContentTitle(ch.who + " · " + camp.name)
                .setContentText(last)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(ch.who + ": " + last + "\n\n" + why + "\n" + d.reply))
                .setAutoCancel(true)
                .addAction(new android.app.Notification.Action.Builder(null, "Send", send).build());
        if (open != null) {
            b.addAction(new android.app.Notification.Action.Builder(null, "Open WhatsApp", open).build());
        }
        android.app.Notification built = b.build();
        ai.ibiko.main.Notices.log(c, id, built);
        nm.notify(id, built);
    }

    @Override
    public void onReceive(android.content.Context c, android.content.Intent i) {
        if (!SEND.equals(i.getAction())) {
            return;
        }
        final String chatId = i.getStringExtra(CHAT);
        final android.content.Context app = c.getApplicationContext();
        final PendingResult done = goAsync();
        ai.ibiko.Background.job(() -> {
            try {
                Funnel f = CampaignRunner.funnel(app);
                Funnel.Chat ch = f.get(chatId);
                android.app.NotificationManager nm = app.getSystemService(android.app.NotificationManager.class);
                if (ch == null || ch.pending.isEmpty()) {
                    return;
                }
                String words = ch.pending;
                if (WhatsAppChats.send(app, chatId, words)) {
                    SalesBot.sent(f, ch, words, System.currentTimeMillis());
                    if (nm != null) {
                        nm.cancel(chatId.hashCode()); // sent: before the save, so a failed save can't leave Send to tap twice
                    }
                    f.save();
                } else {
                    // WhatsApp's Reply for that chat is gone (the chat was opened): the words wait on the clipboard
                    android.content.ClipboardManager cm = app.getSystemService(android.content.ClipboardManager.class);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Reply", words));
                    }
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> android.widget.Toast.makeText(app,
                            "WhatsApp's reply for that chat has closed: the answer is copied, paste it in the chat.",
                            android.widget.Toast.LENGTH_LONG).show());
                }
            } catch (java.io.IOException ignored) {
                // sent; counted when the next message comes
            } finally {
                done.finish();
            }
        }, "ibiko-bot-send").start();
    }
}
