package ai.ibiko.social.campaign;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.ibiko.brain.MiniJson;
import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;

/**
 * Marketing by prompt, from any chat ({@code §CM}): the brain reads the recent conversation and Ibiko drafts the
 * campaign with the owner, with no screen to fill in. A new campaign is planned from the words ("a week of posts for
 * my bakery on Facebook and X", or a few messages that build up to that); a running one is changed through its studio
 * (posts rewritten, added, held, moved; settings; approval); campaigns are reported; ads are planned; a business
 * profile is kept. Nothing is posted until a plan is approved, and Ibiko never spends money: ads open in each
 * network's own Ads Manager.
 */
public final class CampaignCommand {
    static final String SYSTEM = "You run the owner's social media marketing inside the Ibiko app. Read what they want and"
            + " reply with one JSON object only: {\"reply\":\"one or two friendly sentences\",\"do\":\"new|change|list|digest|ads|brand|rivals|none\","
            + "\"campaign\":\"<id from the list>\",\"instruction\":\"<for change: what to do to that campaign, in plain words>\","
            + "\"brief\":{\"business\":\"\",\"offer\":\"\",\"audience\":\"\",\"goal\":\"\",\"tone\":\"\",\"link\":\"\",\"whatsapp\":\"\","
            + "\"facts\":\"\",\"avoid\":\"\",\"hashtags\":\"\",\"name\":\"\",\"postFrom\":\"\",\"postTo\":\"\",\"days\":7,\"perDay\":1,\"videos\":false,\"mix\":false,\"explainer\":false,\"networks\":[\"<only the networks listed as signed in, unless the owner names others>\"],\"brand\":\"<id>\"},"
            + "\"ads\":{\"budget\":50000,\"currency\":\"NGN\",\"days\":7,\"networks\":[\"META\",\"GOOGLE\",\"TIKTOK\",\"LINKEDIN\",\"X\"],"
            + "\"launched\":[\"META\"]},\"images\":\"use|generate\",\"music\":\"upbeat|calm|own|none|<empty when not mentioned>\","
            + "\"brand\":{\"id\":\"<id, or empty for a new business>\",\"name\":\"\",\"about\":\"\",\"voice\":\"\",\"audience\":\"\","
            + "\"facts\":\"\",\"avoid\":\"\",\"competitors\":\"\"}}."
            + " new: start a new campaign once they want it planned and the business or the offer is known (fill brief from"
            + " the recent chat and the saved business; never invent prices, facts or hashtags; leave unknown parts empty)."
            + " While they are still drafting (help me draft, what should we post, no business and no offer yet), do is none"
            + " and reply asks the one next thing. brief.name is the campaign name they gave, empty when they didn't name it."
            + " brief.postFrom and brief.postTo are the local hours they want posts between, as HH:mm, both empty when they"
            + " didn't set hours. brief.hashtags are only tags they wrote. change: anything about one existing campaign: its posts (rewrite, add, remove,"
            + " hold, let go, move), pausing, resuming, approving its plan, how it replies to comments and WhatsApp chats,"
            + " its goal, its facts. list: how the campaigns are doing. digest: the day's summary (posts out, skipped, leads,"
            + " tomorrow's posts), or turning the daily summary on or off. ads: plan paid ads for a campaign (Ibiko never"
            + " spends; the owner pays and runs them in each network's own ads account; launched lists networks the owner"
            + " says they have paid for and started). images: use when they sent pictures in this chat and did not ask for"
            + " new ones to be drawn (videos they sent count too), generate when they want them made. brief.videos: true when they"
            + " want videos, reels or TikToks: each post then goes out as a short video made from its pictures. brief.mix: true when they want videos and pictures mixed in one campaign (posts take turns). music: what plays"
            + " under those videos (own: the song they sent in this chat); it turns the videos on. brief.explainer: true when"
            + " they want presentation or explainer videos: slides with captions, read aloud by a voice. brand: save or change a business profile. rivals: check what the competitors are posting (brand.id: the business;"
            + " brand.competitors: any competitor names they give now). none: just"
            + " answer in reply. Pick the campaign they name; if they name none and one is running or waiting, that one."
            + " Leave out parts you don't use.";

    private CampaignCommand() {
    }

    /** What the brain sees: the campaigns, the saved businesses and the accounts, then the owner's words. */
    static String prompt(List<Campaign> campaigns, List<Brand> brands, List<String> networks, String said) {
        return prompt(campaigns, brands, networks, said, 0);
    }

    static String prompt(List<Campaign> campaigns, List<Brand> brands, List<String> networks, String said, int sent) {
        return prompt(campaigns, brands, networks, new ArrayList<String>(), said, sent);
    }

    /** As above, with the networks Ibiko can't reach ({@code away}: not signed in, no app), whose posts are skipped. */
    static String prompt(List<Campaign> campaigns, List<Brand> brands, List<String> networks, List<String> away, String said, int sent) {
        return prompt(campaigns, brands, networks, away, said, sent, "");
    }

    /**
     * As above, with the recent chat ({@code earlier}) so a brief built over several messages is read as one,
     * not only the last line.
     */
    static String prompt(List<Campaign> campaigns, List<Brand> brands, List<String> networks, List<String> away, String said, int sent,
            String earlier) {
        StringBuilder s = new StringBuilder("Campaigns:\n");
        for (Campaign c : campaigns) {
            s.append("- ").append(c.id).append(": ").append(c.name).append(" · ").append(c.status.name().toLowerCase(Locale.US))
                    .append(" · ").append(c.progress()).append('\n');
        }
        if (campaigns.isEmpty()) {
            s.append("(none)\n");
        }
        s.append("Saved businesses:\n");
        for (Brand b : brands) {
            s.append("- ").append(b.id).append(": ").append(b.business()).append(b.facts.isEmpty() ? "" : " · facts: " + b.facts)
                    .append('\n');
        }
        if (brands.isEmpty()) {
            s.append("(none)\n");
        }
        s.append("Pictures the owner sent in this chat: ").append(sent).append('\n');
        s.append("Accounts Ibiko posts from: ").append(networks.isEmpty() ? "none signed in" : String.join(", ", networks))
                .append(" (plan only for these, unless the owner names another network)\n")
                .append(away.isEmpty() ? "" : "Not signed in, so their posts are skipped: " + String.join(", ", away) + "\n");
        if (earlier != null && !earlier.trim().isEmpty()) {
            s.append("Recent chat (finish the brief from this; the last line is what they just said):\n")
                    .append(earlier.trim()).append('\n');
        }
        s.append("\nThe owner says: ").append(said == null ? "" : said.trim());
        return s.toString();
    }

