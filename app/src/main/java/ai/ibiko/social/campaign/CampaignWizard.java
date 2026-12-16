package ai.ibiko.social.campaign;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The campaign wizard: a brief filled in step by step (the business, the offer, the facts it may state, where and
 * when it posts) and checked before anything is planned. The brain still writes the posts; it is never asked to invent
 * the business, a price or a network. Nothing is posted until the plan is approved.
 */
public final class CampaignWizard {
    public enum Step { BUSINESS, OFFER, FACTS, PLAN, REVIEW }

    public static final Step[] STEPS = Step.values();
    /** Networks a campaign can be aimed at, in the order the wizard offers them. */
    public static final String[] NETWORKS = {"facebook", "x", "instagram", "reddit", "linkedin", "telegram", "whatsapp"};
    public static final String[] GOAL_KINDS = {"chats", "leads", "customers"};
    public static final String[] MUSIC = {"upbeat", "calm", "none"};
    public static final String[] REPLY_MODES = {"ask", "simple", "all"};
    public static final String[] BOT_MODES = {"off", "ask", "simple"};

    private CampaignWizard() {
    }

    /** One place a post can go: a signed-in account Ibiko posts from, or a network the owner shares to. */
    public static final class Seat {
        public final String network;
        public final String accountId;
        public final boolean direct;
        /** What the owner calls this account ("Shop page"), or the network when it has no name. */
        public final String label;

        public Seat(String network, String accountId, boolean direct) {
            this(network, accountId, direct, "");
        }

        public Seat(String network, String accountId, boolean direct, String label) {
            this.network = network == null ? "" : network.trim().toLowerCase(Locale.US);
            this.accountId = accountId == null ? "" : accountId;
            this.direct = direct && !this.accountId.isEmpty();
            String name = label == null ? "" : label.trim();
            this.label = name.isEmpty() ? this.network : name;
        }
    }

    /** What the owner has filled in. Empty strings mean "not said", never a guess. */
    public static final class Draft {
        public String name = "";
        public String brandId = "";
        public String business = "", offer = "", audience = "", goal = "", tone = "";
        public String facts = "", avoid = "", competitors = "", colours = "", link = "", whatsapp = "";
        /** The plain dark colour the pictures are laid on (a name from {@link AdPoster#GROUNDS}); "Brand colour" by default. */
        public String ground = "Brand colour";
        /** Tags the owner wants used. The planner may add tags people actually use; it does not replace these. */
        public String hashtags = "";
        public int days = 7, perDay = 1, goalTarget;
        public String goalKind = "chats";
        public String format = Campaign.FORMAT_PICTURE;
        public boolean explainer;
        /** Animate each video scene with an AI video model. */
        public boolean aiVideo;
        /** Let the AI picture model draw the video scenes (charged per picture); off: made free on the phone. */
        public boolean aiScenes;
        public String music = "upbeat";
        public boolean engage = true, prospect = true, optimize = true, aiLabel, whatsappShare;
        /** Save the business for the next campaign when this one isn't already a saved business. */
        public boolean remember = true;
        public String replyMode = "simple", botMode = "simple";
        /** 0: the next hour. Otherwise the epoch millis the first post may go out. */
        public long startAt;
        /** Signed-in accounts that post by themselves. Empty means "every signed-in account on a chosen network". */
        public final List<String> accounts = new ArrayList<String>();
        /** Networks, including ones the owner shares to. A network with no named account means every signed-in account on it. */
        public final List<String> networks = new ArrayList<String>();
        public final List<String> productIds = new ArrayList<String>();
        /** Minutes past midnight, inclusive. Both -1: whenever that network is usually active. */
        public int postFrom = -1, postTo = -1;
    }

    /** One thing that blocks planning, and the step it belongs on. */
    public static final class Problem {
        public final Step step;
        public final String message;

        Problem(Step step, String message) {
            this.step = step;
            this.message = message;
        }
    }

