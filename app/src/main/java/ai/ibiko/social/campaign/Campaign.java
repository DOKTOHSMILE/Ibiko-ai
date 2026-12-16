package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One social media campaign: what the person asked for (the brief), the accounts it runs on, and the whole plan the
 * brain built from it (themes, a dated post calendar with each post's words and picture, and the searches for people
 * who may need the offer). Nothing runs until the person approves the plan; then due posts go out by themselves from
 * their own account. Pure Java; saved as JSON by {@link CampaignStore}.
 */
public final class Campaign {
    /** Where a campaign stands. Only an ACTIVE campaign posts. */
    public enum Status { DRAFT, ACTIVE, PAUSED, DONE }

    /** Where one planned post stands. */
    public enum State { PLANNED, POSTED, FAILED, SKIPPED }

    /**
     * The seven steps a post goes through, as the owner sees them (plus Skipped): Draft until the week is approved,
     * Approved while the campaign is held, Scheduled while it runs, Posting, then Posted, Waiting (a retry is set)
     * or Failed (with its fix). Saved posts keep their {@link State}; this is worked out from it, so nothing migrates.
     */
    public enum Stage {
        DRAFT("Draft"), APPROVED("Approved"), SCHEDULED("Scheduled"), POSTING("Posting"), POSTED("Posted"),
        WAITING("Waiting"), FAILED("Failed"), SKIPPED("Skipped");

        public final String shown;

        Stage(String shown) {
            this.shown = shown;
        }
    }

    /** What the person asked for, in their words. */
    public static final class Brief {
        public String business = "", offer = "", audience = "", goal = "", tone = "", link = "";
        /** The business's WhatsApp: a number with its country code, or a wa.me link. */
        public String whatsapp = "";
        /** The catalog products this campaign features, as they were when it was planned. */
        public final List<Product> products = new ArrayList<Product>();
        /** What earlier campaigns showed works (themes, times), for the brain; set when planning. */
        public String lessons = "";
        /** Hashtags people use for this now, found by searching the niche before planning ("#LagosCakes …"). */
        public String hashtags = "";
        /** The saved business this campaign is for ({@link Brand}), or "" when it was typed in for this campaign only. */
        public String brandId = "";
        /** From the business's profile: the facts it may state, what it never says, its competitors, its colours. */
        public String facts = "", avoid = "", competitors = "", colours = "";
        /** What the competitors were last seen posting, and gaps to stand apart in (from the business's competitor check). */
        public String market = "";
        /** The plain dark colour the pictures are laid on (a name from {@link AdPoster#GROUNDS}); "" for the brand's own. */
        public String ground = "";

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("business", business);
            m.put("offer", offer);
            m.put("audience", audience);
            m.put("goal", goal);
            m.put("tone", tone);
            m.put("link", link);
            m.put("whatsapp", whatsapp);
            List<Object> ps = new ArrayList<Object>();
            for (Product p : products) {
                ps.add(p.json());
            }
            m.put("products", ps);
            m.put("lessons", lessons);
            m.put("hashtags", hashtags);
            m.put("brandId", brandId);
            m.put("facts", facts);
            m.put("avoid", avoid);
            m.put("competitors", competitors);
            m.put("market", market);
            m.put("colours", colours);
            m.put("ground", ground);
            return m;
        }

        static Brief of(Object o) {
            Map<String, Object> m = MiniJson.obj(o);
            Brief b = new Brief();
            b.business = MiniJson.str(m.get("business"), "");
            b.offer = MiniJson.str(m.get("offer"), "");
            b.audience = MiniJson.str(m.get("audience"), "");
            b.goal = MiniJson.str(m.get("goal"), "");
            b.tone = MiniJson.str(m.get("tone"), "");
            b.link = MiniJson.str(m.get("link"), "");
            b.whatsapp = MiniJson.str(m.get("whatsapp"), "");
            for (Object p : MiniJson.list(m.get("products"))) {
                b.products.add(Product.of(p));
            }
            b.lessons = MiniJson.str(m.get("lessons"), "");
            b.hashtags = MiniJson.str(m.get("hashtags"), "");
            b.brandId = MiniJson.str(m.get("brandId"), "");
            b.facts = MiniJson.str(m.get("facts"), "");
            b.avoid = MiniJson.str(m.get("avoid"), "");
            b.competitors = MiniJson.str(m.get("competitors"), "");
            b.market = MiniJson.str(m.get("market"), "");
            b.colours = MiniJson.str(m.get("colours"), "");
            b.ground = MiniJson.str(m.get("ground"), "");
            return b;
        }