    /** Carries out the owner's words; returns what to say. Blocks (the brain, a studio change): call it off the main thread. */
    public static String run(Context ctx, String said, CampaignPlanner.Brain brain) {
        return run(ctx, said, brain, new ArrayList<String>());
    }

    /**
     * As above, with the pictures the owner sent in this chat ({@code images}, files on the phone): put on the
     * campaign's posts when they ask for them to be used.
     */
    public static String run(Context ctx, String said, CampaignPlanner.Brain brain, List<String> images) {
        return run(ctx, said, brain, images, "");
    }

    /**
     * As above. {@code earlier} is the recent chat before this message, so a campaign drafted over several replies
     * is planned from the whole of it.
     */
    public static String run(Context ctx, String said, CampaignPlanner.Brain brain, List<String> images, String earlier) {
        Context app = ctx.getApplicationContext();
        if (brain == null) {
            return "That needs an API key. My own model answers the chat; it doesn't plan a campaign yet.";
        }
        List<Campaign> all = CampaignRunner.store(app).all();
        List<Brand> brands = CampaignRunner.brands(app).all();
        List<String> nets = new ArrayList<String>();
        for (SocialAccounts.Account a : usable(app)) {
            nets.add(a.label + " (" + a.platform.shown + ")");
        }
        for (String n : shareable(app, said)) {
            nets.add(CampaignRunner.shown(n) + " (shared from its app)");
        }
        // a song sent in the chat is for the videos' music; the rest are pictures and videos for the posts
        String song = "";
        List<String> pictures = new ArrayList<String>();
        for (String p : images) {
            if (ClipMusic.isAudio(p)) {
                song = p;
            } else {
                pictures.add(p);
            }
        }
        images = pictures;
        if (CampaignControls.postNowAsked(said)) {
            Campaign live = CampaignControls.theOne(all);
            if (live == null) {
                return "Which campaign should I post from? " + names(all);
            }
            Campaign.Item it = CampaignControls.next(live);
            if (it == null) {
                return "There's no post waiting to go out" + (live.name == null || live.name.isEmpty() ? "." : " on " + live.name + ".");
            }
            android.content.Intent open = ai.ibiko.chat.ui.PostingActivity.intent(app, live.id, it.id);
            open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            app.startActivity(open);
            return "Posting the next one now on " + CampaignRunner.shown(it.network) + ". You'll see the picture and the words go in, then Post.";
        }
        if (CampaignControls.contentAsked(said)) {
            Campaign live = CampaignControls.theOne(all);
            if (live == null) {
                return "Which campaign? " + names(all);
            }
            return CampaignControls.listing(live);
        }
        if (CampaignControls.howAsked(said)) {
            return digest(app, said);
        }
        Map<String, Object> m = CampaignPlanner.json(brain.ask(SYSTEM, prompt(all, brands, nets, away(app, said),
                song.isEmpty() ? said : said + "\n(They also sent a song in this chat.)", images.size(), earlier), 1500));
        if (m == null) {
            return "I couldn't work out what to do with the campaigns. Say it another way?";
        }
        String reply = MiniJson.str(m.get("reply"), "").trim();
        String what = MiniJson.str(m.get("do"), "none");
        Campaign c = pick(all, MiniJson.str(m.get("campaign"), ""));
        String music = MiniJson.str(m.get("music"), "").trim().toLowerCase(Locale.US);
        if (!music.matches("upbeat|calm|own|none")) {
            music = ""; // not asked about: left as it is
        }
        String picturesFlag = MiniJson.str(m.get("images"), "");
        boolean useImages = useSent(picturesFlag, said, !images.isEmpty());
        switch (what) {
            case "new": {
                Campaign was = latest(app);
                String made = create(app, MiniJson.obj(m.get("brief")), brands, useImages ? images : new ArrayList<String>(), said, earlier);
                Map<String, Object> ad = MiniJson.obj(m.get("ads"));
                Campaign fresh = latest(app);
                if (fresh != null && was != null && fresh.id.equals(was.id)) {
                    fresh = null; // no new campaign was made: the ads and music aren't put on an older one
                }
                if (fresh != null && MiniJson.num(ad.get("budget"), 0) > 0) {
                    made = join(made, ads(app, fresh, ad, brain)); // "run it for 50,000": the paid ads planned with it
                }
                if (fresh != null && !music.isEmpty()) {
                    made = join(made, music(app, fresh, music, song));
                }
                return join(reply, made);
            }
            case "change":
                if (c == null) {
                    return join(reply, "Which campaign? " + names(all));
                }
                String instruction = MiniJson.str(m.get("instruction"), "").trim();
                String pics = join(useImages ? pictures(app, c, images) : "", music.isEmpty() ? "" : music(app, c, music, song));
                Map<String, Object> launched = MiniJson.obj(m.get("ads"));
                String paid = launched(app, c, MiniJson.strings(launched.get("launched")));
                if (instruction.isEmpty() && (!pics.isEmpty() || !paid.isEmpty())) {
                    return join(reply, join(pics, paid));
                }
                return join(reply, join(join(pics, paid), change(app, c, instruction.isEmpty() ? said : instruction)));
            case "digest":
                return join(reply, digest(app, said));
            case "list":
                return join(reply, report(all));
            case "ads":
                if (c == null) {
                    return join(reply, "Which campaign are the ads for? " + names(all));
                }
                Map<String, Object> ad = MiniJson.obj(m.get("ads"));
                if (!MiniJson.strings(ad.get("launched")).isEmpty() && MiniJson.num(ad.get("budget"), 0) <= 0) {
                    return join(reply, launched(app, c, MiniJson.strings(ad.get("launched"))));
                }
                return join(reply, ads(app, c, ad, brain));
            case "brand":
                return join(reply, brand(app, MiniJson.obj(m.get("brand"))));
            case "rivals":
                return join(reply, rivals(app, MiniJson.obj(m.get("brand")), brands, brain));
            default:
                return reply.isEmpty() ? "Tell me what to do with your campaigns." : reply;
        }
    }

