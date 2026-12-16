package ai.ibiko.chat.ui;

import android.content.Context;
import android.graphics.PorterDuff;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ai.ibiko.social.campaign.Campaign;

/**
 * Round network badges: the network's colour with Ibiko's own line icon in white (a letter for networks without
 * one), and a row of them overlapping slightly, as on a campaign's row and the accounts strip.
 */
final class NetBadges {
    private NetBadges() {
    }

    /** The networks a campaign posts on, in the order they first appear. */
    static List<String> networks(Campaign c) {
        List<String> out = new ArrayList<String>();
        for (Campaign.Item it : c.items) {
            String n = it.network == null ? "" : it.network.trim().toLowerCase(Locale.ROOT);
            if (!n.isEmpty() && !out.contains(n)) {
                out.add(n);
            }
        }
        return out;
    }

    static int colour(String network) {
        switch (network) {
            case "facebook":
                return 0xFF1877F2;
            case "instagram":
                return 0xFFD6336C;
            case "linkedin":
                return 0xFF0A66C2;
            case "whatsapp":
                return 0xFF25A85A;
            case "telegram":
                return 0xFF229ED9;
            case "reddit":
                return 0xFFFF4500;
            case "tiktok":
                return 0xFF161823;
            default:
                return 0xFF26262C; // X and others
        }
    }

    private static int icon(String network) {
        switch (network) {
            case "facebook":
                return ai.ibiko.R.drawable.ic_net_facebook;
            case "x":
                return ai.ibiko.R.drawable.ic_net_x;
            case "instagram":
                return ai.ibiko.R.drawable.ic_net_instagram;
            case "reddit":
                return ai.ibiko.R.drawable.ic_net_reddit;
            case "telegram":
                return ai.ibiko.R.drawable.ic_net_telegram;
            case "threads":
                return ai.ibiko.R.drawable.ic_net_threads;
            default:
                return 0;
        }
    }

    /** One round badge, {@code dp} across, ringed in {@code ring} (the card's colour) so overlapping badges stay apart. */
    static View badge(Context c, String network, int dp, int ring) {
        String n = network == null ? "" : network.trim().toLowerCase(Locale.ROOT);
        FrameLayout b = new FrameLayout(c);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(colour(n));
        bg.setStroke(Ui.dp(c, 2), ring);
        b.setBackground(bg);
        int res = icon(n);
        if (res != 0) {
            ImageView iv = new ImageView(c);
            iv.setImageResource(res);
            iv.setColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);
            int in = Math.round(dp * 0.56f);
            b.addView(iv, new FrameLayout.LayoutParams(Ui.dp(c, in), Ui.dp(c, in), Gravity.CENTER));
        } else {
            String letter = "linkedin".equals(n) ? "in" : n.isEmpty() ? "?" : n.substring(0, 1).toUpperCase(Locale.ROOT);
            TextView t = Ui.text(c, letter, Math.max(9, Math.round(dp * 0.42f)), 0xFFFFFFFF, true);
            t.setGravity(Gravity.CENTER);
            b.addView(t, new FrameLayout.LayoutParams(-1, -1));
        }
        b.setContentDescription(ai.ibiko.social.campaign.CampaignRunner.shown(n));
        return b;
    }

    /** The badges side by side, each over the last by a third of its width. */
    static LinearLayout stack(Context c, List<String> networks, int dp, int ring) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        StringBuilder said = new StringBuilder();
        for (int i = 0; i < networks.size(); i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, dp), Ui.dp(c, dp));
            lp.leftMargin = i == 0 ? 0 : -Ui.dp(c, dp / 3);
            View b = badge(c, networks.get(i), dp, ring);
            b.setElevation(networks.size() - i); // the first on top
            row.addView(b, lp);
            said.append(i == 0 ? "" : ", ").append(ai.ibiko.social.campaign.CampaignRunner.shown(networks.get(i)));
        }
        row.setContentDescription(said.toString());
        return row;
    }
}
