package ai.ibiko.chat.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ai.ibiko.R;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignMedia;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.Library;

/**
 * One item of the media library, the way a phone's gallery opens one: the picture (pinch to zoom) or the video (it
 * plays, with its controls), then Share, Use again, Edit and Delete, then its details: what it is, its size on the
 * phone, its width and height and shape, its length, when it was made, who made it and every post that uses it. Delete
 * says first what happens to those posts.
 */
public final class MediaViewActivity extends AppCompatActivity {
    public static final String EXTRA_PATH = "path";
    /** A video Ibiko made for a post (made again before the post goes out, if deleted). */
    public static final String EXTRA_MADE = "made";

    private File file;
    private boolean video, made;
    private VideoView player;
    private ZoomImageView picture;
    private LinearLayout body;

    public static Intent intent(Context c, Library.Media m) {
        return new Intent(c, MediaViewActivity.class).putExtra(EXTRA_PATH, m.path).putExtra(EXTRA_MADE, m.made);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        // the frame (top bar, the stage, the actions row, the details) is res/layout/screen_media.xml
        Screen s = Screen.of(this, R.layout.screen_media);
        String path = getIntent().getStringExtra(EXTRA_PATH);
        file = new File(path == null ? "" : path);
        made = getIntent().getBooleanExtra(EXTRA_MADE, false);
        video = CampaignMedia.moving(file.getPath()) && !file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".gif");
        s.title.setText(video ? "Video" : "Picture");
        body = s.body;
        picture = s.find(R.id.media_picture);
        player = s.find(R.id.media_video);
        setContentView(s.root);
        Ui.fitInsets(s.root);
        if (!file.isFile()) {
            TextView gone = Ui.text(this, "This file isn't on the phone any more.", 16, 0xFFFFFFFF, false);
            gone.setGravity(Gravity.CENTER);
            ((android.widget.FrameLayout) s.find(R.id.media_stage)).addView(gone, new android.widget.FrameLayout.LayoutParams(-1, -1));
            return;
        }
        stage();
        actions(s.find(R.id.media_actions));
        details();
    }

    /** The picture fitted to the stage, or the video playing with its controls. */
    private void stage() {
        if (video) {
            picture.setVisibility(View.GONE);
            player.setVisibility(View.VISIBLE);
            android.widget.MediaController controls = new android.widget.MediaController(this);
            controls.setAnchorView(player);
            player.setMediaController(controls); // play, pause, seek and the time, as any video player has
            player.setVideoURI(Uri.fromFile(file));
            player.setOnPreparedListener(mp -> player.start());
            player.setContentDescription("The video. Tap it for play, pause and the time bar");
        } else {
            Bitmap b = ImageViewActivity.decode(file.getPath(), Math.max(getResources().getDisplayMetrics().widthPixels,
                    getResources().getDisplayMetrics().heightPixels) * 2);
            if (b != null) {
                picture.setImageBitmap(b);
            }
        }
    }

    /** Share, Use again, Edit, Delete: each an icon over its name. */
    private void actions(LinearLayout row) {
        row.addView(action(R.drawable.ic_share, "Share", "media_share", this::share), new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(action(R.drawable.ic_copy, "Use again", "media_use", this::useAgain), new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(action(R.drawable.ic_edit, "Edit", "media_edit", this::edit), new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(action(R.drawable.ic_delete, "Delete", "media_delete", this::delete), new LinearLayout.LayoutParams(0, -2, 1f));
    }

    private View action(int icon, String label, String tag, Runnable tap) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setTag(tag);
        b.setMinimumHeight(Ui.dp(this, 56));
        boolean danger = "media_delete".equals(tag);
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setImageTintList(android.content.res.ColorStateList.valueOf(danger ? 0xFFE5484D : Ui.TEXT));
        b.addView(i, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        b.addView(Ui.text(this, label, 12, danger ? 0xFFE5484D : Ui.TEXT, false));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf((Ui.TEXT & 0x00FFFFFF) | 0x22000000), null, null));
        b.setContentDescription(label);
        b.setOnClickListener(v -> tap.run());
        return b;
    }

    /** What it is, how big, its shape, its length, when and by whom it was made, and where it is used. */
    void details() {
        body.removeAllViews();
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        String kind = dot < 0 ? "" : name.substring(dot + 1).toUpperCase(java.util.Locale.ROOT);
        Library.Media m = media();
        int[] wh = size();
        row("Type", (video ? "Video" : "Picture") + (kind.isEmpty() ? "" : " · " + kind));
        row("Size on the phone", Library.size(file.length()));
        if (wh != null) {
            row("Width and height", wh[0] + " × " + wh[1] + " pixels · " + shape(wh[0], wh[1]));
        }
        if (video) {
            long ms = length();
            if (ms > 0) {
                row("Length", VideoTile.length(ms));
            }
        }
        row("Made", new java.text.SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", java.util.Locale.ENGLISH)
                .format(new java.util.Date(file.lastModified())));
        row("Made by", made ? "Ibiko, as the video for a post" : own() ? "You (added to a campaign)" : "Ibiko, drawn for a post");
        List<String> used = m == null ? Collections.<String>emptyList() : m.usedBy;
        body.addView(Ui.text(this, used.isEmpty() ? "Not used by a post" : "Used by", 14, Ui.SUB, false), Ui.wide(this, 16));
        for (String u : used) {
            body.addView(Ui.text(this, u, 15, Ui.TEXT, false), Ui.wide(this, 4));
        }
        final Campaign c = m == null || m.campaign.isEmpty() ? null : CampaignRunner.store(this).get(m.campaign);
        if (c != null) {
            TextView open = Ui.button(this, "Open the campaign: " + c.name, false);
            open.setTag("media_open_campaign");
            open.setOnClickListener(v -> startActivity(new Intent(this, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, c.id)));
            body.addView(open, Ui.wide(this, 12));
        }
        body.addView(Ui.text(this, "File: " + name, 12, Ui.SUB, false), Ui.wide(this, 16));
    }

    private void row(String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setTag("media_detail");
        r.addView(Ui.text(this, label, 14, Ui.SUB, false), new LinearLayout.LayoutParams(0, -2, 0.45f));
        TextView v = Ui.text(this, value, 15, Ui.TEXT, false);
        r.addView(v, new LinearLayout.LayoutParams(0, -2, 0.55f));
        body.addView(r, Ui.wide(this, 10));
    }

    /** The shape by its sides: "tall 9:16", "feed 4:5", "square", "wide 16:9", or the plain ratio. */
    static String shape(int w, int h) {
        if (w <= 0 || h <= 0) {
            return "";
        }
        double r = (double) w / h;
        if (Math.abs(r - 9.0 / 16) < 0.02) {
            return "tall 9:16";
        }
        if (Math.abs(r - 4.0 / 5) < 0.02) {
            return "feed 4:5";
        }
        if (Math.abs(r - 1) < 0.02) {
            return "square";
        }
        if (Math.abs(r - 16.0 / 9) < 0.02) {
            return "wide 16:9";
        }
        if (Math.abs(r - 3.0 / 4) < 0.02) {
            return "3:4";
        }
        if (Math.abs(r - 4.0 / 3) < 0.02) {
            return "4:3";
        }
        return r < 1 ? "tall" : "wide";
    }

    /** The width and height in pixels, or null when they can't be read. */
    private int[] size() {
        if (!video) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(file.getPath(), o);
            return o.outWidth > 0 ? new int[] {o.outWidth, o.outHeight} : null;
        }
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(file.getPath());
            int w = Integer.parseInt(String.valueOf(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)));
            int h = Integer.parseInt(String.valueOf(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)));
            String rot = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            return "90".equals(rot) || "270".equals(rot) ? new int[] {h, w} : new int[] {w, h};
        } catch (RuntimeException e) {
            return null;
        } finally {
            try {
                r.release();
            } catch (Exception ignored) {
                // nothing to free
            }
        }
    }

    private long length() {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(file.getPath());
            return Long.parseLong(String.valueOf(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)));
        } catch (RuntimeException e) {
            return 0;
        } finally {
            try {
                r.release();
            } catch (Exception ignored) {
                // nothing to free
            }
        }
    }

    /** The file as the library lists it (its uses), or null. */
    private Library.Media media() {
        for (Library.Media m : Library.media(CampaignRunner.store(this).all(), p -> new File(p).isFile())) {
            if (m.path.equals(file.getPath())) {
                return m;
            }
        }
        return null;
    }

    /** The owner's own file (added to a campaign), not one Ibiko drew or made. */
    private boolean own() {
        for (Campaign c : CampaignRunner.store(this).all()) {
            if (c.media.contains(file.getPath())) {
                return true;
            }
            for (Campaign.Item it : c.items) {
                if (it.photos.contains(file.getPath()) || file.getPath().equals(it.ownPhoto)
                        || (it.own && file.getPath().equals(it.imagePath))) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------ actions

    private void share() {
        try {
            Uri u = ai.ibiko.main.Shareable.uri(this, file);
            Intent send = new Intent(Intent.ACTION_SEND).setType(video ? "video/*" : "image/*")
                    .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share"));
        } catch (RuntimeException e) {
            Toast.makeText(this, "It couldn't be shared.", Toast.LENGTH_SHORT).show();
        }
    }

    /** Puts the file on the next posts of a running or draft campaign (or its pool, for posts still to be written). */
    private void useAgain() {
        final List<Campaign> open = new ArrayList<Campaign>();
        for (Campaign c : CampaignRunner.store(this).all()) {
            if (c.status != Campaign.Status.DONE && c.deletedAt == 0) {
                open.add(c);
            }
        }
        if (open.isEmpty()) {
            Toast.makeText(this, "No running or draft campaign to put it on.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[open.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = open.get(i).name;
        }
        new AlertDialog.Builder(this).setTitle("Use it on").setItems(names, (d, which) -> {
            Campaign c = open.get(which);
            String said = CampaignMedia.place(c, Collections.singletonList(file.getPath()));
            try {
                CampaignRunner.store(this).put(c);
                Toast.makeText(this, c.name + ": " + said, Toast.LENGTH_LONG).show();
            } catch (java.io.IOException e) {
                Toast.makeText(this, "It couldn't be saved. Try again.", Toast.LENGTH_SHORT).show();
            }
            details();
        }).show();
    }

    private static final int EDIT_DESIGN = 41;

    /** The post this picture was drawn for, when its picture is a flier the model designed; null otherwise. */
    private Campaign.Item flierItem(Campaign c) {
        for (Campaign.Item it : c.items) {
            if (file.getPath().equals(it.imagePath) && !ai.ibiko.social.campaign.FlierDesign.layersOf(it.imageHtml).isEmpty()) {
                return it;
            }
        }
        return null;
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == EDIT_DESIGN && result == RESULT_OK) {
            recreate(); // the flier was drawn again: show it as it is now
        }
    }

    /** Turn a picture, or change the post it belongs to (its words, design or video) on its campaign's page. */
    private void edit() {
        final List<String> labels = new ArrayList<String>();
        final List<Runnable> does = new ArrayList<Runnable>();
        if (!video) {
            labels.add("Turn right");
            does.add(() -> turn(90));
            labels.add("Turn left");
            does.add(() -> turn(-90));
        }
        Library.Media m = media();
        final Campaign c = m == null || m.campaign.isEmpty() ? null : CampaignRunner.store(this).get(m.campaign);
        final Intent design = c == null || video ? null : FlierEditActivity.of(this, c, flierItem(c));
        if (design != null) {
            labels.add("Edit the design (move, resize, retype)");
            does.add(() -> startActivityForResult(design, EDIT_DESIGN));
        }
        if (c != null) {
            labels.add(video ? "Change the post's words or video" : "Change the post's words or design");
            does.add(() -> startActivity(new Intent(this, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, c.id)));
        }
        if (made && c != null) {
            labels.add("Make the video again");
            does.add(() -> remake(c));
        }
        if (labels.isEmpty()) {
            Toast.makeText(this, "This video isn't on a campaign, so there is nothing here to change.", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Edit").setItems(labels.toArray(new String[0]),
                (d, which) -> does.get(which).run()).show();
    }

    /** Turns the picture a quarter and saves it in place, off the main thread. */
    private void turn(final int degrees) {
        Toast.makeText(this, "Turning it…", Toast.LENGTH_SHORT).show();
        ai.ibiko.Background.job(() -> {
            boolean ok = false;
            try {
                Bitmap b = android.graphics.BitmapFactory.decodeFile(file.getPath());
                if (b != null) {
                    android.graphics.Matrix mx = new android.graphics.Matrix();
                    mx.postRotate(degrees);
                    Bitmap t = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), mx, true);
                    boolean png = file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".png");
                    File tmp = new File(file.getPath() + ".turn");
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                        ok = t.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 92, out);
                    }
                    ok = ok && tmp.renameTo(file);
                    tmp.delete();
                }
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
                ok = false;
            }
            final boolean done = ok;
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                Toast.makeText(this, done ? "Turned and saved." : "It couldn't be turned.", Toast.LENGTH_SHORT).show();
                stage();
                details();
            });
        });
    }

    /** Deletes the made video; Ibiko makes it again in the background for posts still to go out. */
    private void remake(Campaign c) {
        if (!file.delete()) {
            Toast.makeText(this, "It couldn't be removed to make again.", Toast.LENGTH_SHORT).show();
            return;
        }
        CampaignRunner.videosAhead(getApplicationContext(), c);
        Toast.makeText(this, "Making the video again. It shows in the library when it is ready.", Toast.LENGTH_LONG).show();
        finish();
    }

    /** Asks first, saying what happens to the posts that use it, then deletes it and takes it off them. */
    private void delete() {
        List<Campaign> all = CampaignRunner.store(this).all();
        CampaignMedia.Uses uses = CampaignMedia.uses(all, file.getPath());
        new AlertDialog.Builder(this).setTitle(video ? "Delete this video?" : "Delete this picture?")
                .setMessage(CampaignMedia.warning(uses, video, made))
                .setPositiveButton("Delete", (d, w) -> {
                    gone(this, Collections.singletonList(file.getPath()));
                    Toast.makeText(this, video ? "Video deleted." : "Picture deleted.", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .setNegativeButton("Keep", null)
                .show();
    }

    /** Deletes the files and takes them off the campaigns' posts still to go out and their pools. */
    static void gone(Context ctx, List<String> paths) {
        for (Campaign c : CampaignRunner.store(ctx).all()) {
            boolean changed = false;
            for (String p : paths) {
                changed |= CampaignMedia.forget(c, p);
            }
            if (changed) {
                try {
                    CampaignRunner.store(ctx).put(c);
                } catch (java.io.IOException e) {
                    // the file still goes; the post draws a new picture when it finds it missing
                }
            }
        }
        for (String p : paths) {
            new File(p).delete();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null && player.isPlaying()) {
            player.pause();
        }
    }

    @Override
    protected void onDestroy() {
        if (player != null) {
            player.stopPlayback();
        }
        super.onDestroy();
    }
}