    /** The campaign by id; else the one running or waiting when there is only one such. */
    static Campaign pick(List<Campaign> all, String id) {
        for (Campaign c : all) {
            if (c.id.equals(id)) {
                return c;
            }
        }
        Campaign only = null;
        for (Campaign c : all) {
            if (c.status != Campaign.Status.DONE) {
                if (only != null) {
                    return null;
                }
                only = c;
            }
        }
        return only;
    }

    /** Signed-in accounts Ibiko posts from by itself. The wizard lists these. */
    public static List<SocialAccounts.Account> usable(Context c) {
        List<SocialAccounts.Account> out = new ArrayList<SocialAccounts.Account>();
        for (SocialAccounts.Account a : SocialWeb.accounts(c).all()) {
            boolean api = ai.ibiko.social.ApiPoster.ready(c, a.platform); // Instagram too, through the Meta key
            if ((a.signedIn || api) && (a.platform == Platform.X || a.platform == Platform.FACEBOOK || api)) {
                out.add(a);
            }
        }
        return out;
    }

    /** A new campaign from the brain's brief: planned in the background, waiting for approval. */
    static String create(Context app, Map<String, Object> b, List<Brand> brands, List<String> images) {
        return create(app, b, brands, images, "");
    }

    /** The day's summary now, or the daily summary turned on or off as asked. */
    static String digest(Context app, String said) {
        String w = said == null ? "" : said.toLowerCase(Locale.US);
        if (w.matches("(?s).*\\b(stop|turn off|switch off|no more|disable|don't send)\\b.*")) {
            Digest.setOn(app, false);
            return "The daily summary is off. Ask for it any time, or say \u201cturn on the daily summary\u201d.";
        }
        boolean turnOn = w.matches("(?s).*\\b(turn on|switch on|enable|start sending|send me)\\b.*(daily|every day|summary|digest).*");
        if (turnOn) {
            Digest.setOn(app, true);
        }
        String d = Digest.now(app);
        return (turnOn ? "The daily summary is on: it comes every evening at 8.\n\n" : "")
                + (d.isEmpty() ? "Nothing to report yet: no campaign is running and there are no leads." : d);
    }

    /** The networks Ibiko can't post to or hand a post to now (not signed in here, no app): skipped, and said so. */
    static List<String> away(Context app, String said) {
        java.util.Set<String> reach = new java.util.HashSet<String>(shareable(app, said));
        for (SocialAccounts.Account a : usable(app)) {
            reach.add(a.platform.name().toLowerCase(Locale.ROOT));
        }
        List<String> out = new ArrayList<String>();
        for (String n : new String[]{"facebook", "x", "instagram", "reddit", "telegram", "whatsapp", "linkedin", "tiktok", "threads"}) {
            if (!reach.contains(n)) {
                out.add(CampaignRunner.shown(n));
            }
        }
        return out;
    }

    /** The networks the owner shares on from their own app: those signed in here, and any they name now. */
    public static List<String> shareable(Context app, String said) {
        java.util.Set<Platform> in = new java.util.HashSet<Platform>();
        for (SocialAccounts.Account a : SocialWeb.accounts(app).all()) {
            if (a.signedIn) {
                in.add(a.platform);
            }
        }
        java.util.Set<String> apps = new java.util.HashSet<String>();
        for (String n : new String[]{"telegram", "whatsapp", "tiktok", "threads"}) {
            if (ai.ibiko.chat.ui.PostShareActivity.canShare(app, n)) {
                apps.add(n);
            }
        }
        List<String> out = shareable(in, apps, said);
        if (ai.ibiko.social.ApiPoster.ready(app, Platform.INSTAGRAM)) {
            out.remove("instagram"); // posted through the Meta key, not handed over
        }
        if (ai.ibiko.social.ApiPoster.ready(app, Platform.THREADS)) {
            out.remove("threads"); // posted through the Threads key
        }
        return out;
    }

    static List<String> shareable(java.util.Set<Platform> signedIn, String said) {
        return shareable(signedIn, new java.util.HashSet<String>(), said);
    }

    /** As above, knowing the share apps on the phone ({@code apps}: "telegram", "whatsapp"). */
    static List<String> shareable(java.util.Set<Platform> signedIn, java.util.Set<String> apps, String said) {
        String w = said == null ? "" : said.toLowerCase(Locale.US);
        List<String> out = new ArrayList<String>();
        if (signedIn.contains(Platform.INSTAGRAM) || w.matches("(?s).*\\b(instagram|insta|ig)\\b.*")) {
            out.add("instagram");
        }
        if (signedIn.contains(Platform.REDDIT) || w.matches("(?s).*\\breddit\\b.*")) {
            out.add("reddit");
        }
        if (w.matches("(?s).*\\blinked ?in\\b.*")) {
            out.add("linkedin"); // no LinkedIn sign-in in the app: only when the owner asks for it
        }
        if (signedIn.contains(Platform.TELEGRAM) || apps.contains("telegram") || w.matches("(?s).*\\btelegram\\b.*")) {
            out.add("telegram"); // a channel, group or story: the owner picks in Telegram
        }
        // TikTok and Threads: handed over in their own app, ready to send, only when the owner names them (their app
        // being on the phone alone doesn't put every campaign there)
        if (w.matches("(?s).*\\b(tik ?tok)\\b.*")) {
            out.add("tiktok");
        }
        if (w.matches("(?s).*\\bthreads\\b.*")) {
            out.add("threads");
        }
        if (apps.contains("whatsapp") || w.matches("(?s).*\\bwhats ?app\\b.*")) {
            out.add("whatsapp"); // the owner's WhatsApp Status
        }
        return out;
    }

    /** Pictures they already sent go on the campaign. Asking for pictures to be drawn does not attach those files. */
    static boolean useSent(String flag, String said, boolean has) {
        if (!has || "generate".equals(flag)) {
            return false;
        }
        if ("use".equals(flag)) {
            return true;
        }
        if (said == null) {
            return false;
        }
        String w = said.toLowerCase(Locale.US);
        if (w.matches("(?s).*\\b(draw|generate|design)\\b(?:\\s+\\w+){0,4}\\s+(?:new |some )?(pictures?|photos?|images?|pics)\\b.*")
                && !w.matches("(?s).*\\b(my|these)\\s+(pictures?|photos?|images?|pics)\\b.*")) {
            return false;
        }
        return w.matches("(?s).*\\b(use|put|add|attach|with)\\b(?:\\s+\\w+){0,3}\\s+(?:my |these |the )?(pictures?|photos?|images?|pics)\\b.*")
                || w.matches("(?s).*\\b(my|these)\\s+(pictures?|photos?|images?|pics)\\b.*");
    }