    public static String title(Step step) {
        switch (step) {
            case BUSINESS:
                return "The business";
            case OFFER:
                return "The offer";
            case FACTS:
                return "Voice and facts";
            case PLAN:
                return "Where and when";
            default:
                return "Review";
        }
    }

    /** Fills the blanks of {@code d} from a saved business. A field the owner already typed is left as they typed it. */
    public static void applyBrand(Draft d, Brand b) {
        if (d == null || b == null) {
            return;
        }
        d.brandId = b.id == null ? "" : b.id;
        if (d.business.isEmpty()) {
            d.business = b.business();
        }
        if (d.audience.isEmpty()) {
            d.audience = b.audience;
        }
        if (d.tone.isEmpty()) {
            d.tone = b.voice;
        }
        if (d.facts.isEmpty()) {
            d.facts = b.facts;
        }
        if (d.avoid.isEmpty()) {
            d.avoid = b.avoid;
        }
        if (d.competitors.isEmpty()) {
            d.competitors = b.competitors;
        }
        if (d.colours.isEmpty()) {
            d.colours = b.colours;
        }
        if (d.link.isEmpty()) {
            d.link = b.link;
        }
        if (d.whatsapp.isEmpty()) {
            d.whatsapp = b.whatsapp;
        }
    }

    /** Clears the saved-business link. Typed fields stay, so a cleared chip doesn't wipe the form. */
    public static void clearBrand(Draft d) {
        if (d != null) {
            d.brandId = "";
        }
    }

    /**
     * The owner picked this saved business: its profile replaces the profile fields (they can still edit after).
     * The offer, the goal and the plan stay.
     */
    public static void useBrand(Draft d, Brand b) {
        if (d == null || b == null) {
            return;
        }
        d.brandId = b.id == null ? "" : b.id;
        d.business = b.business();
        d.audience = b.audience == null ? "" : b.audience;
        d.tone = b.voice == null ? "" : b.voice;
        d.facts = b.facts == null ? "" : b.facts;
        d.avoid = b.avoid == null ? "" : b.avoid;
        d.competitors = b.competitors == null ? "" : b.competitors;
        d.colours = b.colours == null ? "" : b.colours;
        d.link = b.link == null ? "" : b.link;
        d.whatsapp = b.whatsapp == null ? "" : b.whatsapp;
    }

    /** The next whole hour on the clock in the default time zone. */
    public static long nextHour(long now) {
        return nextHour(now, TimeZone.getDefault());
    }