        /** The brief as lines for the brain. */
        public String words() {
            StringBuilder s = new StringBuilder();
            line(s, "Business", business);
            line(s, "Offer", offer);
            line(s, "Audience", audience);
            line(s, "Goal", goal);
            line(s, "Tone", tone);
            line(s, "Link", link);
            line(s, "WhatsApp chat link", chat());
            line(s, "Facts the business gave (prices, offers, delivery, hours: state only these, exactly; never make up"
                    + " a price, discount, stock or promise)", facts);
            line(s, "Never say or claim", avoid);
            line(s, "Competitors (never name or run them down; stand apart from them)", competitors);
            line(s, "What competitors are posting now (do differently; never copy them or name them)", market);
            line(s, "Brand colours", colours);
            if (!products.isEmpty()) {
                s.append("Products (use these exact names and prices; never make up a price):\n");
                for (int i = 0; i < products.size(); i++) {
                    s.append("P").append(i + 1).append(". ").append(products.get(i).line()).append('\n');
                }
            }
            line(s, "What worked in earlier campaigns", lessons);
            line(s, "Hashtags people use for this now (use the fitting ones; never invent trending tags)", hashtags);
            return s.toString().trim();
        }

        /** The click-to-chat link for the business's WhatsApp, or "" when none was given. */
        public String chat() {
            String l = WhatsApp.link(whatsapp, WhatsApp.greeting(this));
            return l == null ? "" : l;
        }

