package ai.ibiko.social.campaign;

import android.content.Context;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

import ai.ibiko.llm.LocalModel;
import ai.ibiko.social.Platform;
import ai.ibiko.social.SocialAccounts;
import ai.ibiko.social.SocialWeb;

/**
 * The campaign studio: campaigns are planned and managed here, on their own, apart from every chat. A brief starts
 * the plan in the background (the campaign's own conversation shows it going); the owner then talks to the studio in
 * that conversation ("make them shorter", "add two posts on Friday") and it changes the plan. Uses the app's one
 * brain ({@link ai.ibiko.llm.ModelHub}) as background work: the API when one is on, never holding up a chat.
 */
public final class CampaignStudio {
    /** Campaigns whose instruction the studio is working on now. */
    private static final Set<String> thinking = ConcurrentHashMap.newKeySet();

    private CampaignStudio() {
    }

    public static CampaignChat chat(Context c, String campaignId) {
        return new CampaignChat(new File(c.getFilesDir(), "campaigns"), campaignId);
    }

    /** True while the studio is answering an instruction for this campaign. */
    public static boolean thinking(String campaignId) {
        return thinking.contains(campaignId);
    }

    /** The studio's own model choice: a provider and one of its models (Social › Campaigns › the model at the top). */
    static final String PREF_PROVIDER = "studio_provider", PREF_MODEL = "studio_model";

    /** A model the studio can use: its provider, the model, and the name to show. */
    public static final class Choice {
        public final ai.ibiko.llm.Providers provider;
        public final String model;

        Choice(ai.ibiko.llm.Providers provider, String model) {
            this.provider = provider;
            this.model = model;
        }

        public String shown() {
            return model;
        }
    }

    /** Every API model the studio could use: each provider set up, with its models. */
    public static List<Choice> choices(Context c) {
        ai.ibiko.llm.ProviderStore store = new ai.ibiko.llm.ProviderStore(c);
        List<Choice> out = new ArrayList<Choice>();
        for (ai.ibiko.llm.Providers p : store.order()) {
            if (store.brain(p) == null) {
                continue;
            }
            java.util.LinkedHashSet<String> models = new java.util.LinkedHashSet<String>();
            models.add(store.model(p));
            models.addAll(store.models(p));
            for (String m : models) {
                if (m != null && !m.trim().isEmpty()) {
                    out.add(new Choice(p, m.trim()));
                }
            }
        }
        return out;
    }

    /** The model the studio uses now: the one chosen on its screen, else the first API set up; null for none. */
    public static Choice chosen(Context c) {
        android.content.SharedPreferences prefs = c.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        String p = prefs.getString(PREF_PROVIDER, ""), m = prefs.getString(PREF_MODEL, "");
        List<Choice> all = choices(c);
        for (Choice ch : all) {
            if (ch.provider.name().equals(p) && ch.model.equals(m)) {
                return ch;
            }
        }
        return all.isEmpty() ? null : all.get(0);
    }

