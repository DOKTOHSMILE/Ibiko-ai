package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * The campaign studio's brain turn: the person says what to change ("make the posts shorter", "add three posts about
 * the 12.5kg cylinder on Friday", "drop the ones about refills"), the brain answers with the changes as data, and they
 * are checked and made here: posts still to go out rewritten, added or taken out, the campaign paused or resumed. Posts
 * already out are never touched. Pure Java.
 */
public final class StudioEdit {
    /** The most posts one instruction may add. */
    static final int MOST_ADDED = 20;

    static final String SYSTEM = "You are the campaign studio: you manage one social media campaign for a small business and"
            + " carry out the owner's instructions on its plan. Change only what they ask. The owner's instructions come"
            + " first: every detail they give (exact words, wording, language, length, emoji, hashtags, link or no link, call"
            + " to action, what the picture or video shows, its colours and the words on it) is followed exactly, even when it"
            + " differs from the brief's tone or the usual style; the only limits are the network's hard length, honesty (no"
            + " made-up prices or facts) and safety. When something they ask can't be done, do the closest and say so in"
            + " reply. Otherwise keep posts in the brief's tone. First think it through as a short plan, as an engineer"
            + " does before coding: what they asked, each detail to honour, and the steps. Reply with one JSON object only:"
            + " {\"plan\":[\"what the owner asked, in a line\",\"each detail to keep\",\"the steps\"],"
            + "\"reply\":\"one or two friendly sentences saying what you changed\",\"edit\":[{\"n\":3,\"text\":\"new words\"}],"
            + "\"add\":[{\"day\":2,\"time\":\"18:30\",\"account\":\"<id>\",\"theme\":\"...\",\"text\":\"...\",\"headline\":\"...\","
            + "\"line\":\"...\",\"design\":{...},\"picture\":\"what the owner asked the picture or video to show, in full\",\"exact\":false}],"
            + "\"repicture\":[{\"n\":3,\"picture\":\"what the new picture must show\"}],\"remove\":[5],\"hold\":[2],\"letgo\":[4],"
            + "\"move\":[{\"n\":6,\"day\":3,\"time\":\"19:00\"}],\"only\":[\"facebook\",\"x\"],\"drop\":[\"reddit\"],\"pause\":false,\"resume\":false,\"approve\":false,"
            + "\"settings\":{\"replyMode\":\"simple|ask|all\",\"botMode\":\"simple|ask|off\",\"engage\":true,\"prospect\":true,"
            + "\"autoPitch\":false,\"leadDays\":30,\"posters\":true,\"optimize\":true,\"whatsappShare\":false,\"aiLabel\":false,\"clips\":false,\"music\":\"upbeat|calm|own|none\",\"explainer\":false,\"aiVideo\":false,\"aiScenes\":false,\"goalTarget\":30,\"goalKind\":\"chats|leads|customers\"},"
            + "\"brief\":{\"tone\":\"...\",\"facts\":\"...\",\"avoid\":\"...\",\"audience\":\"...\",\"offer\":\"...\"}}."
            + " only keeps the posts still to go out on just these networks and takes out all the others, every one of"
            + " them, listed or not; drop takes out every post still to go out on these networks (use only or drop, never"
            + " remove by number, when the owner names networks);"
            + " hold keeps a post off the schedule until let go; letgo puts a held one back; move gives a post a new day and"
            + " time; approve starts a campaign waiting for approval (only when the owner clearly approves); settings change"
            + " how it runs (replyMode: who answers comments, simple ones alone, ask first, or all alone; botMode: the WhatsApp"
            + " sales assistant; autoPitch: send lead replies without asking; leadDays: leads only from posts of the last this many days, 0 for any age; posters: pictures as advertising posters (brand, headline, benefits, call to act, contacts) or false for plain cards; goalTarget and goalKind: the goal as a number; aiLabel: end posts with a made-with-AI line; clips: post each"
            + " post as a short video made from its pictures, for when the owner wants videos or reels; music: what plays under those videos, own being a song they sent; explainer: the videos become narrated"
            + " presentations, each line of the post a captioned slide read aloud; aiVideo: each video scene animated by an AI video model, which the provider charges per clip, only when the owner asks for it; aiScenes: the video scenes' pictures drawn by the AI picture model, charged per picture, only when the owner asks; otherwise videos are made free on the phone);"
            + " brief changes the business facts the posts may state; exact (on an add or an edit) is true when the owner"
            + " dictated the words or asked for no link: the words go out as written, with no WhatsApp link added; picture"
            + " carries every detail the owner gave for the post's picture or video; repicture draws a post's picture again to"
            + " the owner's description. " + DesignGen.HOW
            + " Leave out any part you don't use. If they only"
            + " ask a question, answer it in reply and change nothing. Asked how the campaign or its posts did, answer from"
            + " \"How it is doing\" (its views, reactions and comments); never say you can't see the results.";

