package ai.ibiko.chat.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/**
 * Opens Ibiko and posts what is due: the link in each calendar event (ibiko://run?campaign=…), and the screen a due
 * post brings up by itself when "Open Ibiko when a post is due" is on. Being on screen keeps the phone from pausing
 * Ibiko while it posts. Shows the campaign (or all campaigns) and leaves.
 */
public final class RunNowActivity extends Activity {
    /** Set when the alarm itself opened this: the run has started already, so it isn't asked for twice. */
    public static final String FROM_ALARM = "from_alarm";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Intent in = getIntent();
        boolean fromAlarm = in != null && in.getBooleanExtra(FROM_ALARM, false);
        if (!fromAlarm && ai.ibiko.social.campaign.CampaignCalendar.keyed(this, in == null ? null : in.getData())) {
            ai.ibiko.social.campaign.CampaignRunner.kick(this);
        }
        String id = campaign(in == null ? null : in.getData());
        Intent show = id.isEmpty() ? new Intent(this, CampaignsActivity.class)
                : new Intent(this, CampaignActivity.class).putExtra(CampaignActivity.EXTRA_ID, id);
        startActivity(show.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)); // one copy, not a pile
        android.widget.Toast.makeText(this, "Posting what is due…", android.widget.Toast.LENGTH_SHORT).show();
        finish();
    }

    /** The campaign in ibiko://run?campaign=…, or "". */
    static String campaign(Uri u) {
        if (u == null || !"ibiko".equals(u.getScheme()) || !"run".equals(u.getHost())) {
            return "";
        }
        String id = u.getQueryParameter("campaign");
        return id == null ? "" : id.replaceAll("[^A-Za-z0-9._-]", "");
    }
}
