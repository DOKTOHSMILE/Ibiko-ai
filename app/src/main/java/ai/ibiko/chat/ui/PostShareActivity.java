package ai.ibiko.chat.ui;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import java.io.File;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.WhatsApp;

/**
 * Hands one campaign post (its words and its picture) to an app where the person sends it themselves: WhatsApp, to
 * share to My status or a group; Instagram and LinkedIn, which let no app post for the person. Instagram drops the
 * words of a share, so they are copied for pasting. Free, nothing sent without the person's tap. No screen of its
 * own; opened from a campaign's posts and from the notifications below.
 */
public final class PostShareActivity extends Activity {
    static final String CAMPAIGN = "campaign", ITEM = "item", TO = "to";
    private static final String CHANNEL_WA = "campaign_whatsapp", CHANNEL_DUE = "campaign_share";
    private static final int SHARE = 41;
    private String lookCampaign, lookItem;
    private boolean sharing;

    /** The apps for each place a post can be handed to, the first installed one used. */
    static String[] apps(String to) {
        switch (to == null ? "" : to) {
            case "instagram":
                return new String[]{"com.instagram.android"};
            case "linkedin":
                return new String[]{"com.linkedin.android"};
            case "reddit":
                return new String[]{"com.reddit.frontpage"};
            case "telegram":
                return new String[]{"org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"};
            case "x":
                return new String[]{"com.twitter.android", "com.twitter.android.lite"};
            case "facebook":
                return new String[]{"com.facebook.katana", "com.facebook.lite"};
            case "tiktok":
                return new String[]{"com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"};
            case "threads":
                return new String[]{"com.instagram.barcelona"};
            default:
                return WhatsApp.APPS;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final String campId = getIntent().getStringExtra(CAMPAIGN), itemId = getIntent().getStringExtra(ITEM);
        final String to = getIntent().getStringExtra(TO) == null ? "whatsapp" : getIntent().getStringExtra(TO);
        final Context app = getApplicationContext();
        ai.ibiko.Background.job(() -> {
            Campaign camp = campId == null ? null : CampaignRunner.store(app).get(campId);
            Campaign.Item it = null;
            if (camp != null) {
                for (Campaign.Item i : camp.items) {
                    if (i.id.equals(itemId)) {
                        it = i;
                    }
                }
            }
            File drawn = it == null ? null : CampaignRunner.pictureOf(app, camp, it);
            java.util.List<File> files = it == null ? new java.util.ArrayList<File>() : CampaignRunner.pictures(drawn, it);
            if (it != null && (it.handoff || CampaignRunner.isVideo(camp, it))) {
                files = CampaignRunner.clippedOf(app, camp, it, files); // a video goes out as its clip, not the poster
            }
            files = CampaignRunner.sharedMedia(files);
            final java.util.List<File> all = files;
            final File picture = all.isEmpty() ? drawn : all.get(0);
            // as it goes out: the owner's link tagged with where the visit came from ("whatsapp" for a Status share)
            final String text = it == null ? null : CampaignRunner.outgoing(camp, withNetwork(it, to));
            if (it != null && it.handoff && to.equals(it.network)) {
                CampaignRunner.shared(app, campId, itemId, false); // tapped: not offered again as missed
            }
            final boolean look = it != null && !it.handoff && to.equals(it.network) && it.state == Campaign.State.FAILED
                    && it.account != null && !it.account.isEmpty();
            runOnUiThread(() -> {
                if (text == null) {
                    Toast.makeText(this, "That post is no longer in the campaign.", Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                java.util.List<String> was = "whatsapp".equals(to) ? WhatsApp.installed(getPackageManager())
                        : java.util.Collections.<String>emptyList();
                if (was.size() < 2) {
                    if (look) {
                        lookCampaign = campId;
                        lookItem = itemId;
                    }
                    share(this, to, text, picture, all, null, look ? SHARE : 0);
                    if (!look) {
                        finish();
                    }
                    return;
                }
                if (isFinishing() || isDestroyed()) {
                    return; // left while the post was read: a dialog now would crash
                }
                // both WhatsApp and WhatsApp Business are here: the person picks which one posts it
                final String[] names = new String[was.size()];
                for (int i = 0; i < names.length; i++) {
                    names[i] = WhatsApp.name(was.get(i));
                }
                new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Share with")
                        .setItems(names, (d, which) -> {
                            if (look) {
                                lookCampaign = campId;
                                lookItem = itemId;
                            }
                            sharing = true;
                            share(this, to, text, picture, all, was.get(which), look ? SHARE : 0);
                            if (!look) {
                                finish();
                            }
                        })
                        .setOnDismissListener(d -> {
                            if (!sharing) {
                                finish();
                            }
                        })
                        .show();
            });
        }, "ibiko-post-share").start();
    }

    /** The share to the app for {@code to}; the share sheet when it isn't on the phone. */
    static void share(Activity a, String to, String text, File picture) {
        share(a, to, text, picture, picture == null ? new java.util.ArrayList<File>() : java.util.Collections.singletonList(picture));
    }

    /** The post as shared to {@code to} (a post can be shared to WhatsApp as well as its own network). */
    private static Campaign.Item withNetwork(Campaign.Item it, String to) {
        if (to == null || to.equals(it.network)) {
            return it;
        }
        Campaign.Item copy = new Campaign.Item();
        copy.text = it.text;
        copy.network = to;
        return copy;
    }

    /** The same with every picture of the post: several go as one share (an Instagram carousel, a gallery post). */
    static void share(Activity a, String to, String text, File picture, java.util.List<File> all) {
        share(a, to, text, picture, all, null, 0);
    }

    /** The same through the app {@code chosen} (a package) when given: WhatsApp or WhatsApp Business. */
    static void share(Activity a, String to, String text, File picture, java.util.List<File> all, String chosen) {
        share(a, to, text, picture, all, chosen, 0);
    }

    static void share(Activity a, String to, String text, File picture, java.util.List<File> all, String chosen, int request) {
        if (all.size() > 1) {
            java.util.ArrayList<Uri> uris = new java.util.ArrayList<Uri>();
            int videos = 0, stills = 0;
            for (File f : all) {
                if (f.isFile()) {
                    if (ai.ibiko.social.SocialPoster.isVideo(f)) {
                        videos++;
                    } else {
                        stills++;
                    }
                    toGallery(a, f);
                    Uri u = ai.ibiko.main.Shareable.uri(a, f);
                    if (u != null) {
                        uris.add(u);
                    }
                }
            }
            String type = videos > 0 && stills == 0 ? "video/*" : videos > 0 ? "*/*" : "image/*";
            Intent many = new Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putExtra(Intent.EXTRA_TEXT, text)
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ClipboardManager cm = a.getSystemService(ClipboardManager.class);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Post", text)); // most apps drop shared words: pasted instead
            }
            Toast.makeText(a, uris.size() + (videos > 0 && stills == 0 ? (uris.size() == 1 ? " video" : " videos") : " pictures")
                    + ", and the words copied to paste as the caption.", Toast.LENGTH_LONG).show();
            String pkg = "instagram".equals(to) ? "com.instagram.android" : "linkedin".equals(to) ? "com.linkedin.android"
                    : "facebook".equals(to) ? "com.facebook.katana" : "reddit".equals(to) ? "com.reddit.frontpage"
                    : "telegram".equals(to) || "whatsapp".equals(to) ? installed(a.getPackageManager(), apps(to)) : null;
            if (chosen != null) {
                pkg = chosen;
            }
            if (pkg != null) {
                many.setPackage(pkg);
                try {
                    launch(a, many, request);
                    return;
                } catch (RuntimeException notInstalled) {
                    many.setPackage(null);
                }
            }
            launch(a, Intent.createChooser(many, "Share the post"), request);
            return;
        }
        if (picture != null && picture.isFile() && !ai.ibiko.social.SocialPoster.isVideo(picture) && toGallery(a, picture)) {
            // in the gallery too: if the app drops the picture, it is one tap away in any app's photo picker
            Toast.makeText(a, "The picture is in your gallery (Pictures › Ibiko).", Toast.LENGTH_SHORT).show();
        }
        Intent send = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text);
        Uri uri = picture != null && picture.isFile() ? ai.ibiko.main.Shareable.uri(a, picture) : null;
        if (uri != null) {
            send.setType(ai.ibiko.social.SocialPoster.mime(picture)).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            send.setType("text/plain");
        }
        if ("instagram".equals(to) || "linkedin".equals(to) || "facebook".equals(to) || "reddit".equals(to)) {
            ClipboardManager cm = a.getSystemService(ClipboardManager.class);
            if (cm != null) {
                // Instagram and the Facebook app drop shared words: they are pasted instead
                cm.setPrimaryClip(ClipData.newPlainText("Post", text));
                Toast.makeText(a, "The post's words are copied: paste them as the caption.", Toast.LENGTH_LONG).show();
            }
        }
        String app = chosen != null ? chosen : installed(a.getPackageManager(), apps(to));
        try {
            if (app != null) {
                launch(a, send.setPackage(app), request);
            } else {
                Toast.makeText(a, CampaignRunner.shown(to) + " isn't on this phone: pick where to share it.", Toast.LENGTH_SHORT).show();
                launch(a, Intent.createChooser(send, "Share the post"), request);
            }
        } catch (ActivityNotFoundException e) {
            Toast.makeText(a, "Nothing on this phone can share it.", Toast.LENGTH_SHORT).show();
        }
    }

    private static void launch(Activity a, Intent intent, int request) {
        if (request > 0) {
            a.startActivityForResult(intent, request);
        } else {
            a.startActivity(intent);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SHARE) {
            return;
        }
        if (result == RESULT_OK && lookCampaign != null && lookItem != null) {
            ai.ibiko.social.campaign.HandCheck.sharedByHand(getApplicationContext(), lookCampaign, lookItem);
        }
        finish();
    }

    /** A video saved to the phone's gallery (Movies/Ibiko). True when it is there. */
    public static boolean videoToGallery(Context c, File video) {
        android.content.ContentResolver cr = c.getContentResolver();
        Uri videos = android.provider.MediaStore.Video.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY);
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, "ibiko-" + video.getName());
        v.put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_MOVIES + "/Ibiko");
        v.put(android.provider.MediaStore.Video.Media.IS_PENDING, 1);
        Uri at = null;
        try {
            at = cr.insert(videos, v);
            if (at == null) {
                return false;
            }
            try (java.io.OutputStream o = cr.openOutputStream(at)) {
                if (o == null) {
                    cr.delete(at, null, null);
                    return false;
                }
                java.nio.file.Files.copy(video.toPath(), o);
            }
            android.content.ContentValues done = new android.content.ContentValues();
            done.put(android.provider.MediaStore.Video.Media.IS_PENDING, 0);
            cr.update(at, done, null, null);
            return true;
        } catch (java.io.IOException | RuntimeException e) {
            if (at != null) {
                try {
                    cr.delete(at, null, null);
                } catch (RuntimeException ignored) {
                    // nothing more to do
                }
            }
            return false;
        }
    }

    /** A still picture's type from its name. Generated chat pictures are PNG; a wrong type makes the gallery refuse them. */
    static String pictureMime(File picture) {
        String n = picture.getName().toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".png")) {
            return "image/png";
        }
        return n.endsWith(".webp") ? "image/webp" : "image/jpeg";
    }

    /**
     * The post's picture saved to the phone's gallery (Pictures/Ibiko), once: an app that drops a shared picture, or a
     * post the person makes by hand, can pick it from there. True when it is there.
     */
    public static boolean toGallery(Context c, File picture) {
        if (ai.ibiko.social.SocialPoster.isVideo(picture) || picture.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".gif")) {
            return false; // a video or an animation is shared as it is; the gallery copy here is for still pictures
        }
        android.content.ContentResolver cr = c.getContentResolver();
        String name = "ibiko-" + picture.getName();
        Uri images = android.provider.MediaStore.Images.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY);
        try (android.database.Cursor q = cr.query(images, new String[]{android.provider.MediaStore.Images.Media._ID},
                android.provider.MediaStore.Images.Media.DISPLAY_NAME + "=?", new String[]{name}, null)) {
            if (q != null && q.moveToFirst()) {
                return true; // saved before
            }
        } catch (RuntimeException ignored) {
            // can't look: saved again below at worst
        }
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name);
        v.put(android.provider.MediaStore.Images.Media.MIME_TYPE, pictureMime(picture));
        v.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Ibiko");
        v.put(android.provider.MediaStore.Images.Media.IS_PENDING, 1);
        Uri at = null;
        try {
            at = cr.insert(images, v);
            if (at == null) {
                return false;
            }
            try (java.io.OutputStream o = cr.openOutputStream(at)) {
                if (o == null) {
                    cr.delete(at, null, null);
                    return false;
                }
                java.nio.file.Files.copy(picture.toPath(), o);
            }
            android.content.ContentValues done = new android.content.ContentValues();
            done.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0);
            cr.update(at, done, null, null);
            return true;
        } catch (java.io.IOException | RuntimeException e) {
            if (at != null) {
                try {
                    cr.delete(at, null, null);
                } catch (RuntimeException ignored) {
                    // nothing more to undo
                }
            }
            return false;
        }
    }

    /** An app to hand posts for this network to is on the phone. */
    public static boolean canShare(android.content.Context c, String to) {
        return installed(c.getPackageManager(), apps(to)) != null;
    }

    /** The first of {@code apps} that is installed, or null. */
    static String installed(PackageManager pm, String[] apps) {
        for (String p : apps) {
            try {
                pm.getPackageInfo(p, 0);
                return p;
            } catch (PackageManager.NameNotFoundException ignored) {
                // not this one
            }
        }
        return null;
    }

    public static Intent intent(Context c, String campaignId, String itemId) {
        return intent(c, campaignId, itemId, "whatsapp");
    }

    public static Intent intent(Context c, String campaignId, String itemId, String to) {
        return new Intent(c, PostShareActivity.class).putExtra(CAMPAIGN, campaignId).putExtra(ITEM, itemId).putExtra(TO, to);
    }

    /** A post just went out: a notification offers it to WhatsApp Status or a group, one tap (one per campaign). */
    public static void offer(Context c, Campaign camp, Campaign.Item it) {
        notify(c, CHANNEL_WA, "Share to WhatsApp", "A campaign post that went out, ready to share to your WhatsApp Status or a group",
                ("wa-" + camp.id).hashCode(), "Share to WhatsApp Status?", it.text, intent(c, camp.id, it.id, "whatsapp"));
    }

    /** A post for Instagram or LinkedIn is due: a notification hands it to the app, its words ready to paste. */
    public static void offerDue(Context c, Campaign camp, Campaign.Item it) {
        String net = CampaignRunner.shown(it.network);
        notify(c, CHANNEL_DUE, "Posts to share", "A campaign post that is due on a network you post on yourself",
                ("due-" + it.id).hashCode(), "Time to post on " + net + " (" + camp.name + ")",
                "Tap to open " + net + " with the picture; the words are copied for the caption.\n\n" + it.text,
                intent(c, camp.id, it.id, it.network));
    }

    /**
     * A post Ibiko couldn't put out on the network's page itself: handed to the person, one tap opens the network's
     * app with the picture and the words ready (copied too, where the app drops shared words). It isn't lost.
     */
    public static void offerFailed(Context c, Campaign camp, Campaign.Item it, String why) {
        String net = CampaignRunner.shown(it.network);
        if (!it.imagePath.isEmpty() && new File(it.imagePath).isFile()) {
            toGallery(c, new File(it.imagePath)); // ready to pick by hand, whatever the app does with a share
        }
        notify(c, CHANNEL_DUE, "Posts to share", "A campaign post that is due on a network you post on yourself",
                ("due-" + it.id).hashCode(), "Tap to post on " + net + " (" + camp.name + ")",
                "It didn't go out in the background (" + why.replaceAll("^I couldn't post on \\S+ myself: ", "").replaceAll("\\.$", "")
                        + "). Tap and Ibiko posts it on screen, where " + net + "'s page works as it does for you; or share it"
                        + " yourself. The picture is also in your gallery (Pictures › Ibiko).\n\n" + it.text,
                PostingActivity.intent(c, camp.id, it.id), "Share it myself", intent(c, camp.id, it.id, it.network));
    }

    private static void notify(Context c, String channel, String channelName, String about, int id, String title, String text, Intent open) {
        notify(c, channel, channelName, about, id, title, text, open, null, null);
    }

    private static void notify(Context c, String channel, String channelName, String about, int id, String title, String text, Intent open,
            String otherLabel, Intent other) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        if (nm.getNotificationChannel(channel) == null) {
            NotificationChannel ch = new NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription(about);
            nm.createNotificationChannel(ch);
        }
        PendingIntent tap = PendingIntent.getActivity(c, id, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder nb = new Notification.Builder(c, channel)
                .setSmallIcon(ai.ibiko.R.drawable.ic_send)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(tap)
                .setAutoCancel(true);
        if (other != null) {
            PendingIntent second = PendingIntent.getActivity(c, id + 1, other.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            nb.addAction(new Notification.Action.Builder(null, otherLabel, second).build());
        }
        Notification n = nb.build();
        try {
            ai.ibiko.main.Notices.log(c, id, n);
            nm.notify(id, n);
        } catch (SecurityException noPermission) {
            // notifications off: the campaign's posts can still be shared from Social accounts
        }
    }
}