    /**
     * What the owner said about this campaign that a one-shot brief would drop: the name they gave it, the hours
     * posts may go out, and hashtags they wrote. A blank name is still named by the plan. Hours in the brief win;
     * otherwise they are read from {@code said} ("17:00", "5pm to 9pm", "5 to 9", "evenings").
     */
    static void fromChat(Campaign c, Map<String, Object> b) {
        fromChat(c, b, "");
    }

    static void fromChat(Campaign c, Map<String, Object> b, String said) {
        String asked = MiniJson.str(b.get("name"), "").trim().replaceAll("\\s+", " ");
        if (asked.isEmpty()) {
            asked = nameIn(said); // the model left it out: the name the owner said still wins over the plan's
        }
        if (!asked.isEmpty()) {
            c.nameSet = true;
            c.name = asked.length() > 50 ? asked.substring(0, 50).trim() + "…" : asked;
        }
        int from = clockMinute(b.get("postFrom"));
        int to = clockMinute(b.get("postTo"));
        if (!CampaignPlanner.openWindow(from, to)) {
            int[] heard = hoursIn(said);
            if (heard != null) {
                from = heard[0];
                to = heard[1];
            }
        }
        if (CampaignPlanner.openWindow(from, to)) {
            c.postFrom = from;
            c.postTo = to;
            java.util.TimeZone zone = java.util.TimeZone.getDefault();
            c.startAt = CampaignPlanner.fit(c.startAt, 1, CampaignPlanner.minuteOf(c.startAt, zone), zone, from, to);
        }
        String tags = Hashtags.joinTags(MiniJson.str(b.get("hashtags"), ""), Hashtags.written(said));
        if (!tags.isEmpty()) {
            c.brief.hashtags = tags;
        }
    }

    private static final java.util.regex.Pattern NAMED = java.util.regex.Pattern.compile(
            "(?i)\\b(?:call(?:ed)?\\s+it|name(?:d)?\\s+it|named|called|titled)\\s+[\"'\u201C\u2018]?([^\"'\u201D\u2019.,;:!?\\n]{2,50})");

    /** The name the owner gave in the sentence ("call it Harmattan Sale", "named 'Jollof Week'"); "" when none. */
    static String nameIn(String said) {
        if (said == null) {
            return "";
        }
        java.util.regex.Matcher m = NAMED.matcher(said);
        if (!m.find()) {
            return "";
        }
        String n = m.group(1).trim().replaceAll("\\s+", " ")
                .replaceFirst("(?i)\\s+(?:for|to|on|with|from|that|and|starting|posting|every|at)\\b.*$", "").trim();
        return n.length() < 2 ? "" : n;
    }

    /** "17:00", "5pm", an hour, or minutes past midnight. -1 when it isn't a time. */
    private static int clockMinute(Object v) {
        if (v instanceof Number) {
            int n = ((Number) v).intValue();
            if (n < 0 || n > 24 * 60) {
                return -1;
            }
            return n <= 24 ? (n == 24 ? 24 * 60 : n * 60) : n;
        }
        return spokenMinute(MiniJson.str(v, ""));
    }

