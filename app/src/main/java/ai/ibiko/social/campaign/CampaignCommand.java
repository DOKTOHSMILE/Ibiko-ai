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
 * Marketing by prompt, from any chat ({@code §CM}): the brain reads what the owner wants and Ibiko does it, with no
 * screen to fill in. A new campaign is planned from the words ("a week of posts for my bakery on Facebook and X"); a
 * running one is changed through its studio (posts rewritten, added, held, moved; settings; approval); campaigns are
 * reported; ads are planned; a business profile is kept. Nothing is posted until a plan is approved, and Ibiko never
 * spends money: ads open in each network's own Ads Manager.
 */
public final class CampaignCommand {
    static final String SYSTEM = "You run the owner's social media marketing inside the Ibiko app. Read what they want and"
            + " reply with one JSON object only: {\"reply\":\"one or two friendly sentences\",\"do\":\"new|change|list|digest|ads|brand|rivals|none\","
            + "\"campaign\":\"<id from the list>\",\"instruction\":\"<for change: what to do to that campaign, in plain words>\","
            + "\"brief\":{\"business\":\"\",\"offer\":\"\",\"audience\":\"\",\"goal\":\"\",\"tone\":\"\",\"link\":\"\",\"whatsapp\":\"\","
            + "\"facts\":\"\",\"avoid\":\"\",\"days\":7,\"perDay\":1,\"videos\":false,\"explainer\":false,\"networks\":[\"<only the networks listed as signed in, unless the owner names others>\"],\"brand\":\"<id>\"},"
            + "\"ads\":{\"budget\":50000,\"currency\":\"NGN\",\"days\":7,\"networks\":[\"META\",\"GOOGLE\",\"TIKTOK\",\"LINKEDIN\",\"X\"],"
            + "\"launched\":[\"META\"]},\"images\":\"use|generate\",\"music\":\"upbeat|calm|own|none|<empty when not mentioned>\","
            + "\"brand\":{\"id\":\"<id, or empty for a new business>\",\"name\":\"\",\"about\":\"\",\"voice\":\"\",\"audience\":\"\","
            + "\"facts\":\"\",\"avoid\":\"\",\"competitors\":\"\"}}."
            + " new: start a new campaign (fill brief from their words and the saved business; never invent prices or facts;"
            + " leave unknown parts empty). change: anything about one existing campaign: its posts (rewrite, add, remove,"
            + " hold, let go, move), pausing, resuming, approving its plan, how it replies to comments and WhatsApp chats,"
            + " its goal, its facts. list: how the campaigns are doing. digest: the day's summary (posts out, skipped, leads,"
            + " tomorrow's posts), or turning the daily summary on or off. ads: plan paid ads for a campaign (Ibiko never"
            + " spends; the owner pays and runs them in each network's own ads account; launched lists networks the owner"
            + " says they have paid for and started). images: use when they want the pictures they sent in this chat on"
            + " the campaign's posts (videos they sent count too), generate when they want them made. brief.videos: true when they"
            + " want videos, reels or TikToks: each post then goes out as a short video made from its pictures. music: what plays"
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
                .append(away.isEmpty() ? "" : "Not signed in, so their posts are skipped: " + String.join(", ", away) + "\n")
                .append("\nThe owner says: ").append(said == null ? "" : said.trim());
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
        Context app = ctx.getApplicationContext();
        if (brain == null) {
            return "I need a brain for that: choose an API model or download one for the phone.";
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
        Map<String, Object> m = CampaignPlanner.json(brain.ask(SYSTEM, prompt(all, brands, nets, away(app, said), song.isEmpty() ? said : said + "\n(They also sent a song in this chat.)", images.size()), 1500));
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
        boolean useImages = "use".equals(MiniJson.str(m.get("images"), "")) && !images.isEmpty();
        switch (what) {
            case "new": {
                String made = create(app, MiniJson.obj(m.get("brief")), brands, useImages ? images : new ArrayList<String>(), said);
                Map<String, Object> ad = MiniJson.obj(m.get("ads"));
                Campaign fresh = latest(app);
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

    /** Signed-in accounts Ibiko posts from by itself. */
    static List<SocialAccounts.Account> usable(Context c) {
        List<SocialAccounts.Account> out = new ArrayList<SocialAccounts.Account>();
        for (SocialAccounts.Account a : SocialWeb.accounts(c).all()) {
            if (a.signedIn && (a.platform == Platform.X || a.platform == Platform.FACEBOOK)) {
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
            reach.add(a.platform == Platform.X ? "x" : "facebook");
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
    static List<String> shareable(Context app, String said) {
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
        return shareable(in, apps, said);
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

    static String create(Context app, Map<String, Object> b, List<Brand> brands, List<String> images, String said) {
        Campaign c = new Campaign();
        long now = System.currentTimeMillis();
        c.id = "c" + now;
        c.createdAt = now;
        c.startAt = now + 3_600_000L - now % 3_600_000L; // the next hour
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
        c.clips = Boolean.TRUE.equals(b.get("videos")) || c.explainer;
        c.perDay = clamp((int) MiniJson.num(b.get("perDay"), 1), 1, CampaignPlanner.MOST_PER_DAY);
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
        return "Planning \u201c" + (made == null ? c.name : made.name) + "\u201d now (" + c.days + (c.days == 1 ? " day" : " days")
                + (c.media.isEmpty() ? "" : ", with your " + c.media.size() + (c.media.size() == 1 ? " picture" : " pictures"))
                + "). I'll notify you when the plan is ready to read. Nothing is posted until you approve it: say \u201capprove it\u201d.";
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
