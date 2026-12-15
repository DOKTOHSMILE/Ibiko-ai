package ai.ibiko.social.campaign;

import java.util.Locale;

/**
 * What the owner can do about a post that failed, in plain words, from the reason it failed ("Facebook said: Error
 * validating access token" becomes "paste a new Page token in Settings › Social media and campaigns"). Empty when
 * there is nothing for them to do but wait. Pure Java.
 */
public final class Fix {
    static final String SETTINGS = "Settings › Social media and campaigns";

    private Fix() {
    }

    public static String hint(String why) {
        if (why == null || why.trim().isEmpty()) {
            return "";
        }
        String w = why.toLowerCase(Locale.ROOT);
        if (w.contains("graph api explorer")) {
            return ""; // the reason already says what to do
        }
        if (w.contains("facebook") && (w.contains("access token") || w.contains("session has expired") || w.contains("oauth")
                || w.contains("key couldn't be opened"))) {
            return "paste a new Facebook Page token in " + SETTINGS + ", then tap Check the keys.";
        }
        if (w.contains("facebook") && (w.contains("permission") || w.contains("pages_manage_posts"))) {
            return "the Page token needs pages_manage_posts and pages_read_engagement; make a new one with both in "
                    + "Graph API Explorer and paste it in " + SETTINGS + ".";
        }
        if (w.contains("x said") && (w.contains("unauthorized") || w.contains("401") || w.contains("forbidden")
                || w.contains("403") || w.contains("credits") || w.contains("payment"))) {
            return "check the X token and your X API credits, then paste a new token in " + SETTINGS + ".";
        }
        if (w.contains("signed out") || w.contains("sign in again") || w.contains("sign-in")) {
            return "sign in again under Social accounts.";
        }
        if (w.contains("picture") && (w.contains("isn't on the phone") || w.contains("couldn't be drawn"))) {
            return "open the post and pick its picture again.";
        }
        if (w.contains("handed to you")) {
            return "open the post and tap Share to post it from the app.";
        }
        if (CampaignRunner.passing(why)) {
            return "check the internet; Ibiko already tried again 3 times. Tap Post it again when you're back online.";
        }
        return "";
    }
}
