package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignMedia;
import ai.ibiko.social.campaign.CampaignRunner;

/**
 * Adds the person's own photos to one post: the gallery opens with several to pick; they are kept with the campaign
 * and posted with the post's own picture, in the order picked (X takes four in all, Facebook ten). No screen of its own.
 */
public final class PostPhotosActivity extends Activity {
    static final String CAMPAIGN = "campaign", ITEM = "item";
    private static final int PICK = 7410;
    /** Pictures a post may carry besides its own. */
    static final int MOST = 9;

    static void start(Activity a, Campaign c, Campaign.Item it) {
        a.startActivity(new Intent(a, PostPhotosActivity.class).putExtra(CAMPAIGN, c.id).putExtra(ITEM, it.id));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved == null) {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                startActivityForResult(pick, PICK);
            } catch (RuntimeException e) {
                Toast.makeText(this, "No gallery to pick photos from.", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null) {
            finish();
            return;
        }
        final List<Uri> picked = new ArrayList<Uri>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                picked.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            picked.add(data.getData());
        }
        final String campaignId = getIntent().getStringExtra(CAMPAIGN), itemId = getIntent().getStringExtra(ITEM);
        final android.content.Context app = getApplicationContext();
        for (Uri u : picked) {
            try {
                // the picker's grant ends with this screen: kept so the copy below can still read them
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException | IllegalArgumentException notPersistable) {
                // some pickers don't offer it: copied straight away below
            }
        }
        Toast.makeText(this, "Adding " + picked.size() + (picked.size() == 1 ? " photo…" : " photos…"), Toast.LENGTH_SHORT).show();
        finish();
        ai.ibiko.Background.job(() -> {
            String said;
            try {
                said = add(app, campaignId, itemId, CampaignMedia.bring(app, campaignId, picked));
            } catch (RuntimeException e) {
                said = "The photos couldn't be added (" + e.getClass().getSimpleName() + "). Try again.";
            }
            final String told = said;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> Toast.makeText(app, told, Toast.LENGTH_LONG).show());
        }, "ibiko-post-photos").start();
    }

    /** Puts the photos on the post (stills only, up to {@link #MOST}); what happened, in words. */
    static String add(android.content.Context c, String campaignId, String itemId, List<String> files) {
        Campaign camp = CampaignRunner.store(c).get(campaignId);
        if (camp == null) {
            return "That campaign isn't here any more.";
        }
        Campaign.Item it = null;
        for (Campaign.Item i : camp.items) {
            if (i.id.equals(itemId)) {
                it = i;
            }
        }
        if (it == null) {
            return "That post isn't in the campaign any more.";
        }
        int added = 0, skipped = 0;
        for (String f : files) {
            if (CampaignMedia.moving(f) || it.photos.size() >= MOST) {
                skipped++;
                continue;
            }
            it.photos.add(f);
            added++;
        }
        try {
            CampaignRunner.store(c).put(camp);
        } catch (java.io.IOException e) {
            return "The photos couldn't be saved with the post.";
        }
        return added + (added == 1 ? " photo added" : " photos added") + " to the post (" + (it.photos.size() + 1) + " pictures in all"
                + ("x".equals(it.network) ? "; X shows the first four" : "") + ")."
                + (skipped > 0 ? " " + skipped + " left out (a video, or more than " + MOST + ")." : "");
    }
}