    /** A new time for a post: on the asked day, not in the past, and inside the posting window when the owner set one. */
    private static long placed(Campaign c, int day, int minute, TimeZone zone, long soonest) {
        long at = Math.max(CampaignPlanner.fit(c.startAt, day, minute, zone, c.postFrom, c.postTo),
                System.currentTimeMillis() + soonest);
        return CampaignPlanner.respect(at, zone, c.postFrom, c.postTo);
    }

    private static String hhmm(int minute) {
        int h = Math.floorMod(minute, 24 * 60) / 60;
        int m = Math.floorMod(minute, 60);
        return (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
    }

    /** What an instruction did. */
    public static final class Done {
        public String reply = "";
        public int edited, added, removed;
        public boolean paused, resumed, approve, started;
        public int held, letGo, moved, settings;
        /** Networks the owner asked to keep that the campaign has no account on ("whatsapp"). */
        public final List<String> missing = new ArrayList<String>();
        public final List<Campaign.Item> newItems = new ArrayList<Campaign.Item>();
        /** Posts whose picture the owner asked to be drawn again, to their description. */
        public final List<Campaign.Item> redraw = new ArrayList<Campaign.Item>();
        /** The studio's plan for the instruction, step by step, shown before what it did. */
        public final List<String> plan = new ArrayList<String>();

        public boolean changed() {
            return edited + added + removed + held + letGo + moved + settings > 0 || paused || resumed;
        }
    }

    private StudioEdit() {
    }

    /**
     * A post's words as they go out: within the network's hard length; the business's WhatsApp link added unless the
     * owner dictated the words or asked for none ({@code exact}).
     */
    static String words(Campaign c, String network, String text, boolean exact) {
        int most = CampaignPlanner.maxChars(network);
        String t = text.length() > most ? text.substring(0, most - 1).trim() + "\u2026" : text;
        return exact ? t : WhatsApp.withLink(t, c.brief.chat(), most);
    }

    /** The posts still to go out, numbered as the brain sees them. */
    static List<Campaign.Item> open(Campaign c) {
        List<Campaign.Item> out = new ArrayList<Campaign.Item>();
        for (Campaign.Item it : c.items) {
            if (it.state == Campaign.State.PLANNED || it.state == Campaign.State.FAILED || ContentCalendar.held(it)) {
                out.add(it);
            }
        }
        return out;
    }

    /** The request: the brief, the accounts, the posts still to go out (numbered), and the instruction. */
    public static String prompt(Campaign c, List<CampaignPlanner.Seat> seats, String said, TimeZone zone) {
        return prompt(c, seats, said, zone, null);
    }

    /**
     * How the posts already out did: totals and the latest ones each with its views, reactions and comments, so a
     * question like "how did it do today?" is answered from the counts kept (never "I can't see that").
     */
    static String howItDid(Campaign c, Results results, TimeZone zone) {
        List<Campaign.Item> out = new java.util.ArrayList<Campaign.Item>();
        for (Campaign.Item it : c.items) {
            if (it.state == Campaign.State.POSTED) {
                out.add(it);
            }
        }
        out.sort((x, y) -> Long.compare(y.at, x.at));
        java.text.SimpleDateFormat when = new java.text.SimpleDateFormat("EEE d MMM HH:mm", java.util.Locale.US);
        when.setTimeZone(zone);
        long views = 0, reactions = 0, talk = 0;
        StringBuilder each = new StringBuilder();
        for (int i = 0; i < out.size(); i++) {
            Campaign.Item it = out.get(i);
            Results.Count n = results == null ? null : results.of(it.id);
            int v = n == null ? 0 : n.views, r = n == null ? 0 : n.reactions, t = n == null ? 0 : n.talk;
            views += v;
            reactions += r;
            talk += t;
            if (i < 12) {
                each.append("- ").append(when.format(new java.util.Date(it.at))).append(" · ").append(it.network)
                        .append(it.handoff ? " (shared by the owner)" : "").append(" · ")
                        .append(n == null || n.viewsAt == 0 ? "views not read yet" : v + " views").append(", ").append(r)
                        .append(" reactions, ").append(t).append(" comments or shares · ")
                        .append(CampaignRunner.firstWords(it.text, 8)).append('\n');
            }
        }
        int failed = 0;
        for (Campaign.Item it : c.items) {
            failed += it.state == Campaign.State.FAILED ? 1 : 0;
        }
        StringBuilder s = new StringBuilder("\nHow it is doing (counts Ibiko keeps: views read from each post's page,"
                + " reactions and comments from the accounts' notifications): ").append(out.size()).append(" posted, ")
                .append(failed).append(" didn't go out; ").append(views).append(" views, ").append(reactions).append(" reactions, ")
                .append(talk).append(" comments or shares.\n");
        if (each.length() > 0) {
            s.append("Latest posts out (for reading only, not numbered: they can't be changed):\n").append(each);
        }
        return s.toString();
    }

    public static String prompt(Campaign c, List<CampaignPlanner.Seat> seats, String said, TimeZone zone, Results results) {
        StringBuilder s = new StringBuilder(c.brief.words()).append("\n\nCampaign: ").append(c.name).append(", ").append(c.days)
                .append(" days from ").append(new java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.US).format(new java.util.Date(c.startAt)))
                .append(" (day 1). Status: ").append(c.status.name().toLowerCase(java.util.Locale.US)).append(".\n");
        if (CampaignPlanner.openWindow(c.postFrom, c.postTo)) {
            s.append("Posts may only be placed between ").append(hhmm(c.postFrom)).append(" and ").append(hhmm(c.postTo))
                    .append(" local time. A time outside that window is moved into it.\n");
        }
        s.append("Accounts:\n");
        for (CampaignPlanner.Seat seat : seats) {
            s.append("- ").append(seat.id).append(": ").append(seat.network).append(" (").append(seat.label).append(")\n");
        }
        s.append("\nPosts still to go out:\n");
        java.text.SimpleDateFormat when = new java.text.SimpleDateFormat("EEE d MMM HH:mm", java.util.Locale.US);
        when.setTimeZone(zone);
        List<Campaign.Item> open = open(c);
        for (int i = 0; i < open.size() && i < 80; i++) {
            Campaign.Item it = open.get(i);
            s.append(i + 1).append(". ").append(when.format(new java.util.Date(it.at))).append(" · ").append(it.network).append(" · ")
                    .append(it.theme).append(ContentCalendar.held(it) ? " · (held)" : it.state == Campaign.State.FAILED ? " · (failed)" : "")
                    .append(" · ").append(it.text.replace('\n', ' ')).append('\n');
        }
        if (open.isEmpty()) {
            s.append("(none)\n");
        }
        if (open.size() > 80) {
            s.append("(").append(open.size() - 80).append(" more not listed. All ").append(open.size())
                    .append(" by network: ").append(byNetwork(open)).append(". Use only or drop to change them all.)\n");
        }
        s.append(howItDid(c, results, zone));
        return s.append("\nThe owner says: ").append(said == null ? "" : said.trim()).toString();
    }