        private static void line(StringBuilder s, String name, String v) {
            if (v != null && !v.trim().isEmpty()) {
                s.append(name).append(": ").append(v.trim()).append('\n');
            }
        }
    }

    /** One planned post: when, from which account, the words, and the picture (HTML, then the rendered file). */
    public static final class Item {
        public String id = "", account = "", network = "", text = "", imageHtml = "", imagePath = "", result = "", theme = "";
        /** The person's own photo set inside this post's banner (with the sale details around it); "" for none. */
        public String ownPhoto = "";
        public long at;

        /**
         * The post's short ID for tracking ("P-4K2Z9A"): the same for the same post on every screen and after a
         * restart, six letters and digits worked out from its full id (never typed or stored).
         */
        public String code() {
            return code(id);
        }

        public static String code(String id) {
            long h = 1125899906842597L; // a 64-bit string hash: far fewer clashes than String.hashCode
            for (int i = 0; i < id.length(); i++) {
                h = 31 * h + id.charAt(i);
            }
            String b = Long.toString(Math.floorMod(h, 2176782336L), 36).toUpperCase(java.util.Locale.ROOT); // 36^6
            while (b.length() < 6) {
                b = "0" + b;
            }
            return "P-" + b;
        }
        public State state = State.PLANNED;

        /** Where a post stands as the owner sees it, worked out from its state, its note and its campaign. */
        public Stage stage(Campaign c) {
            switch (state) {
                case POSTED: return Stage.POSTED;
                case FAILED: return Stage.FAILED;
                case SKIPPED: return Stage.SKIPPED;
                default:
                    if (result.startsWith("posting")) {
                        return Stage.POSTING;
                    }
                    if (result.startsWith("waiting")) {
                        return Stage.WAITING;
                    }
                    if (c == null || c.status == Status.DRAFT) {
                        return Stage.DRAFT;
                    }
                    return c.status == Status.ACTIVE ? Stage.SCHEDULED : Stage.APPROVED;
            }
        }
        /** The picture's words, the model's design for it, and the seed its fresh design is drawn from. */
        public String headline = "", line = "", design = "";
        /** What the owner asked this post's picture or video to show, in their words ("" when they didn't say). */
        public String ask = "";
        /** The storyboard the brain directed for the video ({@link VideoPlan#json}), or "" for one Ibiko writes from the post. */
        public String story = "";
        public long seed;
        /** The model designed this picture itself (the image generator), rather than the formula. */
        public boolean designed;
        /** The catalog product it shows ({@link Product#id}), or "". */
        public String product = "";
        /** A network Ibiko can't post on itself (Instagram, LinkedIn): offered to the person to share when due. */
        public boolean handoff;
        /** Whether the post was seen on the network after posting: 1 seen, -1 looked for and not there, 0 not checked yet. */
        public int checked;
        /** The post's own address on the network, when the check found it. */
        public String url = "";
        /** The picture is the person's own (uploaded): {@link #imagePath} is posted as it is, never drawn or redrawn. */
        public boolean own;
        /** A post the person shares from its app: they tapped Share for it (or let it go). */
        public boolean shared;
        /** Its writing style in the campaign's A/B test ({@link Optimizer#STYLES}): "A", "B", or "" (none). */
        public String style = "";
        /** Moved by the optimizer already (not moved twice). */
        public boolean tuned;
        /** How the optimizer wants it written again ("in style B", "for the theme …"), or "" when it doesn't. */
        public String rewrite = "";
        /** More pictures the person added to this post (files on the phone), posted with its own picture, in order. */
        public final List<String> photos = new ArrayList<String>();
        /** This post's own format ({@link Campaign#FORMAT_PICTURE}, VIDEO or TEXT), or "" to follow the campaign's. */
        public String format = "";
        /** The owner chose to post this one again (not saved): a store write may turn POSTED back into PLANNED. */
        public transient boolean repost;
        /** Tries after a passing failure (the network couldn't be reached): retried at 5, 30 and 120 minutes. */
        public int tries;
        /** When it was first planned to go out (kept when it waits or is retried), for the on-time report; 0 unknown. */
        public long firstAt;
        /** When it went out (0: not yet, or before this was kept). */
        public long postedAt;

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", id);
            m.put("at", (double) at);
            m.put("account", account);
            m.put("network", network);
            m.put("theme", theme);
            m.put("text", text);
            m.put("imageHtml", imageHtml);
            m.put("imagePath", imagePath);
            m.put("ownPhoto", ownPhoto);
            m.put("state", state.name());
            m.put("result", result);
            m.put("product", product);
            m.put("headline", headline);
            m.put("line", line);
            m.put("design", design);
            m.put("ask", ask);
            if (!story.isEmpty()) {
                m.put("story", story);
            }
            m.put("seed", String.valueOf(seed));
            m.put("designed", designed);
            m.put("handoff", handoff);
            m.put("checked", (double) checked);
            m.put("url", url);
            m.put("own", own);
            m.put("shared", shared);
            m.put("style", style);
            m.put("tuned", tuned);
            m.put("rewrite", rewrite);
            m.put("format", format);
            m.put("photos", new ArrayList<Object>(photos));
            m.put("tries", (double) tries);
            m.put("firstAt", (double) firstAt);
            m.put("postedAt", (double) postedAt);
            return m;
        }

        static Item of(Object o) {
            Map<String, Object> m = MiniJson.obj(o);
            Item i = new Item();
            i.id = MiniJson.str(m.get("id"), "");
            i.at = (long) MiniJson.num(m.get("at"), 0);
            i.account = MiniJson.str(m.get("account"), "");
            i.network = MiniJson.str(m.get("network"), "");
            i.theme = MiniJson.str(m.get("theme"), "");
            i.text = MiniJson.str(m.get("text"), "");
            i.imageHtml = MiniJson.str(m.get("imageHtml"), "");
            i.imagePath = MiniJson.str(m.get("imagePath"), "");
            i.ownPhoto = MiniJson.str(m.get("ownPhoto"), "");
            i.state = state(MiniJson.str(m.get("state"), "PLANNED"));
            i.result = MiniJson.str(m.get("result"), "");
            i.product = MiniJson.str(m.get("product"), "");
            i.headline = MiniJson.str(m.get("headline"), "");
            i.line = MiniJson.str(m.get("line"), "");
            i.design = MiniJson.str(m.get("design"), "");
            i.ask = MiniJson.str(m.get("ask"), "");
            i.story = MiniJson.str(m.get("story"), "");
            i.designed = Boolean.TRUE.equals(m.get("designed"));
            try {
                i.seed = Long.parseLong(MiniJson.str(m.get("seed"), "0"));
            } catch (NumberFormatException e) {
                i.seed = 0;
            }
            i.handoff = Boolean.TRUE.equals(m.get("handoff"));
            i.checked = (int) MiniJson.num(m.get("checked"), 0);
            i.url = MiniJson.str(m.get("url"), "");
            i.tries = (int) MiniJson.num(m.get("tries"), 0);
            i.firstAt = (long) MiniJson.num(m.get("firstAt"), 0);
            i.postedAt = (long) MiniJson.num(m.get("postedAt"), 0);
            i.own = Boolean.TRUE.equals(m.get("own"));
            i.shared = Boolean.TRUE.equals(m.get("shared"));
            i.style = MiniJson.str(m.get("style"), "");
            i.tuned = Boolean.TRUE.equals(m.get("tuned"));
            i.rewrite = MiniJson.str(m.get("rewrite"), "");
            i.format = MiniJson.str(m.get("format"), "");
            i.photos.addAll(MiniJson.strings(m.get("photos")));
            return i;
        }

        private static State state(String s) {
            try {
                return State.valueOf(s);
            } catch (IllegalArgumentException e) {
                return State.PLANNED;
            }
        }
    }

    public String id = "", name = "";
    /** True when the owner typed the name. The planner keeps it; a blank name is still named by the plan. */
    public boolean nameSet;
    public Brief brief = new Brief();
    /** The accounts this campaign posts from (their ids in {@code SocialAccounts}). */
    public final List<String> accounts = new ArrayList<String>();
    public long createdAt, startAt;
    /**
     * Posts only between these minutes past midnight (local), inclusive. Both -1: no window, so each network uses
     * the times its audience is usually on.
     */
    public int postFrom = -1, postTo = -1;
    public int days = 7, perDay = 1;
    public Status status = Status.DRAFT;
    /** Reply to comments on the campaign's own posts. */
    public boolean engage = true;
    /** Look for people who may need the offer, and draft a pitch for each. */
    public boolean prospect = true;
    /** Send drafted pitches without asking (off: each waits in Leads for a tap). */
    public boolean autoPitch = false;
    /** Leads only from posts written in the last this many days (0: any age). */
    public int leadDays = 30;
    /** Pictures are advertising posters (brand, headline, benefits, call to act, contacts) rather than plain cards. */
    public boolean posters = true;
    /** When each post goes out, a notification offers it to share to WhatsApp Status or a group in one tap. */
    public boolean whatsappShare = false;
    /** Each post says it was made with AI (a short line at its end), for networks and audiences that ask for it. */
    public boolean aiLabel = false;
    /** Posts go out as a short video made from their pictures (better reach on Reels, TikTok and Shorts). */
    public boolean clips = false;
    /** Its posts take turns: a short video, then a picture (the owner chose both); {@link #clips} is on with it. */
    public boolean mixed = false;
    /** Posts go out as words only, no picture (Instagram and TikTok posts keep theirs: they need one). */
    public boolean textOnly = false;

    /** What this post is made as: its own format when it has one, else the campaign's. */
    public String formatOf(Item it) {
        if (it != null && !it.format.isEmpty()) {
            return it.format;
        }
        if (mixed && it != null) {
            // the post's time slot in turn: the first slot a video, the next a picture, and so on; one slot's posts on
            // several networks are made the same way
            long at = it.firstAt > 0 ? it.firstAt : it.at;
            java.util.Set<Long> before = new java.util.HashSet<Long>();
            for (Item o : items) {
                long t = o.firstAt > 0 ? o.firstAt : o.at;
                if (t < at) {
                    before.add(t);
                }
            }
            return before.size() % 2 == 0 ? FORMAT_VIDEO : FORMAT_PICTURE;
        }
        return format();
    }

    /** What its posts are made as: "Videos", "Text only" or "Pictures". */
    public String format() {
        return mixed ? FORMAT_MIX : clips ? FORMAT_VIDEO : textOnly ? FORMAT_TEXT : FORMAT_PICTURE;
    }

    public static final String FORMAT_PICTURE = "Pictures", FORMAT_VIDEO = "Videos", FORMAT_TEXT = "Text only",
            FORMAT_MIX = "Videos and pictures";
    /** The music under the clips: upbeat or calm (composed on the phone), own ({@link #song}) or none. */
    public String music = "upbeat";
    /** The owner's own song for the clips, kept with the campaign. */
    public String song = "";
    /** The videos are explainers: slides with captions, read aloud, over the music ({@link ClipVoice}). */
    public boolean explainer = false;
    /** Each video scene is animated by an AI video model (OpenAI Sora or Google Veo, charged per clip by them). */
    public boolean aiVideo = false;
    /**
     * The video scenes may have pictures made by the AI picture model (charged per picture by its provider). Off: the
     * videos are made free on the phone, from the business's own photos and Ibiko's designed scenes.
     */
    public boolean aiScenes = false;
    /** Networks Ibiko prepares posts for and the person shares from the app (Instagram, LinkedIn). */
    public final List<String> handoff = new ArrayList<String>();
    /** Posts the planner couldn't write in this planning (not kept: said once when the plan is ready). */
    public transient int unwritten;
    /** The chat that is this campaign's own: its brief, its planning and its plan (a chat id), or "". */
    public String chat = "";
    public final List<String> themes = new ArrayList<String>();
    /** What to search for: posts by people who may need the offer ("need a logo designer in Lagos"). */
    public final List<String> searches = new ArrayList<String>();
    public final List<Item> items = new ArrayList<Item>();
    /** Pictures the person uploaded that no post carries yet (files on the phone): the next posts written take them. */
    public final List<String> media = new ArrayList<String>();
    /** The optimizer may change the plan while it runs (times, style, themes); on unless the person turns it off. */
    public boolean optimize = true;
    /** When the optimizer last changed the plan (it waits a day between changes). */
    public long tunedAt;
    /** When it was deleted with its history kept (it is then in the archive, not the campaigns); 0 when it wasn't. */
    public long deletedAt;
    /** The goal as a number: how many {@link #goalKind} ("chats", "leads", "customers"); 0 for none. */
    public int goalTarget;
    public String goalKind = "chats";
    /**
     * What a reply to a comment may do without the person: "ask" (every reply waits for a tap), "simple" (thanks, a
     * price, whether it's available or how to order go out alone; the rest wait), "all" (every reply goes out).
     */
    public String replyMode = "simple";
    /**
     * The WhatsApp sales bot for chats from this campaign's posts: "off", "ask" (every reply waits for a tap) or
     * "simple" (greetings, prices, availability and how to order go out alone; the rest wait).
     */
    public String botMode = "simple";
    /** A post that comes due long after its time (the phone paused Ibiko): "post" now, "skip" it, or "tomorrow". */
    public String latePosts = "post";
    /** Its posts still to go are kept in the phone's calendar, each with a reminder ({@link CampaignCalendar}). */
    public boolean calendar;
    /** The paid-ads plan made by prompt ({@link CampaignCommand}): JSON text, "" when none. Ibiko never spends. */
    public String ads = "";

    /** The posts still to go out, earliest first. */
    public List<Item> planned() {
        List<Item> out = new ArrayList<Item>();
        for (Item i : items) {
            if (i.state == State.PLANNED) {
                out.add(i);
            }
        }
        out.sort((a, b) -> Long.compare(a.at, b.at));
        return out;
    }

    /** How many posts are in each state, for the screen ("3 posted · 11 planned · 1 failed"). */
    public String progress() {
        int posted = 0, planned = 0, failed = 0;
        for (Item i : items) {
            if (i.state == State.POSTED) {
                posted++;
            } else if (i.state == State.PLANNED) {
                planned++;
            } else if (i.state == State.FAILED) {
                failed++;
            }
        }
        return posted + " posted · " + planned + " planned" + (failed > 0 ? " · " + failed + " failed" : "");
    }

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id);
        m.put("name", name);
        m.put("nameSet", nameSet);
        m.put("brief", brief.json());
        m.put("accounts", new ArrayList<Object>(accounts));
        m.put("createdAt", (double) createdAt);
        m.put("startAt", (double) startAt);
        m.put("postFrom", (double) postFrom);
        m.put("postTo", (double) postTo);
        m.put("days", (double) days);
        m.put("perDay", (double) perDay);
        m.put("status", status.name());
        m.put("engage", engage);
        m.put("prospect", prospect);
        m.put("autoPitch", autoPitch);
        m.put("leadDays", (double) leadDays);
        m.put("posters", posters);
        m.put("whatsappShare", whatsappShare);
        m.put("aiLabel", aiLabel);
        m.put("clips", clips);
        m.put("mixed", mixed);
        m.put("textOnly", textOnly);
        m.put("music", music);
        m.put("song", song);
        m.put("explainer", explainer);
        m.put("aiVideo", aiVideo);
        m.put("aiScenes", aiScenes);
        m.put("handoff", new ArrayList<Object>(handoff));
        m.put("chat", chat);
        m.put("themes", new ArrayList<Object>(themes));
        m.put("searches", new ArrayList<Object>(searches));
        List<Object> its = new ArrayList<Object>();
        for (Item i : items) {
            its.add(i.json());
        }
        m.put("items", its);
        m.put("media", new ArrayList<Object>(media));
        m.put("optimize", optimize);
        m.put("tunedAt", (double) tunedAt);
        m.put("deletedAt", (double) deletedAt);
        m.put("goalTarget", (double) goalTarget);
        m.put("goalKind", goalKind);
        m.put("replyMode", replyMode);
        m.put("botMode", botMode);
        m.put("latePosts", latePosts);
        m.put("calendar", calendar);
        m.put("ads", ads);
        return m;
    }

    static Campaign of(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        Campaign c = new Campaign();
        c.id = MiniJson.str(m.get("id"), "");
        c.name = MiniJson.str(m.get("name"), "");
        c.nameSet = Boolean.TRUE.equals(m.get("nameSet"));
        c.brief = Brief.of(m.get("brief"));
        c.accounts.addAll(MiniJson.strings(m.get("accounts")));
        c.createdAt = (long) MiniJson.num(m.get("createdAt"), 0);
        c.startAt = (long) MiniJson.num(m.get("startAt"), 0);
        c.postFrom = (int) MiniJson.num(m.get("postFrom"), -1);
        c.postTo = (int) MiniJson.num(m.get("postTo"), -1);
        c.days = (int) MiniJson.num(m.get("days"), 7);
        c.perDay = (int) MiniJson.num(m.get("perDay"), 1);
        try {
            c.status = Status.valueOf(MiniJson.str(m.get("status"), "DRAFT"));
        } catch (IllegalArgumentException e) {
            c.status = Status.PAUSED; // a value this build doesn't know: nothing runs until the person looks
        }
        c.engage = !Boolean.FALSE.equals(m.get("engage"));
        c.prospect = !Boolean.FALSE.equals(m.get("prospect"));
        c.autoPitch = Boolean.TRUE.equals(m.get("autoPitch"));
        c.leadDays = (int) Math.max(0, MiniJson.num(m.get("leadDays"), 30));
        c.posters = !Boolean.FALSE.equals(m.get("posters"));
        c.whatsappShare = Boolean.TRUE.equals(m.get("whatsappShare"));
        c.aiLabel = Boolean.TRUE.equals(m.get("aiLabel"));
        c.clips = Boolean.TRUE.equals(m.get("clips"));
        c.mixed = Boolean.TRUE.equals(m.get("mixed"));
        c.textOnly = Boolean.TRUE.equals(m.get("textOnly"));
        c.music = MiniJson.str(m.get("music"), "upbeat");
        c.song = MiniJson.str(m.get("song"), "");
        c.explainer = Boolean.TRUE.equals(m.get("explainer"));
        c.aiVideo = Boolean.TRUE.equals(m.get("aiVideo"));
        c.aiScenes = Boolean.TRUE.equals(m.get("aiScenes"));
        c.handoff.addAll(MiniJson.strings(m.get("handoff")));
        c.chat = MiniJson.str(m.get("chat"), "");
        c.themes.addAll(MiniJson.strings(m.get("themes")));
        c.searches.addAll(MiniJson.strings(m.get("searches")));
        for (Object i : MiniJson.list(m.get("items"))) {
            c.items.add(Item.of(i));
        }
        c.media.addAll(MiniJson.strings(m.get("media")));
        c.optimize = !Boolean.FALSE.equals(m.get("optimize"));
        c.tunedAt = (long) MiniJson.num(m.get("tunedAt"), 0);
        c.deletedAt = (long) MiniJson.num(m.get("deletedAt"), 0);
        c.goalTarget = (int) MiniJson.num(m.get("goalTarget"), 0);
        c.goalKind = MiniJson.str(m.get("goalKind"), "chats");
        c.replyMode = MiniJson.str(m.get("replyMode"), "simple");
        c.botMode = MiniJson.str(m.get("botMode"), "simple");
        c.latePosts = MiniJson.str(m.get("latePosts"), "post");
        c.calendar = Boolean.TRUE.equals(m.get("calendar"));
        c.ads = MiniJson.str(m.get("ads"), "");
        return c;
    }
}