    /** One clock time: "17:00", "5pm", "5:30 pm", or a bare hour. No am/pm and no colon stays that hour. */
    static int spokenMinute(String raw) {
        if (raw == null) {
            return -1;
        }
        String s = raw.trim().toLowerCase(Locale.US).replaceAll("\\s+", "");
        if (s.indexOf(':') >= 0 && !s.endsWith("am") && !s.endsWith("pm")) {
            return CampaignPlanner.minute(s);
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2})(?::(\\d{2}))?(am|pm)?$").matcher(s);
        if (!m.matches()) {
            return CampaignPlanner.minute(s);
        }
        int h = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (min >= 60 || h > 24) {
            return -1;
        }
        String ap = m.group(3);
        if ("am".equals(ap)) {
            if (h == 12) {
                h = 0;
            } else if (h > 12) {
                return -1;
            }
        } else if ("pm".equals(ap)) {
            if (h == 12) {
                h = 12;
            } else if (h < 12) {
                h += 12;
            } else {
                return -1;
            }
        }
        if (h == 24 && min == 0) {
            return 24 * 60;
        }
        return h < 24 ? h * 60 + min : -1;
    }

    /**
     * Hours named in the owner's words. "5pm to 9pm" and "17:00-21:00" are read as written. "5 to 9" (both small,
     * neither marked am) is the evening, the way the wizard's Evening chip is 17:00–21:00. "evenings", "mornings"
     * and "afternoons" use that chip when no clock span was given.
     */
    static int[] hoursIn(String said) {
        if (said == null || said.trim().isEmpty()) {
            return null;
        }
        java.util.regex.Matcher span = java.util.regex.Pattern.compile(
                "(?i)\\b(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)\\s*(?:to|until|and|-)\\s*(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)\\b"
                        // a count, not hours: "3 to 5 posts a day", "5-7 days", "2 to 3 times"
                        + "(?!\\s*(?:-\\s*)?(?:posts?|days?|weeks?|months?|times?|hours?|hrs?|minutes?|mins?|videos?|pictures?|photos?"
                        + "|images?|reels?|tweets?|people|customers|items?|products?|k\\b|%))")
                .matcher(said);
        if (span.find()) {
            String a = span.group(1), b = span.group(2);
            boolean aMark = a.toLowerCase(Locale.US).matches(".*[ap]m.*");
            boolean bMark = b.toLowerCase(Locale.US).matches(".*[ap]m.*");
            int from = spokenMinute(a);
            int to = spokenMinute(b);
            if (!aMark && bMark && b.toLowerCase(Locale.US).contains("pm") && from >= 0 && from <= 11 * 60) {
                from += 12 * 60;
            }
            if (!bMark && aMark && a.toLowerCase(Locale.US).contains("pm") && to >= 0 && to <= 11 * 60) {
                to += 12 * 60;
            }
            if (!aMark && !bMark && from >= 60 && from <= 11 * 60 && to >= 60 && to <= 11 * 60 && to > from && from >= 4 * 60) {
                from += 12 * 60;
                to += 12 * 60;
            }
            if (CampaignPlanner.openWindow(from, to)) {
                return new int[]{from, to};
            }
        }
        String w = said.toLowerCase(Locale.US);
        if (w.matches("(?s).*\\bevenings?\\b.*")) {
            return new int[]{17 * 60, 21 * 60};
        }
        if (w.matches("(?s).*\\bmornings?\\b.*")) {
            return new int[]{8 * 60, 12 * 60};
        }
        if (w.matches("(?s).*\\bafternoons?\\b.*")) {
            return new int[]{12 * 60, 17 * 60};
        }
        return null;
    }

    /** The newest lines that fit in {@code most} characters. A long early reply must not push out the latest brief. */
    public static String keepLatest(List<String> lines, int most) {
        if (lines == null || lines.isEmpty() || most <= 0) {
            return "";
        }
        int start = lines.size();
        int n = 0;
        while (start > 0) {
            int add = lines.get(start - 1).length() + (n == 0 ? 0 : 1);
            if (n > 0 && n + add > most) {
                break;
            }
            n += add;
            start--;
        }
        StringBuilder s = new StringBuilder();
        for (int i = start; i < lines.size(); i++) {
            if (s.length() > 0) {
                s.append('\n');
            }
            s.append(lines.get(i));
        }
        return s.toString();
    }

    static String create(Context app, Map<String, Object> b, List<Brand> brands, List<String> images, String said) {
        return create(app, b, brands, images, said, null);
    }

    /**
     * As above. {@code earlier} is what the owner said before in this chat: the number of posts a day and the WhatsApp
     * number given there (before the campaign existed) are kept even when the brief left them out.
     */
    static String create(Context app, Map<String, Object> b, List<Brand> brands, List<String> images, String said, String earlier) {
        String everything = (earlier == null ? "" : earlier + "\n") + (said == null ? "" : said);
        Campaign c = new Campaign();
        long now = System.currentTimeMillis();
        c.id = "c" + now + "-" + Integer.toHexString(java.util.concurrent.ThreadLocalRandom.current().nextInt() & 0xffff);
        c.createdAt = now;
        c.startAt = CampaignWizard.nextHour(now); // the next hour on the phone's clock, not the next UTC hour
        Brand saved = null;
        String brandId = MiniJson.str(b.get("brand"), "");
        for (Brand x : brands) {
            if (x.id.equals(brandId)) {
                saved = x;
            }
        }
        c.brief.business = MiniJson.str(b.get("business"), "").trim();
        c.brief.offer = MiniJson.str(b.get("offer"), "").trim();
        c.brief.audience = MiniJson.str(b.get("audience"), "").trim();
        c.brief.goal = MiniJson.str(b.get("goal"), "").trim();
        c.brief.tone = MiniJson.str(b.get("tone"), "").trim();
        c.brief.link = MiniJson.str(b.get("link"), "").trim();
        c.brief.whatsapp = MiniJson.str(b.get("whatsapp"), "").trim();
        if (c.brief.whatsapp.isEmpty()) {
            c.brief.whatsapp = whatsappIn(everything); // given earlier in the chat, before there was a campaign to add it to
        }
        if (!c.brief.whatsapp.isEmpty() && WhatsApp.link(c.brief.whatsapp, null) == null) {
            c.brief.whatsapp = ""; // a number without its country code can't make a chat link
        }
        if (saved != null) {
            String business = c.brief.business;
            saved.into(c.brief);
            if (!business.isEmpty()) {
                c.brief.business = business;
            }
        }
        String facts = MiniJson.str(b.get("facts"), "").trim(), avoid = MiniJson.str(b.get("avoid"), "").trim();
        if (!facts.isEmpty()) {
            c.brief.facts = facts;
        }
        if (!avoid.isEmpty()) {
            c.brief.avoid = avoid;
        }
        fromChat(c, b, said);
        if (c.brief.business.isEmpty() && c.brief.offer.isEmpty()) {
            return "Tell me what the business is or what the campaign should promote, and I'll plan it.";
        }
        if (saved == null && !c.brief.business.isEmpty()) {
            Brand nb = new Brand();
            nb.about = c.brief.business;
            nb.name = c.brief.business.split("[,\\n]| [-–—] ", 2)[0].trim();
            nb.audience = c.brief.audience;
            nb.voice = c.brief.tone;
            nb.link = c.brief.link;
            nb.whatsapp = c.brief.whatsapp;
            nb.facts = c.brief.facts;
            nb.avoid = c.brief.avoid;
            try {
                CampaignRunner.brands(app).put(nb); // remembered for the next campaign
                c.brief.brandId = nb.id;
            } catch (java.io.IOException ignored) {
                // planned all the same
            }
        }
        c.days = clamp((int) MiniJson.num(b.get("days"), 7), 1, CampaignPlanner.MOST_DAYS);
        c.explainer = Boolean.TRUE.equals(b.get("explainer"));
        c.mixed = Boolean.TRUE.equals(b.get("mix")); // the owner asked for videos and pictures together
        c.clips = Boolean.TRUE.equals(b.get("videos")) || c.mixed || c.explainer;
        // the number the owner said ("10 posts a day") wins over the model's reading of it, which sometimes dropped it
        int asked = askedPerDay(said);
        asked = asked > 0 ? asked : askedPerDay(everything);
        c.perDay = clamp(asked > 0 ? asked : (int) MiniJson.num(b.get("perDay"), 1), 1, CampaignPlanner.MOST_PER_DAY);
        List<String> want = new ArrayList<String>();
        for (String n : MiniJson.strings(b.get("networks"))) {
            want.add(n.trim().toLowerCase(Locale.US));
        }
        for (SocialAccounts.Account a : usable(app)) {
            String n = a.platform == Platform.X ? "x" : "facebook";
            if (want.isEmpty() || want.contains(n)) {
                c.accounts.add(a.id);
            }
        }
        for (String n : shareable(app, said)) {
            if (want.isEmpty() || want.contains(n) || want.contains(n.equals("linkedin") ? "linked in" : n.equals("tiktok") ? "tik tok" : n)) {
                c.handoff.add(n);
            }
        }
        if (c.accounts.isEmpty() && c.handoff.isEmpty()) {
            return "There's no account to post from yet. Sign in to Facebook, X, Instagram or Reddit in Social accounts, or install"
                    + " WhatsApp or Telegram to share posts to your Status or channel.";
        }
        if (!images.isEmpty()) {
            // the owner's own pictures: copied into the campaign, and the posts written take them first
            c.media.addAll(CampaignMedia.bring(app, c.id, uris(images)));
        }
        CampaignDraft.offer(c);
        String id = CampaignStudio.startWaiting(app);
        if (id == null) {
            return "That campaign couldn't be started. Try again?";
        }
        Campaign made = CampaignRunner.store(app).get(id);
        int seats = Math.max(1, c.accounts.size() + c.handoff.size());
        long total = (long) c.days * c.perDay * seats;
        String fewer = asked > CampaignPlanner.MOST_PER_DAY
                ? " You asked for " + asked + " a day; " + CampaignPlanner.MOST_PER_DAY + " a day on each account is the most I plan,"
                        + " so networks don't treat the account as spam."
                : total > CampaignPlanner.MOST_POSTS ? " That's " + total + " posts; one plan writes the first "
                        + CampaignPlanner.MOST_POSTS + "; ask for more once those are out." : "";
        return "Planning \u201c" + (made == null ? c.name : made.name) + "\u201d now (" + c.days + (c.days == 1 ? " day, " : " days, ")
                + c.perDay + (c.perDay == 1 ? " post" : " posts") + " a day on each account"
                + (c.media.isEmpty() ? "" : ", with your " + c.media.size() + (c.media.size() == 1 ? " picture" : " pictures"))
                + ")." + fewer + " I'll notify you when the plan is ready to read. Nothing is posted until you approve it: say \u201capprove it\u201d.";
    }

    private static final java.util.regex.Pattern PER_DAY = java.util.regex.Pattern.compile(
            "(?i)\\b(\\d{1,3})\\s*(?:social\\s+)?(?:posts?|post\\s+contents?|contents?|updates?)\\s*(?:(?:a|per|each|every)\\s+day|daily|/\\s*day)");

    private static final java.util.regex.Pattern PHONE = java.util.regex.Pattern.compile(
            "\\+\\d[\\d \\-]{7,16}\\d|(?<![\\d+])0[789][01][\\d \\-]{8,11}\\d"); // "+234 803…" or the local "0803…"

    /** The WhatsApp number in what the owner said (one with its country code, next to the word WhatsApp), or "". */
    static String whatsappIn(String said) {
        String t = said == null ? "" : said;
        if (!t.toLowerCase(Locale.US).matches("(?s).*\\bwhats ?app\\b.*")) {
            return "";
        }
        java.util.regex.Matcher m = PHONE.matcher(t);
        String last = "";
        while (m.find()) {
            last = m.group().replaceAll("[ \\-]", ""); // the latest number given
        }
        return last;
    }

    /** "10 post contents a day", "3 posts daily": the number of posts a day the owner asked for, or 0. */
    static int askedPerDay(String said) {
        java.util.regex.Matcher m = PER_DAY.matcher(said == null ? "" : said);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** One change to one campaign, made by its studio as if said in its own conversation; its answer comes back. */
    static String change(Context app, Campaign c, String instruction) {
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        int before = CampaignStudio.chat(app, c.id).all().size();
        CampaignStudio.instruct(app, c.id, instruction, done::countDown);
        try {
            if (!done.await(4, java.util.concurrent.TimeUnit.MINUTES)) {
                return "Still working on \u201c" + c.name + "\u201d: the answer will be in its conversation.";
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        }
        List<CampaignChat.Entry> talk = CampaignStudio.chat(app, c.id).all();
        for (int i = talk.size() - 1; i >= before; i--) {
            if (CampaignChat.STUDIO.equals(talk.get(i).who)) {
                return "\u201c" + c.name + "\u201d: " + talk.get(i).text;
            }
        }
        Campaign now = CampaignRunner.store(app).get(c.id);
        return now != null && now.status == Campaign.Status.DRAFT && now.items.isEmpty()
                ? "Planning \u201c" + c.name + "\u201d now; I'll notify you when it's ready." : "Done.";
    }

    /** How each campaign is doing, in a line each. */
    static String report(List<Campaign> all) {
        if (all.isEmpty()) {
            return "No campaigns yet. Tell me what to promote and I'll plan one.";
        }
        StringBuilder s = new StringBuilder();
        for (Campaign c : all) {
            s.append("\u2022 ").append(c.name).append(" \u2014 ").append(shown(c.status)).append(": ").append(c.progress())
                    .append(c.goalTarget > 0 ? " · goal " + c.goalTarget + " " + c.goalKind : "").append('\n');
        }
        return s.toString().trim();
    }

    private static String shown(Campaign.Status s) {
        switch (s) {
            case DRAFT: return "waiting for approval";
            case ACTIVE: return "running";
            case PAUSED: return "paused";
            default: return "done";
        }
    }

    /**
     * Paid ads for a campaign, written and budgeted for each network, saved on the campaign (its screen shows them),
     * with where to pay and start each. Ibiko never spends: each network charges the owner in their own ads account.
     */
    static String ads(Context app, Campaign c, Map<String, Object> m, CampaignPlanner.Brain brain) {
        List<AdPlan.Network> nets = new ArrayList<AdPlan.Network>();
        for (String n : MiniJson.strings(m.get("networks"))) {
            for (AdPlan.Network x : AdPlan.Network.values()) {
                if ((x.name().equalsIgnoreCase(n.trim()) || x.shown.toLowerCase(Locale.US).contains(n.trim().toLowerCase(Locale.US)))
                        && !nets.contains(x)) {
                    nets.add(x);
                }
            }
        }
        if (nets.isEmpty()) {
            nets.add(AdPlan.Network.META);
        }
        long budget = Math.max(0, (long) MiniJson.num(m.get("budget"), 0));
        int days = clamp((int) MiniJson.num(m.get("days"), c.days > 0 ? c.days : 7), 1, 365);
        String currency = MiniJson.str(m.get("currency"), "").trim().toUpperCase(Locale.US);
        List<AdPlan.Ad> ads = AdPlan.make(c, nets, budget, new java.util.HashMap<AdPlan.Network, Integer>(), brain);
        if (ads.isEmpty()) {
            return "The ads couldn't be written this time. Try again?";
        }
        c.ads = saved(ads, budget, days, currency);
        Campaign now = CampaignRunner.store(app).get(c.id);
        if (now != null) {
            now.ads = c.ads;
            try {
                CampaignRunner.store(app).put(now);
            } catch (java.io.IOException ignored) {
                // said all the same
            }
        }
        StringBuilder s = new StringBuilder("Paid ads for \u201c").append(c.name).append("\u201d")
                .append(budget > 0 ? ", " + money(budget, currency) + " over " + days + (days == 1 ? " day" : " days") : "").append(":\n");
        for (AdPlan.Ad a : ads) {
            s.append("\n").append(a.network.shown);
            if (budget > 0) {
                s.append(": ").append(money(a.budget, currency)).append(" (about ").append(money(a.budget / days, currency)).append(" a day)");
            }
            s.append('\n');
            if (!a.headlines.isEmpty()) {
                s.append("Headline: ").append(a.headlines.get(0)).append('\n');
            }
            s.append(a.text).append('\n');
            if (!a.audience.isEmpty()) {
                s.append("Audience: ").append(a.audience).append('\n');
            }
            s.append("Pay and start: ").append(a.network.billing).append('\n');
            if (!a.network.billing.equals(a.network.manager)) {
                s.append("Ads Manager: ").append(a.network.manager).append('\n');
            }
        }
        return s.append("\nEach network shows the exact charge and takes payment in your own ads account; Ibiko never spends."
                + " When you've paid and started one, tell me (\u201cthe Facebook ads are live\u201d) and I'll track it on the campaign.")
                .toString().trim();
    }

    /** The plan as kept on the campaign. */
    static String saved(List<AdPlan.Ad> ads, long budget, int days, String currency) {
        Map<String, Object> root = new java.util.LinkedHashMap<String, Object>();
        root.put("budget", budget);
        root.put("days", days);
        root.put("currency", currency);
        List<Object> list = new ArrayList<Object>();
        for (AdPlan.Ad a : ads) {
            Map<String, Object> e = new java.util.LinkedHashMap<String, Object>();
            e.put("network", a.network.name());
            e.put("budget", a.budget);
            e.put("headline", a.headlines.isEmpty() ? "" : a.headlines.get(0));
            e.put("text", a.text);
            e.put("audience", a.audience);
            e.put("status", "waiting for payment");
            list.add(e);
        }
        root.put("ads", list);
        return MiniJson.write(root);
    }

    /** Marks the networks the owner says they paid for and started as live on the campaign's plan. */
    static String launched(Context app, Campaign c, List<String> networks) {
        if (networks.isEmpty() || c.ads.isEmpty()) {
            return "";
        }
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(c.ads));
        List<String> live = new ArrayList<String>();
        for (Object o : MiniJson.list(root.get("ads"))) {
            Map<String, Object> e = MiniJson.obj(o);
            for (String n : networks) {
                if (n.trim().equalsIgnoreCase(MiniJson.str(e.get("network"), ""))) {
                    e.put("status", "live");
                    live.add(AdPlan.Network.valueOf(MiniJson.str(e.get("network"), "META")).shown);
                }
            }
        }
        if (live.isEmpty()) {
            return "";
        }
        c.ads = MiniJson.write(root);
        Campaign now = CampaignRunner.store(app).get(c.id);
        if (now != null) {
            now.ads = c.ads;
            try {
                CampaignRunner.store(app).put(now);
            } catch (java.io.IOException ignored) {
                // said all the same
            }
        }
        return "Marked live: " + String.join(", ", live) + ".";
    }

    /** The owner's pictures put on the campaign's next posts (the rest wait for posts still to be written). */
    static String pictures(Context app, Campaign c, List<String> images) {
        Campaign now = CampaignRunner.store(app).get(c.id);
        if (now == null) {
            return "";
        }
        String said = CampaignMedia.place(now, CampaignMedia.bring(app, now.id, uris(images)));
        try {
            CampaignRunner.store(app).put(now);
        } catch (java.io.IOException e) {
            return "Your pictures couldn't be saved on the campaign.";
        }
        return said;
    }

    /** The videos' music for a campaign (and the videos turned on): composed, or the song sent in this chat. */
    static String music(Context app, Campaign c, String said, String song) {
        Campaign now = CampaignRunner.store(app).get(c.id);
        if (now == null) {
            return "";
        }
        String mood = ClipMusic.mood(said);
        String extra = "";
        if (ClipMusic.OWN.equals(mood) || (!song.isEmpty() && !ClipMusic.NONE.equals(mood))) {
            java.io.File from = new java.io.File(song);
            String ext = song.contains(".") ? song.substring(song.lastIndexOf('.')) : ".m4a";
            java.io.File to = new java.io.File(new java.io.File(new java.io.File(app.getFilesDir(), "campaigns"),
                    CampaignRunner.safe(now.id)), "song" + ext.toLowerCase(Locale.US));
            if (from.isFile() && copy(from, to)) {
                now.song = to.getPath();
                mood = ClipMusic.OWN;
            } else if (now.song.isEmpty() || !new java.io.File(now.song).isFile()) {
                mood = ClipMusic.UPBEAT;
                extra = " Send the song in this chat to use your own.";
            }
        }
        now.music = mood;
        now.clips = now.clips || !ClipMusic.NONE.equals(mood);
        try {
            CampaignRunner.store(app).put(now);
        } catch (java.io.IOException e) {
            return "The music couldn't be saved on the campaign.";
        }
        c.music = now.music;
        c.song = now.song;
        c.clips = now.clips;
        return (ClipMusic.NONE.equals(mood) ? "Its videos will have no music."
                : ClipMusic.OWN.equals(mood) ? "Its videos will play your song."
                : "Its videos will have " + mood + " music made for them (free to use, no copyright claims).") + extra;
    }

    private static boolean copy(java.io.File from, java.io.File to) {
        to.getParentFile().mkdirs();
        try (java.io.InputStream in = new java.io.FileInputStream(from); java.io.OutputStream o = new java.io.FileOutputStream(to)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) {
                o.write(buf, 0, n);
            }
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    private static List<android.net.Uri> uris(List<String> paths) {
        List<android.net.Uri> out = new ArrayList<android.net.Uri>();
        for (String p : paths) {
            out.add(android.net.Uri.fromFile(new java.io.File(p)));
        }
        return out;
    }

    /** The campaign made last (the one just created). */
    private static Campaign latest(Context app) {
        Campaign best = null;
        for (Campaign c : CampaignRunner.store(app).all()) {
            if (best == null || c.createdAt > best.createdAt) {
                best = c;
            }
        }
        return best;
    }

    public static String money(long amount, String currency) {
        String n = String.format(Locale.US, "%,d", amount);
        if (currency == null || currency.isEmpty()) {
            return n;
        }
        return "NGN".equals(currency) ? "\u20A6" + n : "USD".equals(currency) ? "$" + n : "GBP".equals(currency) ? "\u00A3" + n
                : "EUR".equals(currency) ? "\u20AC" + n : n + " " + currency;
    }

    /** Saves or changes a business profile from the brain's fields. */
    static String brand(Context app, Map<String, Object> m) {
        Brand.Store store = CampaignRunner.brands(app);
        String id = MiniJson.str(m.get("id"), "");
        Brand b = id.isEmpty() ? null : store.get(id);
        boolean fresh = b == null;
        if (fresh) {
            b = new Brand();
        }
        String[] keys = {"name", "about", "voice", "audience", "facts", "avoid", "competitors"};
        int set = 0;
        for (String k : keys) {
            String v = MiniJson.str(m.get(k), "").trim();
            if (v.isEmpty()) {
                continue;
            }
            switch (k) {
                case "name": b.name = v; break;
                case "about": b.about = v; break;
                case "voice": b.voice = v; break;
                case "audience": b.audience = v; break;
                case "facts": b.facts = v; break;
                case "avoid": b.avoid = v; break;
                default: b.competitors = v; break;
            }
            set++;
        }
        if (set == 0 || fresh && b.name.isEmpty() && b.about.isEmpty()) {
            return "Tell me the business's name and what it does, and I'll remember it.";
        }
        if (b.name.isEmpty()) {
            b.name = b.about.split("[,\\n]", 2)[0].trim();
        }
        try {
            store.put(b);
        } catch (java.io.IOException e) {
            return "The business couldn't be saved.";
        }
        return (fresh ? "Saved " : "Updated ") + b.name + ". New campaigns for it start from this.";
    }

    /** Searches with the owner's signed-in accounts (set in tests): the results page as text. */
    public interface Search {
        String find(Context ctx, String query);
    }

    public static volatile Search search = (ctx, q) -> ai.ibiko.social.SocialWeb.search(ctx, null, q, 4000);

    /** Competitors checked in one go. */
    static final int MOST_RIVALS = 4;

    static final String RIVALS_SYSTEM = "You are a social media strategist for a small business. From search results of"
            + " its competitors' recent posts, write a short plain-text brief for the owner, under 160 words: what they"
            + " post about, their offers and prices as shown, what seems to get people talking, and then three concrete"
            + " ways this business can stand apart. Use only what the results show; when they show little, say so."
            + " No markdown headings.";

    /**
     * What the competitors are posting, read with the owner's own accounts and put into a short brief by the brain;
     * kept on the business, so its next campaigns plan around it.
     */
    static String rivals(Context app, Map<String, Object> m, List<Brand> brands, CampaignPlanner.Brain brain) {
        Brand.Store store = CampaignRunner.brands(app);
        String id = MiniJson.str(m.get("id"), "");
        Brand b = id.isEmpty() ? (brands.size() == 1 ? brands.get(0) : null) : store.get(id);
        String given = MiniJson.str(m.get("competitors"), "").trim();
        if (b != null && !given.isEmpty()) {
            b.competitors = given;
        }
        String names = !given.isEmpty() ? given : b == null ? "" : b.competitors;
        List<String> list = new ArrayList<String>();
        for (String n : names.split("[,;\\n]|\\band\\b")) {
            String t = n.trim();
            if (!t.isEmpty() && list.size() < MOST_RIVALS) {
                list.add(t);
            }
        }
        if (list.isEmpty()) {
            return "Which competitors should I check? Name them (a business name or their @handle).";
        }
        StringBuilder found = new StringBuilder();
        for (String n : list) {
            String page;
            try {
                page = search.find(app, n);
            } catch (RuntimeException e) {
                page = null;
            }
            if (page != null && !page.trim().isEmpty()) {
                String t = page.trim();
                found.append("Results for ").append(n).append(":\n").append(t.length() > 3000 ? t.substring(0, 3000) : t).append("\n\n");
            }
        }
        if (found.length() == 0) {
            return "I couldn't read anything about " + String.join(", ", list) + " with your accounts just now. Try again later?";
        }
        String brief;
        try {
            brief = brain.ask(RIVALS_SYSTEM, (b == null ? "" : "Our business: " + b.business() + "\n\n") + found, 700);
        } catch (RuntimeException e) {
            return "The competitor check didn't finish (" + e.getMessage() + "). Try again?";
        }
        brief = brief == null ? "" : brief.trim();
        if (brief.isEmpty()) {
            return "The competitor check came back empty. Try again?";
        }
        if (b != null) {
            b.watch = brief.length() > 1500 ? brief.substring(0, 1500) : brief;
            b.watchedAt = System.currentTimeMillis();
            try {
                store.put(b);
            } catch (java.io.IOException ignored) {
                // said all the same
            }
        }
        return "What " + String.join(", ", list) + (list.size() == 1 ? " is" : " are") + " posting:\n" + brief
                + (b == null ? "" : "\n\nSaved on " + b.name + ": its next campaigns plan around this.");
    }

    private static String names(List<Campaign> all) {
        List<String> n = new ArrayList<String>();
        for (Campaign c : all) {
            if (c.status != Campaign.Status.DONE) {
                n.add("\u201c" + c.name + "\u201d");
            }
        }
        return n.isEmpty() ? "There are none running." : "There's " + String.join(", ", n) + ".";
    }

    private static String join(String a, String b) {
        if (a == null || a.isEmpty()) {
            return b;
        }
        return b == null || b.isEmpty() ? a : a + "\n\n" + b;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