    /**
     * Whether the owner asks for a picture to become the logo ("use this image as logo", "apply it as our logo"), not
     * for a logo to be made or taken off.
     */
    static boolean logoAsked(String words) {
        String w = words == null ? "" : words.toLowerCase(java.util.Locale.ROOT);
        return w.matches("(?s).*\\blogos?\\b.*")
                && !w.matches("(?s).*\\b(remove|delete|drop|without|no|hide|take off|get rid of)\\b.*\\blogo.*")
                && !w.matches("(?s).*\\b(design|create|draw|generate)\\b.*\\blogo.*");
    }
    /** "facebook 40, x 40, reddit 20". */
    static String byNetwork(List<Campaign.Item> items) {
        java.util.Map<String, Integer> n = new java.util.LinkedHashMap<String, Integer>();
        for (Campaign.Item it : items) {
            n.merge(it.network, 1, Integer::sum);
        }
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : n.entrySet()) {
            b.append(b.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
        }
        return b.toString();
    }
    /** A network as the owner or the brain names it ("Twitter", "Facebook"), as the posts keep it ("x", "facebook"). */
    static String networkName(Object o) {
        String n = MiniJson.str(o, "").trim().toLowerCase(java.util.Locale.ROOT);
        return n.equals("twitter") ? "x" : n.equals("fb") ? "facebook" : n.equals("ig") ? "instagram" : n;
    }
    /**
     * Makes the brain's changes to {@code c}: edits and removals by number among the open posts, additions checked like
     * the planner's (a chosen account, a real day and time), and a pause or resume. Returns what was done; a reply that
     * isn't JSON becomes the reply alone.
     */
    public static Done apply(Campaign c, String brainReply, List<CampaignPlanner.Seat> seats, TimeZone zone) {
        Done d = new Done();
        Map<String, Object> m = CampaignPlanner.json(brainReply);
        if (m == null) {
            String r = brainReply == null ? "" : brainReply.replaceAll("(?s)<think>.*?(</think>|$)", "").trim();
            d.reply = r.isEmpty() ? "I couldn't work that out. Say it another way?" : (r.length() > 600 ? r.substring(0, 600) + "…" : r);
            return d;
        }
        d.reply = MiniJson.str(m.get("reply"), "").trim();
        for (String step : MiniJson.strings(m.get("plan"))) {
            if (!step.trim().isEmpty() && d.plan.size() < 8) {
                d.plan.add(CampaignPlanner.clip(step.trim(), 200));
            }
        }
        List<Campaign.Item> open = open(c);
        for (Object o : MiniJson.list(m.get("repicture"))) {
            Map<String, Object> e = MiniJson.obj(o);
            int n = (int) MiniJson.num(e.get("n"), -1);
            String pic = MiniJson.str(e.get("picture"), "").trim();
            if (n >= 1 && n <= open.size() && !pic.isEmpty() && !d.redraw.contains(open.get(n - 1))) {
                open.get(n - 1).ask = pic;
                d.redraw.add(open.get(n - 1));
            }
        }
        for (Object o : MiniJson.list(m.get("edit"))) {
            Map<String, Object> e = MiniJson.obj(o);
            int n = (int) MiniJson.num(e.get("n"), -1);
            String text = MiniJson.str(e.get("text"), "").trim();
            if (n < 1 || n > open.size() || text.isEmpty()) {
                continue;
            }
            Campaign.Item it = open.get(n - 1);
            it.text = words(c, it.network, text, Boolean.TRUE.equals(e.get("exact")));
            String pic = MiniJson.str(e.get("picture"), "").trim();
            if (!pic.isEmpty()) {
                it.ask = pic;
                d.redraw.add(it);
            }
            d.edited++;
        }
        for (Object o : MiniJson.list(m.get("hold"))) {
            int n = (int) MiniJson.num(o, -1);
            if (n >= 1 && n <= open.size() && !ContentCalendar.held(open.get(n - 1))) {
                ContentCalendar.hold(open.get(n - 1));
                d.held++;
            }
        }
        for (Object o : MiniJson.list(m.get("letgo"))) {
            int n = (int) MiniJson.num(o, -1);
            if (n >= 1 && n <= open.size() && ContentCalendar.held(open.get(n - 1))) {
                ContentCalendar.letGo(c, open.get(n - 1), System.currentTimeMillis());
                d.letGo++;
            }
        }
        for (Object o : MiniJson.list(m.get("move"))) {
            Map<String, Object> mv = MiniJson.obj(o);
            int n = (int) MiniJson.num(mv.get("n"), -1);
            int day = (int) MiniJson.num(mv.get("day"), -1);
            int minute = CampaignPlanner.minute(MiniJson.str(mv.get("time"), ""));
            if (n < 1 || n > open.size() || day < 1 || minute < 0) {
                continue;
            }
            Campaign.Item it = open.get(n - 1);
            it.at = placed(c, day, minute, zone, 5 * 60_000L);
            if (it.state == Campaign.State.FAILED) {
                it.state = Campaign.State.PLANNED; // a new time is a new try
                it.result = "";
            }
            d.moved++;
        }
        d.settings = settings(c, MiniJson.obj(m.get("settings"))) + brief(c, MiniJson.obj(m.get("brief")));
        d.approve = Boolean.TRUE.equals(m.get("approve")) && c.status == Campaign.Status.DRAFT && !c.items.isEmpty();
        java.util.Set<String> drop = new java.util.HashSet<String>();
        for (Object o : MiniJson.list(m.get("remove"))) {
            int n = (int) MiniJson.num(o, -1);
            if (n >= 1 && n <= open.size()) {
                drop.add(open.get(n - 1).id);
            }
        }
        // networks named: every post still to go out, not just the ones listed for the brain
        java.util.Set<String> only = new java.util.HashSet<String>(), off = new java.util.HashSet<String>();
        for (Object o : MiniJson.list(m.get("only"))) {
            if (!networkName(o).isEmpty()) {
                only.add(networkName(o));
            }
        }
        for (Object o : MiniJson.list(m.get("drop"))) {
            if (!networkName(o).isEmpty()) {
                off.add(networkName(o));
            }
        }
        java.util.Set<String> seated = new java.util.HashSet<String>();
        for (CampaignPlanner.Seat s : seats) {
            seated.add(s.network.toLowerCase(java.util.Locale.ROOT));
        }
        for (String n : only) {
            if (!seated.contains(n)) {
                d.missing.add(n);
            }
        }
        if (!only.isEmpty() || !off.isEmpty()) {
            for (Campaign.Item it : open) {
                String n = it.network.toLowerCase(java.util.Locale.ROOT);
                if (!only.isEmpty() && !only.contains(n) || off.contains(n)) {
                    drop.add(it.id);
                }
            }
        }
        if (!drop.isEmpty()) {
            int before = c.items.size();
            c.items.removeIf(it -> drop.contains(it.id));
            d.removed = before - c.items.size();
        }
        java.util.Map<String, String> network = new java.util.HashMap<String, String>();
        for (CampaignPlanner.Seat s : seats) {
            network.put(s.id, s.network);
        }
        int serial = c.items.size();
        for (Object o : MiniJson.list(m.get("add"))) {
            if (d.added >= MOST_ADDED) {
                break;
            }
            Map<String, Object> a = MiniJson.obj(o);
            String account = MiniJson.str(a.get("account"), "");
            int day = (int) MiniJson.num(a.get("day"), -1);
            int minute = CampaignPlanner.minute(MiniJson.str(a.get("time"), ""));
            String text = MiniJson.str(a.get("text"), "").trim();
            if (!network.containsKey(account) || day < 1 || day > CampaignPlanner.MOST_DAYS || minute < 0 || text.isEmpty()) {
                continue;
            }
            Campaign.Item it = new Campaign.Item();
            it.id = c.id + "-s" + (++serial) + "-" + Long.toString(System.nanoTime() % 100000, 36);
            it.account = account;
            it.network = network.get(account);
            it.handoff = account.startsWith(CampaignPlanner.HANDOFF);
            it.theme = MiniJson.str(a.get("theme"), "");
            it.text = words(c, it.network, text, Boolean.TRUE.equals(a.get("exact")));
            it.ask = MiniJson.str(a.get("picture"), "").trim();
            String headline = MiniJson.str(a.get("headline"), "");
            it.headline = headline.isEmpty() ? it.theme : headline;
            it.line = MiniJson.str(a.get("line"), "");
            it.design = DesignGen.Spec.of(a.get("design")).json();
            it.seed = DesignGen.freshSeed(it.id);
            it.imageHtml = CampaignPlanner.picture(c, it, "");
            it.at = placed(c, day, minute, zone, 10 * 60_000L);
            c.items.add(it);
            d.newItems.add(it);
            d.added++;
        }
        c.items.sort((x, y) -> Long.compare(x.at, y.at));
        if (Boolean.TRUE.equals(m.get("pause")) && c.status == Campaign.Status.ACTIVE) {
            c.status = Campaign.Status.PAUSED;
            d.paused = true;
        } else if (Boolean.TRUE.equals(m.get("resume")) && c.status == Campaign.Status.PAUSED) {
            c.status = Campaign.Status.ACTIVE;
            d.resumed = true;
        }
        if (d.reply.isEmpty()) {
            d.reply = d.changed() ? "Done." : "Nothing needed changing.";
        }
        if (!d.missing.isEmpty()) {
            d.reply += "\n\nThis campaign has no " + String.join(" or ", d.missing) + " account, so nothing can post there yet:"
                    + " add one to the campaign on its page and new posts can go there too.";
        }
        return d;
    }