    /** The next whole hour on the clock in {@code zone} (9:00 to 10:00, not the next UTC hour). */
    public static long nextHour(long now, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(now);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.HOUR_OF_DAY, 1);
        return cal.getTimeInMillis();
    }

    /** 9:00 tomorrow in {@code zone}, or the next hour when that is already past. */
    public static long tomorrowMorning(long now, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(now);
        cal.add(Calendar.DAY_OF_YEAR, 1);
        cal.set(Calendar.HOUR_OF_DAY, 9);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long at = cal.getTimeInMillis();
        return at > now ? at : nextHour(now, zone);
    }

    /** {@code hour}:00 today in {@code zone}, or tomorrow when that moment has passed. */
    public static long sameDayAt(long now, TimeZone zone, int hour) {
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour)));
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= now) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return cal.getTimeInMillis();
    }

    /** The next {@code dayOfWeek} (Calendar.MONDAY …) at {@code hour}:00 in {@code zone}. Today counts when that hour is still ahead. */
    public static long nextWeekday(long now, TimeZone zone, int dayOfWeek, int hour) {
        Calendar cal = Calendar.getInstance(zone == null ? TimeZone.getDefault() : zone);
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour)));
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        int add = (dayOfWeek - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7;
        if (add == 0 && cal.getTimeInMillis() <= now) {
            add = 7;
        }
        cal.add(Calendar.DAY_OF_YEAR, add);
        return cal.getTimeInMillis();
    }

    /**
     * Why this brief cannot be planned yet. Empty when it can. A price is never required and never invented: only
     * facts and catalog products the owner already saved may state one.
     */
    public static List<Problem> problems(Draft d, List<Seat> seats) {
        List<Problem> out = new ArrayList<Problem>();
        if (d == null) {
            out.add(new Problem(Step.BUSINESS, "The brief is missing."));
            return out;
        }
        if (d.business.trim().isEmpty() && d.offer.trim().isEmpty()) {
            out.add(new Problem(Step.OFFER, "Say what the business is, or what the campaign should promote."));
        }
        if (tooLong(d.name, 80)) {
            out.add(new Problem(Step.BUSINESS, "The campaign name should be 80 characters or less."));
        }
        if (tooLong(d.business, 2000) || tooLong(d.offer, 2000) || tooLong(d.audience, 500) || tooLong(d.goal, 500)) {
            out.add(new Problem(Step.OFFER, "One of those lines is too long. Keep the offer, the audience and the goal short, and the business under 2,000 characters."));
        }
        if (tooLong(d.facts, 2000) || tooLong(d.avoid, 2000) || tooLong(d.tone, 300) || tooLong(d.competitors, 500)
                || tooLong(d.colours, 200) || tooLong(d.hashtags, 300) || tooLong(d.whatsapp, 80)) {
            out.add(new Problem(Step.FACTS, "One of those lines is too long to plan from. Shorten the facts, the hashtags or what it must never say."));
        }
        if (!d.whatsapp.trim().isEmpty() && WhatsApp.link(d.whatsapp, null) == null) {
            out.add(new Problem(Step.FACTS, "WhatsApp needs a country code (+234…) or a wa.me link. A local number other than a Nigerian mobile (0803…) can't be used."));
        }
        if (!linkOk(d.link)) {
            out.add(new Problem(Step.FACTS, "The link should be a normal web address (https://…)."));
        }
        if (d.days < 1 || d.days > CampaignPlanner.MOST_DAYS) {
            out.add(new Problem(Step.PLAN, "A campaign runs from 1 to " + CampaignPlanner.MOST_DAYS + " days."));
        }
        if (d.perDay < 1 || d.perDay > CampaignPlanner.MOST_PER_DAY) {
            out.add(new Problem(Step.PLAN, "Choose 1 to " + CampaignPlanner.MOST_PER_DAY + " posts a day on each network."));
        }
        if (d.goalTarget < 0 || d.goalTarget > 1_000_000) {
            out.add(new Problem(Step.OFFER, "The goal should be a number from 0 up to 1,000,000, or left empty."));
        }
        if (Campaign.FORMAT_TEXT.equals(format(d)) && d.explainer) {
            out.add(new Problem(Step.PLAN, "An explainer is a video. Choose Videos, or turn the explainer off."));
        }
        if ((d.postFrom != -1 || d.postTo != -1) && !CampaignPlanner.openWindow(d.postFrom, d.postTo)) {
            out.add(new Problem(Step.PLAN, "The posting window needs at least half an hour, and it has to end later the same day."));
        }
        if (picked(d, seats).isEmpty()) {
            out.add(new Problem(Step.PLAN, seats == null || seats.isEmpty()
                    ? "There's no account to post from yet. Sign in to Facebook or X, or pick a network you share to from its app."
                    : "Choose at least one account or network."));
        }
        if (d.accounts != null) {
            for (String id : d.accounts) {
                if (id != null && !id.trim().isEmpty() && seatById(seats, id.trim()) == null) {
                    out.add(new Problem(Step.PLAN, "An account you chose isn't signed in anymore. Pick another."));
                    break;
                }
            }
        }
        for (String n : chosen(d)) {
            if (seat(seats, n) == null) {
                out.add(new Problem(Step.PLAN, CampaignRunner.shown(n) + " isn't available on this phone. Take it off, or sign in under Social accounts."));
            }
        }
        return out;
    }

    /** A campaign in draft from a brief that {@link #problems} accepts. Null when it doesn't. */
    public static Campaign build(Draft d, List<Brand> brands, List<Product> catalog, List<Seat> seats, long now) {
        if (!problems(d, seats).isEmpty()) {
            return null;
        }
        Campaign c = new Campaign();
        c.id = "c" + now + "w" + Integer.toHexString(ThreadLocalRandom.current().nextInt() & 0xfffff);
        c.createdAt = now;
        TimeZone zone = TimeZone.getDefault();
        long start = d.startAt > now ? d.startAt : nextHour(now, zone);
        if (CampaignPlanner.openWindow(d.postFrom, d.postTo)) {
            // "next hour" at 4pm with a morning window starts at the next morning, not at 4:15
            start = CampaignPlanner.fit(start, 1, CampaignPlanner.minuteOf(start, zone), zone, d.postFrom, d.postTo);
        }
        c.startAt = start;
        c.days = d.days;
        c.perDay = d.perDay;
        c.status = Campaign.Status.DRAFT;
        Brand saved = brand(brands, d.brandId);
        if (saved != null) {
            saved.into(c.brief); // competitors' last posts stay with the business; the form doesn't ask the owner to retype them
        }
        c.brief.business = d.business.trim();
        c.brief.offer = d.offer.trim();
        c.brief.audience = d.audience.trim();
        c.brief.goal = d.goal.trim();
        c.brief.tone = d.tone.trim();
        c.brief.facts = d.facts.trim();
        c.brief.avoid = d.avoid.trim();
        c.brief.competitors = d.competitors.trim();
        c.brief.colours = d.colours.trim();
        c.brief.ground = "Brand colour".equals(d.ground) ? "" : d.ground;
        c.brief.link = d.link.trim();
        c.brief.whatsapp = WhatsApp.link(d.whatsapp, null) == null ? "" : d.whatsapp.trim();
        c.brief.hashtags = Hashtags.joinTags(d.hashtags, "");
        if (saved != null) {
            c.brief.brandId = saved.id;
            if (c.brief.business.isEmpty()) {
                c.brief.business = saved.business();
            }
        }
        if (catalog != null) {
            for (String id : d.productIds) {
                for (Product p : catalog) {
                    if (p != null && p.id.equals(id)) {
                        c.brief.products.add(p.copy());
                        break;
                    }
                }
            }
        }
        for (Seat s : picked(d, seats)) {
            if (s.direct) {
                if (!c.accounts.contains(s.accountId)) {
                    c.accounts.add(s.accountId);
                }
            } else if (!c.handoff.contains(s.network)) {
                c.handoff.add(s.network);
            }
        }
        if (CampaignPlanner.openWindow(d.postFrom, d.postTo)) {
            c.postFrom = d.postFrom;
            c.postTo = d.postTo;
        }
        String fmt = format(d);
        c.textOnly = Campaign.FORMAT_TEXT.equals(fmt);
        c.explainer = d.explainer && !c.textOnly;
        c.aiVideo = d.aiVideo && !c.textOnly;
        c.aiScenes = d.aiScenes && !c.textOnly;
        c.mixed = Campaign.FORMAT_MIX.equals(fmt);
        c.clips = Campaign.FORMAT_VIDEO.equals(fmt) || c.mixed || c.explainer;
        String music = d.music == null ? "" : d.music.trim().toLowerCase(Locale.US);
        c.music = "calm".equals(music) || "none".equals(music) ? music : "upbeat";
        c.engage = d.engage;
        c.prospect = d.prospect;
        c.autoPitch = false; // a pitch still waits for a tap; turning that off is a later, explicit choice
        c.optimize = d.optimize;
        c.aiLabel = d.aiLabel;
        c.whatsappShare = d.whatsappShare;
        c.goalTarget = Math.max(0, d.goalTarget);
        c.goalKind = kind(d.goalKind, GOAL_KINDS, "chats");
        c.replyMode = kind(d.replyMode, REPLY_MODES, "simple");
        c.botMode = kind(d.botMode, BOT_MODES, "simple");
        String asked = d.name == null ? "" : d.name.trim().replaceAll("\\s+", " ");
        c.nameSet = !asked.isEmpty();
        String title = asked.isEmpty() ? (c.brief.offer.isEmpty() ? c.brief.business : c.brief.offer) : asked;
        title = title.replaceAll("\\s+", " ").trim();
        c.name = title.length() > 50 ? title.substring(0, 50).trim() + "…" : title;
        return c;
    }

    /**
     * Remembers this campaign's business when the owner asked to and it isn't already a saved one.
     * A failed save doesn't stop the campaign.
     */
    public static void keepBusiness(Context ctx, Draft d, Campaign c) {
        if (ctx == null || d == null || c == null || !d.remember || (d.brandId != null && !d.brandId.isEmpty())) {
            return;
        }
        if (c.brief.business.trim().isEmpty() || (c.brief.brandId != null && !c.brief.brandId.isEmpty())) {
            return;
        }
        Brand nb = new Brand();
        nb.about = c.brief.business;
        nb.name = c.brief.business.split("[,\\n]| [-–—] ", 2)[0].trim();
        if (nb.name.length() > 60) {
            nb.name = nb.name.substring(0, 60).trim();
        }
        nb.audience = c.brief.audience;
        nb.voice = c.brief.tone;
        nb.link = c.brief.link;
        nb.whatsapp = c.brief.whatsapp;
        nb.facts = c.brief.facts;
        nb.avoid = c.brief.avoid;
        nb.competitors = c.brief.competitors;
        nb.colours = c.brief.colours;
        try {
            CampaignRunner.brands(ctx).put(nb);
            c.brief.brandId = nb.id;
        } catch (RuntimeException | java.io.IOException e) {
            // planned all the same; the next campaign can be saved again
        }
    }

    /**
     * Hands a built campaign to the planner. Returns what to tell the owner, and the campaign id when planning
     * started (null when it didn't).
     */
    public static Started start(Context ctx, Campaign c) {
        if (c == null || ctx == null) {
            return new Started(null, "That campaign couldn't be started. Try again.");
        }
        if (c.accounts.isEmpty() && c.handoff.isEmpty()) {
            return new Started(null, "Choose a network to post on first.");
        }
        if (c.brief.business.trim().isEmpty() && c.brief.offer.trim().isEmpty()) {
            return new Started(null, "Say what the business is or what the campaign should promote.");
        }
        String id = CampaignStudio.begin(ctx.getApplicationContext(), c);
        if (id == null) {
            return new Started(null, "That campaign couldn't be started. Try again.");
        }
        Campaign made = CampaignRunner.store(ctx).get(id);
        String name = made == null || made.name == null || made.name.isEmpty() ? c.name : made.name;
        int days = made == null ? c.days : made.days;
        int posts = estimate(c);
        return new Started(id, "Planning \u201c" + name + "\u201d now: about " + posts + (posts == 1 ? " post" : " posts")
                + " over " + days + (days == 1 ? " day" : " days") + ". Nothing is posted until you approve the plan.");
    }

    public static final class Started {
        public final String id;
        public final String said;

        Started(String id, String said) {
            this.id = id;
            this.said = said;
        }
    }

    /** How many posts the plan will aim for (each chosen network, each day). The planner writes at most {@link CampaignPlanner#MOST_POSTS}. */
    public static int estimate(Campaign c) {
        if (c == null) {
            return 0;
        }
        int nets = c.accounts.size() + c.handoff.size();
        long n = (long) Math.max(1, c.days) * Math.max(1, c.perDay) * Math.max(1, nets);
        if (n > CampaignPlanner.MOST_POSTS) {
            return CampaignPlanner.MOST_POSTS;
        }
        return (int) n;
    }

    /** The review, in the owner's words: what will be planned, and what will not be invented. */
    public static String review(Campaign c, TimeZone zone) {
        if (c == null) {
            return "";
        }
        StringBuilder s = new StringBuilder();
        line(s, "Name", c.name);
        line(s, "Business", c.brief.business);
        line(s, "Promotes", c.brief.offer);
        line(s, "For", c.brief.audience);
        line(s, "Goal", c.brief.goal);
        if (c.goalTarget > 0) {
            line(s, "Target", c.goalTarget + " " + c.goalKind);
        }
        line(s, "Tone", c.brief.tone);
        line(s, "Facts it may state", c.brief.facts.isEmpty() ? "none given — it will not invent a price" : c.brief.facts);
        line(s, "Never says", c.brief.avoid);
        line(s, "Hashtags", c.brief.hashtags);
        line(s, "Link", c.brief.link);
        line(s, "WhatsApp", c.brief.whatsapp);
        if (!c.brief.products.isEmpty()) {
            List<String> ps = new ArrayList<String>();
            for (Product p : c.brief.products) {
                ps.add(p.line());
            }
            line(s, "Products", join(ps));
        }
        List<String> from = new ArrayList<String>();
        if (c.accounts.size() > 0) {
            from.add(c.accounts.size() + (c.accounts.size() == 1 ? " signed-in account" : " signed-in accounts"));
        }
        for (String n : c.handoff) {
            from.add(CampaignRunner.shown(n) + " (you share)");
        }
        if (!from.isEmpty()) {
            line(s, "Posts from", join(from));
        }
        if (CampaignPlanner.openWindow(c.postFrom, c.postTo)) {
            line(s, "Posts between", clock(c.postFrom) + " and " + clock(c.postTo));
        }
        java.text.SimpleDateFormat when = new java.text.SimpleDateFormat("EEE d MMM, h:mm a", Locale.US);
        if (zone != null) {
            when.setTimeZone(zone);
        }
        int posts = estimate(c);
        s.append("First post: ").append(when.format(new java.util.Date(c.startAt))).append('\n');
        s.append("Length: ").append(c.days).append(c.days == 1 ? " day, " : " days, ").append(c.perDay)
                .append(c.perDay == 1 ? " post" : " posts").append(" a day on each network (about ").append(posts)
                .append(posts == 1 ? " post" : " posts");
        if (posts == CampaignPlanner.MOST_POSTS) {
            s.append(", the most one plan writes");
        }
        s.append(").\n");
        s.append("Format: ").append(c.explainer ? "Explainer videos" : c.format());
        if (c.clips) {
            s.append(", music ").append(c.music);
        }
        s.append('\n');
        List<String> also = new ArrayList<String>();
        if (c.engage) {
            also.add("comments answered (" + c.replyMode + ")");
        }
        if (c.prospect) {
            also.add("leads found, pitches wait for you");
        }
        if (c.optimize) {
            also.add("the plan tuned to what people answer");
        }
        if (c.aiLabel) {
            also.add("each post says it was made with AI");
        }
        if (c.whatsappShare) {
            also.add("a tap to share each post to WhatsApp");
        }
        if (c.botMode != null && !"off".equals(c.botMode)) {
            also.add("WhatsApp replies (" + c.botMode + ")");
        }
        if (!also.isEmpty()) {
            s.append("Also: ").append(join(also)).append('\n');
        }
        s.append("Nothing is posted until you approve the plan.");
        return s.toString().trim();
    }

    private static void line(StringBuilder s, String name, String v) {
        if (v != null && !v.trim().isEmpty()) {
            s.append(name).append(": ").append(v.trim()).append('\n');
        }
    }

    private static String join(List<String> parts) {
        return String.join(", ", parts);
    }

    private static String clock(int minute) {
        int h = Math.floorMod(minute, 24 * 60) / 60;
        int m = Math.floorMod(minute, 60);
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + (h < 12 ? " AM" : " PM");
    }

    private static boolean tooLong(String s, int max) {
        return s != null && s.trim().length() > max;
    }

    static boolean linkOk(String link) {
        String t = link == null ? "" : link.trim();
        if (t.isEmpty()) {
            return true;
        }
        if (t.length() > 500 || t.indexOf(' ') >= 0 || t.indexOf('\n') >= 0) {
            return false;
        }
        String u = t.toLowerCase(Locale.ROOT);
        if (u.startsWith("javascript:") || u.startsWith("data:") || u.startsWith("file:")) {
            return false;
        }
        if (u.startsWith("http://") || u.startsWith("https://")) {
            return u.length() > "https://".length() + 3 && u.contains(".");
        }
        return t.matches("(?i)(www\\.)?[a-z0-9][-a-z0-9.]*\\.[a-z]{2,}(/\\S*)?");
    }

    private static String format(Draft d) {
        if (d != null && Campaign.FORMAT_VIDEO.equals(d.format)) {
            return Campaign.FORMAT_VIDEO;
        }
        if (d != null && Campaign.FORMAT_TEXT.equals(d.format)) {
            return Campaign.FORMAT_TEXT;
        }
        if (d != null && Campaign.FORMAT_MIX.equals(d.format)) {
            return Campaign.FORMAT_MIX;
        }
        return Campaign.FORMAT_PICTURE;
    }

    /** Accounts and share-networks this brief will actually post on. */
    static List<Seat> picked(Draft d, List<Seat> seats) {
        List<Seat> out = new ArrayList<Seat>();
        if (d == null || seats == null) {
            return out;
        }
        Set<String> ids = new LinkedHashSet<String>();
        if (d.accounts != null) {
            for (String id : d.accounts) {
                if (id != null && !id.trim().isEmpty()) {
                    ids.add(id.trim());
                }
            }
        }
        Set<String> nets = new LinkedHashSet<String>(chosen(d));
        boolean named = !ids.isEmpty();
        for (Seat s : seats) {
            if (s == null) {
                continue;
            }
            if (s.direct) {
                if (ids.contains(s.accountId) || (!named && nets.contains(s.network))) {
                    out.add(s);
                }
            } else if (nets.contains(s.network)) {
                out.add(s);
            }
        }
        return out;
    }

    private static Seat seatById(List<Seat> seats, String id) {
        if (seats == null || id == null) {
            return null;
        }
        for (Seat s : seats) {
            if (s != null && s.direct && id.equals(s.accountId)) {
                return s;
            }
        }
        return null;
    }

    private static List<String> chosen(Draft d) {
        Set<String> seen = new LinkedHashSet<String>();
        if (d.networks != null) {
            for (String n : d.networks) {
                if (n == null) {
                    continue;
                }
                String k = n.trim().toLowerCase(Locale.US);
                if (k.equals("twitter")) {
                    k = "x";
                } else if (k.equals("ig") || k.equals("insta")) {
                    k = "instagram";
                } else if (k.replace(" ", "").equals("linkedin")) {
                    k = "linkedin";
                }
                if (!k.isEmpty()) {
                    seen.add(k);
                }
            }
        }
        return new ArrayList<String>(seen);
    }

    private static Seat seat(List<Seat> seats, String network) {
        if (seats == null) {
            return null;
        }
        Seat hand = null;
        for (Seat s : seats) {
            if (s != null && s.network.equals(network)) {
                if (s.direct) {
                    return s;
                }
                hand = s;
            }
        }
        return hand;
    }

    private static Brand brand(List<Brand> brands, String id) {
        if (brands == null || id == null || id.isEmpty()) {
            return null;
        }
        for (Brand b : brands) {
            if (b != null && id.equals(b.id)) {
                return b;
            }
        }
        return null;
    }

    private static String kind(String value, String[] allowed, String fallback) {
        if (value != null) {
            for (String a : allowed) {
                if (a.equalsIgnoreCase(value.trim())) {
                    return a;
                }
            }
        }
        return fallback;
    }
}