    public static void choose(Context c, Choice ch) {
        c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).edit().putString(PREF_PROVIDER, ch.provider.name())
                .putString(PREF_MODEL, ch.model).apply();
    }

    /**
     * The brain directs the post's video again: a fresh storyboard, kept with the post (the campaign is saved). False
     * when there is no brain or no storyboard came back. Off the main thread.
     */
    public static boolean redirect(Context c, Campaign camp, Campaign.Item it) {
        CampaignPlanner.Brain brain = brain(c);
        if (brain == null) {
            return false;
        }
        VideoPlan p = VideoPlan.of(brain.ask(VideoPlan.SYSTEM, VideoPlan.askFor(camp, it), 2000), camp.brief,
                VideoPlan.POST_SECONDS, VideoPlan.formatFor(it.network));
        if (p == null) {
            return false;
        }
        p.of = VideoPlan.fingerprint(it);
        Campaign fresh = CampaignRunner.store(c).get(camp.id);
        Campaign into = fresh == null ? camp : fresh;
        for (Campaign.Item x : into.items) {
            if (x.id.equals(it.id)) {
                x.story = p.json();
            }
        }
        it.story = p.json();
        try {
            CampaignRunner.store(c).put(into);
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /**
     * The brain for campaign work: the studio's API model, asked directly (it works whichever screen is open; the
     * chat's API connection only counts as online while the chat is on screen), else the phone's own model when it is
     * loaded. Null when there is neither.
     */
    /**
     * A post that already went out, said again in new words (the same message, facts, prices and links), so the network
     * doesn't see a copy. Off the main thread. The new words, or null when no brain answered or the rewrite added a
     * price the business never gave.
     */
    public static String reworded(Context c, Campaign camp, Campaign.Item it) {
        CampaignPlanner.Brain brain = brain(c);
        if (brain == null) {
            return null;
        }
        String reply = brain.ask("You rewrite a small business's social media post so it can be posted again without"
                + " looking like a copy. Keep the same message, facts, prices, offer, links and phone numbers exactly; change"
                + " the opening, the wording and the order; keep the tone and about the same length. Reply with the new post"
                + " only, no quotes, no notes.", camp.brief.words() + "\n\nThe post:\n" + it.text, 1200);
        String t = reply == null ? "" : reply.trim().replaceAll("^[\"\u201C]|[\"\u201D]$", "").trim();
        if (t.length() < 20 || t.equalsIgnoreCase(it.text.trim()) || !Brand.madeUpPrices(t, camp.brief).isEmpty()) {
            return null;
        }
        return StudioEdit.words(camp, it.network, t, false);
    }

    public static CampaignPlanner.Brain brain(Context c) {
        final Context app = c.getApplicationContext();
        final LocalModel model = ai.ibiko.llm.ModelHub.get(app).model;
        if (model != null && model.apiChosen()) {
            // the app's one brain: the chat's API order, switching and resting exactly as the chat does
            return (system, prompt, tokens) -> LocalModel.inBackground(() -> {
                String got = model.chainTask(system, prompt, tokens);
                return got != null || !model.ready() ? got : model.task(system, prompt, tokens, null);
            });
        }
        final List<ai.ibiko.llm.Providers> order = usable(app);
        if (!order.isEmpty()) {
            // the chat screen isn't loaded (an alarm woke Ibiko): the same order, asked here
            return (system, prompt, tokens) -> {
                String got = ordered(app, order, system, prompt, tokens, System.currentTimeMillis());
                if (got == null && model != null && model.ready()) {
                    got = LocalModel.inBackground(() -> model.task(system, prompt, tokens, null));
                }
                return got;
            };
        }
        if (model == null || !(model.ready() || model.remoteOn())) {
            return null;
        }
        return background(model);
    }

    /** The providers set up, in the app's order (AI providers screen): the primary, then its backups. */
    static List<ai.ibiko.llm.Providers> usable(Context c) {
        ai.ibiko.llm.ProviderStore store = new ai.ibiko.llm.ProviderStore(c);
        List<ai.ibiko.llm.Providers> out = new ArrayList<ai.ibiko.llm.Providers>();
        for (ai.ibiko.llm.Providers p : store.usable()) {
            if (store.brain(p) != null) {
                out.add(p);
            }
        }
        return out;
    }

    /**
     * Asks the providers in {@code order}, resting ones last; one that fails rests as the chat's would (its daily
     * limit until it resets, a short wait otherwise), and the next is asked. Null when none answered.
     */
    static String ordered(Context c, List<ai.ibiko.llm.Providers> order, String system, String prompt, int tokens, long now) {
        ai.ibiko.llm.ProviderStore store = new ai.ibiko.llm.ProviderStore(c);
        List<ai.ibiko.llm.Providers> ready = new ArrayList<ai.ibiko.llm.Providers>(), resting = new ArrayList<ai.ibiko.llm.Providers>();
        for (ai.ibiko.llm.Providers p : order) {
            (store.restUntil(p.title) > now ? resting : ready).add(p);
        }
        ready.addAll(resting);
        for (ai.ibiko.llm.Providers p : ready) {
            ai.ibiko.llm.RemoteBrain b = store.brain(p);
            if (b == null) {
                continue;
            }
            List<String[]> turns = new ArrayList<String[]>();
            turns.add(new String[]{"user", prompt});
            String got = b.chat(system, turns, tokens, 0.7f, null);
            if (got != null && !got.trim().isEmpty()) {
                return got;
            }
            String why = b.problem() == null ? "it sent nothing back" : b.problem();
            store.setRest(p.title, LocalModel.restUntil(why, System.currentTimeMillis()), why);
        }
        return null;
    }

    /** Whether an API model does the studio's work (calls can run side by side). */
    static boolean api(Context c) {
        return chosen(c) != null;
    }

    /** {@code model} as campaign work: on the API when one is on, else the phone's model; background either way. */
    public static CampaignPlanner.Brain background(final LocalModel model) {
        return (system, prompt, tokens) -> LocalModel.inBackground(() -> {
            String got = model.remoteOn() ? model.remoteTask(system, prompt, tokens) : null;
            return got != null ? got : model.task(system, prompt, tokens, null);
        });
    }

    /**
     * The campaign's accounts as the planner sees them (signed-in Facebook and X accounts), and with {@code handoff}
     * the networks the person shares on from the app.
     */
    public static List<CampaignPlanner.Seat> seats(Context ctx, Campaign c, boolean handoff) {
        List<CampaignPlanner.Seat> out = new ArrayList<CampaignPlanner.Seat>();
        if (handoff) {
            for (String n : c.handoff) {
                out.add(new CampaignPlanner.Seat(CampaignPlanner.HANDOFF + n, n, CampaignRunner.shown(n) + " (you tap Share)"));
            }
        }
        SocialAccounts all = SocialWeb.accounts(ctx);
        for (String id : c.accounts) {
            SocialAccounts.Account acc = all.get(id);
            boolean api = acc != null && ai.ibiko.social.ApiPoster.ready(ctx, acc.platform);
            if (acc != null && (acc.signedIn || api) && (acc.platform == Platform.X || acc.platform == Platform.FACEBOOK || api)) {
                out.add(new CampaignPlanner.Seat(acc.id, acc.platform.name().toLowerCase(java.util.Locale.ROOT), acc.label));
            }
        }
        return out;
    }

    /**
     * The brief waiting from the form or the chat ({@link CampaignDraft#offer}): kept as a draft, its conversation
     * started with the brief, and planned in the background. Returns its id, or null when there was none.
     */
    public static String startWaiting(Context ctx) {
        return begin(ctx, CampaignDraft.take());
    }

    /**
     * Keeps {@code c} as a draft, starts its conversation with the brief, and plans it in the background.
     * Returns its id, or null when there was nothing to plan.
     */
    public static String begin(Context ctx, Campaign c) {
        if (c == null) {
            return null;
        }
        final Context app = ctx.getApplicationContext();
        if (c.name == null || c.name.trim().isEmpty()) {
            String title = c.brief.offer.isEmpty() ? c.brief.business : c.brief.offer;
            title = title.replaceAll("\\s+", " ").trim();
            c.name = title.length() > 50 ? title.substring(0, 50).trim() + "…" : title;
        }
        try {
            CampaignRunner.store(app).put(c);
        } catch (java.io.IOException first) {
            try {
                CampaignRunner.store(app).put(c);
            } catch (java.io.IOException again) {
                return null; // planning a campaign the phone didn't keep would open an empty room
            }
        }
        if (CampaignRunner.store(app).get(c.id) == null) {
            return null;
        }
        CampaignChat chat = chat(app, c.id);
        chat.add(CampaignChat.YOU, "brief", CampaignBoard.brief(c, SocialWeb.accounts(app)), System.currentTimeMillis());
        plan(app, c);
        return c.id;
    }

    /** Plans {@code c} in the background; its conversation and the planning notification follow it. */
    static void plan(final Context app, final Campaign c) {
        final CampaignChat chat = chat(app, c.id);
        final CampaignPlanner.Brain brain = brain(app);
        if (brain == null) {
            chat.add(CampaignChat.STUDIO, "text", "Planning needs a brain: choose an API model, or download one for the phone,"
                    + " in Ibiko's chat (the model name at the top). Then say “plan it” here.", System.currentTimeMillis());
            return;
        }
        final String title = c.name;
        CampaignDraft.started(c.id);
        CampaignDraft.at(app, c.id, title, "Planning the campaign");
        chat.add(CampaignChat.STUDIO, "note", "Planning: the strategy, every post with its words and picture, and the searches"
                + " for people who need it. You can leave this screen; it carries on.", System.currentTimeMillis());
        new Thread(() -> {
            // kept alive while it plans: Ibiko's running notification keeps Android from closing the app mid-plan
            // (a plan cut off that way would stop without a word)
            try {
                ai.ibiko.main.KeepAlive.status(app, "plan-" + c.id, "Planning \u201c" + title + "\u201d",
                        "Writing the posts and drawing their pictures", -1);
            } catch (RuntimeException ignored) {
                // it plans all the same
            }
            try {
            try {
                java.util.List<Campaign> ever = new java.util.ArrayList<Campaign>(CampaignRunner.store(app).all());
                ever.addAll(CampaignRunner.archive(app).all()); // deleted campaigns' history still teaches the next plan
                c.brief.lessons = Sales.withLessons(CampaignRunner.results(app).lessons(sameBusiness(ever, c), TimeZone.getDefault()),
                        Sales.repeat(CampaignRunner.sales(app).all(), ever, CampaignRunner.catalog(app).all(), TimeZone.getDefault()));
            } catch (RuntimeException e) {
                c.brief.lessons = "";
            }
            // the niche's hashtags people use now, searched with one of the campaign's accounts that can search
            try {
                CampaignDraft.at(app, c.id, title, "Looking up the hashtags people use for this");
                c.brief.hashtags = Hashtags.find(c.brief, hashtagSearch(app, c));
            } catch (RuntimeException e) {
                c.brief.hashtags = "";
            }
            final boolean api = api(app);
            final java.util.Set<String> shown = new java.util.HashSet<String>();
            final int[] told = {0};
            CampaignPlanner.Progress progress = new CampaignPlanner.Progress() {
                @Override
                public void at(String what) {
                    CampaignDraft.at(app, c.id, title, what);
                }

                @Override
                public void ready(Campaign plan, int ready, int total) {
                    // the posts written so far go on the phone at once, to read and edit while the rest are written
                    publish(app, plan, shown);
                    int quarter = Math.max(1, total / 4);
                    if (told[0] == 0 || ready - told[0] >= quarter) {
                        chat.add(CampaignChat.STUDIO, "text", (told[0] == 0 ? "The first posts are ready: " : "More posts are ready: ")
                                + ready + " of " + total + ". Tap “All posts” to read them and tell me what to change while I"
                                + " write the rest. Nothing is posted before you approve.", System.currentTimeMillis());
                        told[0] = ready;
                    }
                }
            };
            String why;
            try {
                why = CampaignPlanner.build(c, seats(app, c, true), brain, progress,
                        () -> CampaignDraft.isStopped(c.id), TimeZone.getDefault(), api ? CampaignPlanner.WORKERS : 1);
            } catch (RuntimeException e) {
                why = "something went wrong while planning (" + e.getClass().getSimpleName() + ")";
            }
            if (!shown.isEmpty()) {
                publish(app, c, shown); // the last posts in, on top of any edits made while planning
                Campaign kept = CampaignRunner.store(app).get(c.id);
                if (kept != null) {
                    c.items.clear();
                    c.items.addAll(kept.items);
                }
            }
            boolean stopped = CampaignDraft.isStopped(c.id);
            if (why == null && !stopped) {
                // every picture drawn and saved now: the plan is whole on the phone, and posting makes nothing later
                for (int i = 0; i < c.items.size() && !CampaignDraft.isStopped(c.id); i++) {
                    Campaign.Item it = c.items.get(i);
                    if (!it.imageHtml.isEmpty()) {
                        if (i % 3 == 0) {
                            CampaignDraft.at(app, c.id, title, "Drawing pictures " + (i + 1) + " of " + c.items.size());
                        }
                        CampaignRunner.pictureOf(app, c, it);
                    }
                }
                stopped = CampaignDraft.isStopped(c.id);
            }
            CampaignDraft.finished(app, c.id);
            if ((why != null || stopped) && !c.items.isEmpty()) {
                // stopped or cut short with posts already written: they are kept to review, never thrown away
                c.unwritten = Math.max(c.unwritten, 0);
                settle(app, c, !shown.isEmpty());
                chat.add(CampaignChat.STUDIO, "plan", (stopped ? "Planning stopped. " : "Planning ended early (" + why + "). ")
                        + c.items.size() + (c.items.size() == 1 ? " post is" : " posts are") + " written and kept: tap “All posts”"
                        + " to review them. Say “add the missing posts” to write the rest. Nothing was posted.",
                        System.currentTimeMillis());
                CampaignDraft.show(app, c.id, "“" + title + "”: " + c.items.size() + " posts to review",
                        "Planning " + (stopped ? "stopped" : "ended early") + "; the posts written are kept. Nothing was posted.", false);
                return;
            }
            if (why != null || stopped) {
                c.items.clear(); // a draft with no plan: shown as "Planning stopped", to plan again or delete
                save(app, c);
                chat.add(CampaignChat.STUDIO, "text", stopped ? "Planning stopped. Nothing was posted. Say “plan it” to start again."
                        : "The campaign wasn't planned: " + why + " Nothing was posted. Say “plan it” to try again.",
                        System.currentTimeMillis());
                CampaignDraft.show(app, c.id, stopped ? "Campaign planning stopped" : "The campaign wasn't planned",
                        stopped ? "“" + title + "” was stopped. Nothing was posted." : why, false);
                return;
            }
            settle(app, c, !shown.isEmpty());
            chat.add(CampaignChat.STUDIO, "plan", "Your campaign “" + c.name + "” is planned: " + c.items.size()
                    + " posts over " + c.days + " days" + (c.themes.isEmpty() ? "" : ", themes: " + String.join(", ", c.themes))
                    + (c.unwritten > 0 ? " (" + c.unwritten + (c.unwritten == 1 ? " post" : " posts") + " couldn't be written:"
                    + " say \u201cadd the missing posts\u201d to try them again)" : "")
                    + ". Every post's words and picture are ready on the phone. Look through them, tell me what to change, and"
                    + " approve when it's right. Nothing is posted before you do.", System.currentTimeMillis());
            CampaignDraft.show(app, c.id, "“" + c.name + "” is ready to review", c.items.size() + " posts over "
                    + c.days + " days. Tap to read the plan and approve it. Nothing is posted before you do.", false);
            } finally {
                try {
                    ai.ibiko.main.KeepAlive.done(app, "plan-" + c.id);
                } catch (RuntimeException ignored) {
                    // nothing was shown
                }
            }
        }, "ibiko-campaign-plan").start();
    }

    /**
     * A new picture for one post from the image generator: the studio's model designs it afresh; when it can't, the
     * formula draws a fresh one. Off the main thread. The picture's file, or null.
     */
    public static File newPicture(Context ctx, Campaign camp, Campaign.Item it) {
        Context app = ctx.getApplicationContext();
        CampaignPlanner.Brain brain = brain(app);
        if (brain != null) {
            String page = CampaignImage.page(brain.ask(ai.ibiko.design.HtmlDraw.system(CampaignImage.SIDE, CampaignImage.SIDE)
                    + " " + ai.ibiko.design.HtmlDraw.FOR_POSTS + " Make it different from the picture it had.",
                    CampaignPlanner.designBrief(camp, it), 5000));
            if (!page.isEmpty()) {
                return CampaignRunner.redraw(app, camp, it, page);
            }
        }
        return CampaignRunner.redraw(app, camp, it, null);
    }

    /**
     * Puts the posts written so far on the phone, keeping what the person did meanwhile: a post already shown stays as
     * they left it (edited, or taken out), and only posts not shown before are added. {@code shown} remembers which.
     */
    static synchronized void publish(Context app, Campaign plan, java.util.Set<String> shown) {
        Campaign stored = CampaignRunner.store(app).get(plan.id);
        Campaign out = stored != null ? stored : plan;
        if (stored != null) {
            stored.name = plan.name;
            stored.themes.clear();
            stored.themes.addAll(plan.themes);
            stored.searches.clear();
            stored.searches.addAll(plan.searches);
            stored.unwritten = plan.unwritten;
            for (Campaign.Item it : plan.items) {
                if (!shown.contains(it.id)) {
                    stored.items.add(it);
                }
            }
            stored.items.sort((x, y) -> Long.compare(x.at, y.at));
        }
        for (Campaign.Item it : plan.items) {
            shown.add(it.id);
        }
        save(app, out);
    }

    /**
     * The finished plan saved over the campaign as it is on the phone now. Once posts were published the owner may have
     * edited or taken some out while the pictures were drawn: their version stays, and only the drawn picture goes on a
     * post whose words on the picture are unchanged.
     */
    static void settle(Context app, Campaign c, boolean published) {
        Campaign stored = published ? CampaignRunner.store(app).get(c.id) : null;
        if (stored == null) {
            save(app, c);
            return;
        }
        stored.name = c.name;
        stored.days = c.days;
        stored.perDay = c.perDay;
        stored.unwritten = c.unwritten;
        stored.brief.lessons = c.brief.lessons;
        stored.brief.hashtags = c.brief.hashtags;
        java.util.Map<String, Campaign.Item> drawn = new java.util.HashMap<String, Campaign.Item>();
        for (Campaign.Item it : c.items) {
            drawn.put(it.id, it);
        }
        for (Campaign.Item it : stored.items) {
            Campaign.Item d = drawn.get(it.id);
            if (d != null && it.imagePath.isEmpty() && !d.imagePath.isEmpty() && !it.own
                    && it.headline.equals(d.headline) && it.line.equals(d.line)) {
                it.imagePath = d.imagePath;
                it.imageHtml = d.imageHtml;
                it.seed = d.seed;
                it.designed = d.designed;
            }
        }
        save(app, stored);
    }

    private static void save(Context app, Campaign c) {
        try {
            CampaignRunner.store(app).put(c);
        } catch (java.io.IOException ignored) {
            // shown as it was
        }
    }

    /** Instructions the owner stopped: their answer is let go and nothing is changed. */
    private static final java.util.Set<String> STOPPED = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /** Stop: the instruction under way for this campaign changes nothing when its answer comes in. */
    public static void stop(String campaignId) {
        if (campaignId != null && thinking.contains(campaignId)) {
            STOPPED.add(campaignId);
        }
    }

    /**
     * An instruction from the owner in the campaign's conversation: the studio changes the plan and says what it did.
     * "Plan it" on a campaign with no plan plans it again. {@code done} runs (on the calling thread's choosing: the
     * caller posts it) when the answer is in.
     */
    public static void instruct(final Context ctx, final String campaignId, final String said, final Runnable done) {
        final Context app = ctx.getApplicationContext();
        STOPPED.remove(campaignId);
        final CampaignChat chat = chat(app, campaignId);
        chat.add(CampaignChat.YOU, "text", said, System.currentTimeMillis());
        final Campaign first = CampaignRunner.store(app).get(campaignId);
        if (first == null) {
            if (done != null) {
                done.run(); // gone: whoever waits for the answer isn't left waiting minutes for nothing
            }
            return;
        }
        if (first.items.isEmpty() && first.status == Campaign.Status.DRAFT && CampaignDraft.planning(campaignId) == null) {
            plan(app, first); // nothing planned yet: any word plans it
            if (done != null) {
                done.run();
            }
            return;
        }
        final CampaignPlanner.Brain brain = brain(app);
        if (brain == null) {
            chat.add(CampaignChat.STUDIO, "text", "I need a brain for that: choose an API model or download one for the phone in"
                    + " Ibiko's chat.", System.currentTimeMillis());
            if (done != null) {
                done.run();
            }
            return;
        }
        // a picture sent here is kept, so "use it as the logo" works with it or on a later message
        java.util.List<String> sent = ai.ibiko.chat.Attachments.images(said);
        android.content.SharedPreferences prefs = app.getSharedPreferences("ibiko", Context.MODE_PRIVATE);
        if (!sent.isEmpty()) {
            prefs.edit().putString(SENT_PICTURE + campaignId, sent.get(sent.size() - 1))
                    .putLong(SENT_PICTURE + campaignId + ".at", System.currentTimeMillis()).apply();
        }
        final String words = ai.ibiko.chat.Attachments.words(said);
        String recent = System.currentTimeMillis() - prefs.getLong(SENT_PICTURE + campaignId + ".at", 0) < 6 * 3_600_000L
                ? prefs.getString(SENT_PICTURE + campaignId, "") : "";
        boolean meant = !sent.isEmpty() || words.toLowerCase(java.util.Locale.ROOT).matches("(?s).*\\b(this|that|it|image|picture|photo|pic)\\b.*");
        if (StudioEdit.logoAsked(words) && meant && !recent.isEmpty() && new java.io.File(recent).isFile()) {
            chat.add(CampaignChat.STUDIO, "text", useAsLogo(app, campaignId, new java.io.File(recent)), System.currentTimeMillis());
            if (done != null) {
                done.run();
            }
            return;
        }
        final String forBrain = sent.isEmpty() ? said : (words.isEmpty() ? "(sent a picture)" : words)
                + " [the owner attached a picture; it can become the campaign's logo if they say so]";
        thinking.add(campaignId);
        new Thread(() -> {
            try {
                TimeZone zone = TimeZone.getDefault();
                Campaign c = CampaignRunner.store(app).get(campaignId);
                if (c == null) {
                    return;
                }
                List<CampaignPlanner.Seat> seats = seats(app, c, true);
                String before = ai.ibiko.chat.Attachments.withoutImages(chat.recent(8));
                String prompt = (before.isEmpty() ? "" : "Earlier in this conversation:\n" + before + "\n\n")
                        + StudioEdit.prompt(c, seats, forBrain, zone, CampaignRunner.results(app));
                String reply = brain.ask(StudioEdit.SYSTEM, prompt, 3500);
                if (STOPPED.remove(campaignId)) {
                    chat.add(CampaignChat.STUDIO, "text", "Stopped. Nothing was changed.", System.currentTimeMillis());
                    return;
                }
                // made on the campaign as it is now (a post may have gone out while the brain thought)
                Campaign now = CampaignRunner.store(app).get(campaignId);
                if (now == null) {
                    return;
                }
                StudioEdit.Done d = StudioEdit.apply(now, reply, seats, zone);
                if (d.changed()) {
                    save(app, now);
                    CampaignRunner.arm(app, 0);
                }
                if (d.approve && CampaignDraft.planning(campaignId) == null) {
                    String why = CampaignRunner.start(app, now); // the owner approved it in words
                    d.reply += why == null ? "" : "\n\n" + why;
                    d.started = why == null;
                }
                for (Campaign.Item it : d.newItems) {
                    newPicture(app, now, it); // each added post's own picture, designed by the model
                }
                for (Campaign.Item it : d.redraw) {
                    if (!d.newItems.contains(it)) {
                        newPicture(app, now, it); // drawn again to what the owner described
                    }
                }
                if (!d.redraw.isEmpty()) {
                    save(app, now);
                }
                StringBuilder what = new StringBuilder();
                if (!d.plan.isEmpty()) {
                    what.append("Plan:");
                    for (int i = 0; i < d.plan.size(); i++) {
                        what.append("\n").append(i + 1).append(". ").append(d.plan.get(i));
                    }
                    what.append("\n\n");
                }
                what.append(d.reply);
                if (d.changed() || d.started) {
                    what.append("\n\n").append(summary(d));
                }
                chat.add(CampaignChat.STUDIO, "text", what.toString(), System.currentTimeMillis());
            } catch (RuntimeException e) {
                chat.add(CampaignChat.STUDIO, "text", "Something went wrong with that (" + e.getClass().getSimpleName() + "). Try again?",
                        System.currentTimeMillis());
            } finally {
                thinking.remove(campaignId);
                if (done != null) {
                    done.run();
                }
            }
        }, "ibiko-campaign-studio").start();
    }

    /** Where the last picture the owner sent in a campaign's chat is noted (with ".at", when). */
    static final String SENT_PICTURE = "campaign_sent_picture_";

    /**
     * The picture becomes the campaign's logo, and every picture still to go out is drawn again as a poster that
     * carries it (videos are made from those pictures, with the logo on their end card). Posts already out stay.
     */
    static String useAsLogo(Context app, String campaignId, java.io.File picture) {
        Campaign c = CampaignRunner.store(app).get(campaignId);
        if (c == null) {
            return "That campaign isn't here any more.";
        }
        if (!CampaignArt.keepLogo(app, c.brief, c.id, picture)) {
            return "I couldn't read that picture to use it as the logo. Send it again, as a photo?";
        }
        int redrawn = 0;
        boolean wasPosters = c.posters;
        c.posters = true; // the logo is drawn on posters
        for (Campaign.Item it : c.items) {
            if ((it.state == Campaign.State.PLANNED || it.state == Campaign.State.FAILED || ContentCalendar.held(it)) && !it.own) {
                it.designed = false;
                it.imageHtml = CampaignPlanner.picture(c, it, Catalog.photoOf(c, it));
                it.imagePath = "";
                redrawn++;
            }
        }
        save(app, c);
        return "Done: that picture is now the logo." + (redrawn > 0 ? " " + redrawn + (redrawn == 1 ? " picture" : " pictures")
                + " still to go out will be drawn again with it" + (wasPosters ? "" : ", as advertising posters") : "")
                + (c.clips ? ", and the videos made from them carry it too." : ".")
                + " Posts already out stay as they are.";
    }

    /** What changed, in a line: "2 posts rewritten · 3 added · 1 taken out · paused". */
    static String summary(StudioEdit.Done d) {
        List<String> parts = new ArrayList<String>();
        if (d.edited > 0) {
            parts.add(d.edited + (d.edited == 1 ? " post rewritten" : " posts rewritten"));
        }
        if (d.added > 0) {
            parts.add(d.added + " added");
        }
        if (d.held > 0) {
            parts.add(d.held + " held");
        }
        if (d.letGo > 0) {
            parts.add(d.letGo + " let go");
        }
        if (d.moved > 0) {
            parts.add(d.moved + " moved");
        }
        if (d.settings > 0) {
            parts.add(d.settings + (d.settings == 1 ? " setting changed" : " settings changed"));
        }
        if (d.started) {
            parts.add("approved and started");
        }
        if (d.removed > 0) {
            parts.add(d.removed + " taken out");
        }
        if (d.paused) {
            parts.add("paused");
        }
        if (d.resumed) {
            parts.add("running again");
        }
        return String.join(" · ", parts);
    }

    /** A search with the first of the campaign's accounts on X or Facebook (they can search), or null when it has none. */
    static Hashtags.Search hashtagSearch(final Context app, Campaign c) {
        for (String id : c.accounts) {
            final ai.ibiko.social.SocialAccounts.Account acc = SocialWeb.accounts(app).get(id);
            if (acc != null && (acc.platform == Platform.X || acc.platform == Platform.FACEBOOK)) {
                return query -> LeadSender.as(app, acc, () -> SocialWeb.search(app, acc.platform, query, 6000), null);
            }
        }
        return null;
    }

    /** Earlier campaigns of the same business: one business never learns from another's results. */
    static java.util.List<Campaign> sameBusiness(java.util.List<Campaign> all, Campaign c) {
        if (c.brief.brandId.isEmpty()) {
            return all;
        }
        java.util.List<Campaign> out = new java.util.ArrayList<Campaign>();
        for (Campaign e : all) {
            if (c.brief.brandId.equals(e.brief.brandId)) {
                out.add(e);
            }
        }
        return out;
    }
}