    /** How the campaign runs, as asked: only known values are taken. Returns how many changed. */
    static int settings(Campaign c, Map<String, Object> m) {
        int n = 0;
        String reply = MiniJson.str(m.get("replyMode"), "");
        if (java.util.Arrays.asList("simple", "ask", "all").contains(reply) && !reply.equals(c.replyMode)) {
            c.replyMode = reply;
            n++;
        }
        String bot = MiniJson.str(m.get("botMode"), "");
        if (java.util.Arrays.asList("simple", "ask", "off").contains(bot) && !bot.equals(c.botMode)) {
            c.botMode = bot;
            n++;
        }
        if (m.get("engage") instanceof Boolean && (Boolean) m.get("engage") != c.engage) {
            c.engage = (Boolean) m.get("engage");
            n++;
        }
        if (m.get("prospect") instanceof Boolean && (Boolean) m.get("prospect") != c.prospect) {
            c.prospect = (Boolean) m.get("prospect");
            n++;
        }
        if (m.get("autoPitch") instanceof Boolean && (Boolean) m.get("autoPitch") != c.autoPitch) {
            c.autoPitch = (Boolean) m.get("autoPitch") && c.prospect;
            n++;
        }
        if (m.get("posters") instanceof Boolean && (Boolean) m.get("posters") != c.posters) {
            c.posters = (Boolean) m.get("posters");
            for (Campaign.Item it : c.items) {
                if (it.state == Campaign.State.PLANNED && !it.own) {
                    it.designed = false;
                    it.imageHtml = CampaignPlanner.picture(c, it, Catalog.photoOf(c, it));
                    it.imagePath = ""; // drawn again as the new kind before it goes out
                }
            }
            n++;
        }
        if (m.get("leadDays") instanceof Number && ((Number) m.get("leadDays")).intValue() != c.leadDays) {
            c.leadDays = Math.max(0, Math.min(3650, ((Number) m.get("leadDays")).intValue()));
            n++;
        }
        if (m.get("optimize") instanceof Boolean && (Boolean) m.get("optimize") != c.optimize) {
            c.optimize = (Boolean) m.get("optimize");
            n++;
        }
        if (m.get("whatsappShare") instanceof Boolean && (Boolean) m.get("whatsappShare") != c.whatsappShare) {
            c.whatsappShare = (Boolean) m.get("whatsappShare");
            n++;
        }
        if (m.get("aiLabel") instanceof Boolean && (Boolean) m.get("aiLabel") != c.aiLabel) {
            c.aiLabel = (Boolean) m.get("aiLabel");
            n++;
        }
        String music = MiniJson.str(m.get("music"), "").trim();
        if (!music.isEmpty() && !ClipMusic.mood(music).equals(c.music)) {
            c.music = ClipMusic.mood(music);
            n++;
        }
        if (m.get("explainer") instanceof Boolean && (Boolean) m.get("explainer") != c.explainer) {
            c.explainer = (Boolean) m.get("explainer");
            c.clips = c.clips || c.explainer; // an explainer is a video
            n++;
        }
        if (m.get("aiVideo") instanceof Boolean && (Boolean) m.get("aiVideo") != c.aiVideo) {
            c.aiVideo = (Boolean) m.get("aiVideo");
            n++;
        }
        if (m.get("aiScenes") instanceof Boolean && (Boolean) m.get("aiScenes") != c.aiScenes) {
            c.aiScenes = (Boolean) m.get("aiScenes");
            n++;
        }
        if (m.get("clips") instanceof Boolean && (Boolean) m.get("clips") != c.clips) {
            c.clips = (Boolean) m.get("clips");
            c.mixed = c.mixed && c.clips; // no videos: no mix either
            n++;
        }
        int target = (int) MiniJson.num(m.get("goalTarget"), -1);
        if (target >= 0 && target <= 100_000 && target != c.goalTarget) {
            c.goalTarget = target;
            n++;
        }
        String kind = MiniJson.str(m.get("goalKind"), "");
        if (java.util.Arrays.asList(Funnel.GOALS).contains(kind) && !kind.equals(c.goalKind)) {
            c.goalKind = kind;
            n++;
        }
        return n;
    }

    /** The business facts the posts may state, as asked. Returns how many changed. */
    static int brief(Campaign c, Map<String, Object> m) {
        int n = 0;
        String[] keys = {"tone", "facts", "avoid", "audience", "offer"};
        for (String k : keys) {
            String v = MiniJson.str(m.get(k), "").trim();
            if (v.isEmpty()) {
                continue;
            }
            switch (k) {
                case "tone": c.brief.tone = v; break;
                case "facts": c.brief.facts = v; break;
                case "avoid": c.brief.avoid = v; break;
                case "audience": c.brief.audience = v; break;
                default: c.brief.offer = v; break;
            }
            n++;
        }
        return n;
    }
}
