package ai.ibiko;

import java.util.List;
import java.util.Locale;

import ai.ibiko.chat.ChatBook;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignChat;
import ai.ibiko.social.campaign.CampaignDraft;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.CampaignStudio;

/**
 * A campaign's studio conversation as a chat like any other: a page of the one chat screen, with one purpose. What the
 * owner sends takes the same way as every message ({@link BrainGate}): it shows as theirs, the working steps show while
 * the studio changes the plan, and the studio's answer comes back as a reply (the plan with buttons to review it, to see
 * the posts, to ask how it's doing). Planning that goes on in the background shows as steps on the chat too. The studio
 * keeps its own record of the talk ({@link CampaignChat}), which it reads to follow what was asked before; this page
 * shows it.
 */
public final class CampaignRoom {
    /** The extra on a chat-screen intent that opens a campaign's conversation. */
    public static final String EXTRA = "open_campaign";
    private static final String PAGE = "campaign_page_", SEEN = "campaign_seen_", PURPOSE = "chat_campaign_",
            STEPS = "campaign_steps_shown_";

    /** The extra that puts words in the chat's message box (a campaign is created by asking, not by a form). */
    public static final String COMPOSE = "compose_prompt";

    /** The chat screen with a campaign request started in the message box, for the owner to finish and send. */
    public static android.content.Intent create(android.content.Context c) {
        return create(c, "Plan a marketing campaign for my business: ");
    }

    /** The chat screen with {@code words} in the message box (a follow-up campaign's request, say), for the owner to send. */
    public static android.content.Intent create(android.content.Context c, String words) {
        return new android.content.Intent(c, MainActivity.class)
                .putExtra(COMPOSE, words)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /** An intent that opens the campaign's conversation on the chat screen. */
    public static android.content.Intent intent(android.content.Context c, String campaignId) {
        return new android.content.Intent(c, MainActivity.class).putExtra(EXTRA, campaignId).putExtra(KEY, key(c))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private final MainActivity a;
    /** The campaign the studio is working on for a message sent here, or null. */
    private volatile String working;
    private String planningShown;
    private boolean ticking;

    CampaignRoom(MainActivity a) {
        this.a = a;
    }

    /** Whether the studio is working on a message sent here: Stop and the steps show, as for any reply. */
    boolean working() {
        return working != null;
    }

    /** True when the owner asks something (how it did, what's next) rather than asking for a change. */
    public static boolean asking(String text) {
        String t = text == null ? "" : text.trim().toLowerCase(java.util.Locale.ROOT);
        return t.endsWith("?") || t.matches("^(how|what|when|why|which|who|where|did|does|do|is|are|was|were|has|have|can|could|will|show|tell|give me)\\b.*");
    }

    /** The campaign whose conversation is on screen, or null. */
    String onScreen() {
        if (a.prefs == null || a.chats == null || a.chats.current() == null) {
            return null;
        }
        return a.prefs.getString(PURPOSE + a.chats.current().id, null);
    }

    /** The chat screen was opened for a campaign ({@link #intent}): its conversation is shown. */
    /** Set on Ibiko's own intents: another app starting the chat screen can't open a campaign or fill the box. */
    static final String KEY = "ibiko_key";

    static synchronized String key(android.content.Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("ibiko", android.content.Context.MODE_PRIVATE);
        String k = p.getString("intent_key", null);
        if (k == null) {
            k = java.util.UUID.randomUUID().toString();
            p.edit().putString("intent_key", k).apply();
        }
        return k;
    }

    void fromIntent(android.content.Intent i) {
        if (i != null && (i.hasExtra(COMPOSE) || i.hasExtra(EXTRA)) && !key(a).equals(i.getStringExtra(KEY))) {
            i.removeExtra(COMPOSE); // not from Ibiko: its campaign and words are ignored
            i.removeExtra(EXTRA);
        }
        String words = i == null ? null : i.getStringExtra(COMPOSE);
        if (words != null) {
            i.removeExtra(COMPOSE);
            compose(words);
        }
        if (i != null && i.getBooleanExtra(ai.ibiko.social.campaign.Digest.EXTRA, false)) {
            // the daily summary's notification, tapped: the summary in the chat
            i.removeExtra(ai.ibiko.social.campaign.Digest.EXTRA);
            String d = ai.ibiko.social.campaign.Digest.last(a);
            if (!d.isEmpty()) {
                a.play(ai.ibiko.turn.LocalTurn.speakAs(a.stage == null ? "ibiko" : a.stage.agent(), d), null);
            }
        }
        String id = i == null ? null : i.getStringExtra(EXTRA);
        if (id == null) {
            return;
        }
        i.removeExtra(EXTRA);
        open(id);
        if (words != null) {
            compose(words); // after the campaign's chat is on screen, so switching chats doesn't clear it
        }
    }

    private void compose(String words) {
        android.widget.EditText field = a.findViewById(R.id.et_message);
        if (field != null) {
            field.setText(words);
            field.setSelection(words.length());
            field.requestFocus();
        }
    }

    /** Opens a campaign's conversation as the chat on screen, made the first time from the studio's record. */
    void open(String campaignId) {
        Campaign c = CampaignRunner.store(a).get(campaignId);
        if (c == null || a.chats == null) {
            return;
        }
        String page = a.prefs.getString(PAGE + campaignId, null);
        if (LearningRoom.isLearning(a.prefs, page)) {
            page = null; // an earlier version put the campaign in the Learning chat: it gets its own now
        }
        if (section(page) == null) {
            ChatBook.Section s = a.chats.openOwn(c.name == null || c.name.trim().isEmpty() ? "Campaign" : c.name.trim(), "ibiko", false);
            page = s.id;
            a.prefs.edit().putString(PAGE + campaignId, page).putString(PURPOSE + page, campaignId).putInt(SEEN + campaignId, 0).apply();
        }
        a.prefs.edit().putString(PURPOSE + page, campaignId).apply(); // this chat now carries on this campaign
        if (a.chatPane != null) {
            a.chatPane.openChatById(page);
        } else {
            a.chats.use(page);
        }
        sync();
        watch();
    }

    /** Keeps the chat on screen up to date with its campaign (its planning steps, the studio's messages). */
    void watch() {
        if (!ticking) {
            ticking = true;
            a.handler.postDelayed(tick, 1500);
        }
    }

    /**
     * A campaign asked for in an ordinary chat is built in that same chat: its planning steps, the plan and every change
     * show there, and what is said there goes to the campaign; no second chat. What the studio recorded so far (the brief,
     * already said here in the owner's words) counts as shown.
     */
    void adopt(String campaignId, String chatId) {
        if (campaignId == null || chatId == null || a.prefs == null) {
            return;
        }
        if (LearningRoom.isLearning(a.prefs, chatId)) {
            open(campaignId); // asked in the Learning chat: the campaign gets its own chat, the Learning chat stays for learning
            return;
        }
        a.prefs.edit().putString(PAGE + campaignId, chatId).putString(PURPOSE + chatId, campaignId)
                .putInt(SEEN + campaignId, CampaignStudio.chat(a, campaignId).all().size()).putInt(STEPS + campaignId, 0).apply();
        sync();
        watch();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (a.isFinishing()) {
                ticking = false;
                return;
            }
            try {
                sync();
            } catch (RuntimeException e) {
                // shown at the next look
            }
            a.handler.postDelayed(this, 2000);
        }
    };

    /**
     * What the studio said that this page doesn't show yet (planning in the background, a plan that's ready), and the
     * planning under way as working steps.
     */
    private static final java.util.regex.Pattern PICTURES = java.util.regex.Pattern.compile("^(Designing|Drawing) pictures (\\d+) of \\d+");
    /** The last picture a step pointed at, so the next one opens only the pictures made since. */
    private int picturesShown;

    void sync() {
        String id = onScreen();
        if (id == null) {
            return;
        }
        Campaign c = CampaignRunner.store(a).get(id);
        if (c == null) {
            return;
        }
        String planning = CampaignDraft.planning(id);
        if (working == null && a.chatPane != null) {
            // every planning step not on this chat yet, in order: steps made while the owner was elsewhere (another chat,
            // the app closed) are added on return, never jumped over
            List<String> steps = CampaignDraft.steps(id);
            int shown = Math.min(a.prefs.getInt(STEPS + id, 0), steps.size());
            for (int i = shown; i < steps.size(); i++) {
                String step = steps.get(i);
                java.util.regex.Matcher pm = PICTURES.matcher(step);
                if (pm.find()) {
                    // a pictures step opens the pictures made since the last one
                    int to = Integer.parseInt(pm.group(2));
                    int from = picturesShown > 0 && picturesShown < to ? picturesShown + 1 : Math.max(1, to - 5);
                    step = step + ai.ibiko.agent.StepDetail.pictures(id, from, to);
                    picturesShown = to;
                }
                a.chatPane.activityStep(step);
                planningShown = step;
            }
            if (steps.size() > shown) {
                a.prefs.edit().putInt(STEPS + id, steps.size()).apply();
            }
            if (planning == null && planningShown != null) {
                planningShown = null; // done: the steps fold into one line above the plan
                picturesShown = 0;
                a.chatPane.activityEnd();
            }
        }
        if (working == null) {
            showNew(id, c);
        }
    }

    /** The studio's messages this page hasn't shown, each as the chat shows a message of its kind. */
    private void showNew(String id, Campaign c) {
        String page = a.prefs.getString(PAGE + id, null);
        if (page == null) {
            return;
        }
        List<CampaignChat.Entry> all = CampaignStudio.chat(a, id).all();
        int seen = a.prefs.getInt(SEEN + id, 0);
        if (seen >= all.size()) {
            return;
        }
        for (int i = seen; i < all.size(); i++) {
            CampaignChat.Entry e = all.get(i);
            if (CampaignChat.YOU.equals(e.who)) {
                a.chats.addTo(page, "user", "text", "brief".equals(e.kind) ? "Campaign brief\n\n" + e.text.replaceFirst("^New social media campaign\\s*", "")
                        : e.text, "ibiko");
            } else {
                a.chats.addTo(page, "assistant", "text", shown(c, e), "ibiko");
            }
        }
        a.prefs.edit().putInt(SEEN + id, all.size()).apply();
        if (a.chatPane != null) {
            a.chatPane.show();
        }
    }

    /** A studio message as a reply: a ready plan comes with buttons to review it, see the posts, ask how it's doing. */
    private static String shown(Campaign c, CampaignChat.Entry e) {
        if ("plan".equals(e.kind)) {
            boolean review = c.status == Campaign.Status.DRAFT && !c.items.isEmpty();
            return "The plan is ready. " + e.text + "\n[buttons: " + (review ? "Review and approve | " : "") + "Show the posts | How is it doing?]";
        }
        return e.text;
    }

    /**
     * A message sent in a campaign's conversation, after it is shown as the owner's (the usual way): done here, true;
     * false when the chat on screen isn't a campaign's.
     */
    boolean handle(final String text) {
        final String id = onScreen();
        if (id == null || text == null) {
            return false;
        }
        final Campaign c = CampaignRunner.store(a).get(id);
        if (c == null) {
            return false;
        }
        String low = text.trim().toLowerCase(Locale.ROOT).replaceAll("[.!?]+$", "");
        final String agent = a.stage == null ? "ibiko" : a.stage.agent();
        if (low.matches("review(?: and approve)?(?: the plan)?|approve(?: the plan)?|review the posts")) {
            // the review sheet: every post, to change and approve
            ai.ibiko.chat.ui.CampaignReview.show(a, c, () -> {
                seenUpTo(id);
                a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, state(CampaignRunner.store(a).get(id))), null);
            });
            a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, "Here's the plan to review: change any post, then approve it to start."), null);
            return true;
        }
        if (low.matches("(?:please )?(?:delete|remove|cancel and delete|get rid of)(?: this| the| my)? campaign(?: for good)?")) {
            // asked first, as from its page; the campaign's posts already out stay on the networks
            ai.ibiko.chat.ui.CampaignMenu.confirmDelete(a, c, () -> a.play(ai.ibiko.turn.LocalTurn.speakAs(agent,
                    "Deleted. Its posts that already went out stay on the networks; nothing else will go out."), null));
            return true;
        }
        if (ai.ibiko.social.campaign.CampaignControls.postNowAsked(low)) {
            return postNow(c, agent);
        }
        if (ai.ibiko.social.campaign.CampaignControls.contentAsked(low)
                || low.matches("(?:show(?: me)?|list|see)(?: the| all the| all)? posts|the posts|posts")) {
            return showContent(c, agent);
        }
        if (ai.ibiko.social.campaign.CampaignControls.howAsked(low)) {
            a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, today(c)), null);
            return true;
        }
        if (low.matches("(?:open|show)(?: the)? (?:campaign|dashboard|campaign dashboard|campaign settings|settings)|campaign settings|dashboard")) {
            a.startActivity(new android.content.Intent(a, ai.ibiko.chat.ui.CampaignActivity.class).putExtra(ai.ibiko.chat.ui.CampaignActivity.EXTRA_ID, id));
            a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, "Opening the campaign: its posts, pictures, settings and pause."), null);
            return true;
        }
        // an instruction for the studio: its steps show while it works, and its answer comes back as the reply
        seenUpTo(id);
        working = id;
        a.refreshSend();
        if (a.chatPane != null) {
            String name = c.name == null || c.name.isEmpty() ? "the campaign" : c.name;
            if (asking(text)) {
                // a question is answered, not taken as a change: the steps say what is really done
                a.chatPane.activityStep("Looking at how " + name + " is doing");
                a.chatPane.activityStep("Answering with " + CampaignStudio.chosen(a).shown());
            } else {
                a.chatPane.activityStep("Reading your instruction for " + name);
                a.chatPane.activityStep("Changing the plan with " + CampaignStudio.chosen(a).shown());
            }
        }
        final int before = CampaignStudio.chat(a, id).all().size() + 1; // with the owner's message, added by the studio
        CampaignStudio.instruct(a, id, text.trim(), () -> a.handler.post(() -> {
            working = null;
            if (a.chatPane != null) {
                a.chatPane.activityEnd();
            }
            List<CampaignChat.Entry> all = CampaignStudio.chat(a, id).all();
            Campaign now = CampaignRunner.store(a).get(id);
            StringBuilder said = new StringBuilder();
            for (int i = Math.min(before, all.size()); i < all.size(); i++) {
                if (!CampaignChat.YOU.equals(all.get(i).who)) {
                    said.append(said.length() == 0 ? "" : "\n\n").append(now == null ? all.get(i).text : shown(now, all.get(i)));
                }
            }
            a.prefs.edit().putInt(SEEN + id, all.size()).apply();
            a.refreshSend();
            if (said.length() > 0) {
                a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, said.toString()), null); // the reply, as every reply is shown
            }
        }));
        return true;
    }

    /** Stop: the instruction under way changes nothing, and the steps end now. */
    void stop() {
        String id = working;
        if (id == null) {
            return;
        }
        CampaignStudio.stop(id);
        working = null;
        if (a.chatPane != null) {
            a.chatPane.activityEnd();
        }
    }

    /** The studio's record up to now counts as shown (the owner's message is on the page already). */
    private void seenUpTo(String id) {
        a.prefs.edit().putInt(SEEN + id, CampaignStudio.chat(a, id).all().size() + 1).apply();
    }

    /** Where the campaign stands, in a line. */
    private static String state(Campaign c) {
        if (c == null) {
            return "The campaign is gone.";
        }
        int posted = 0;
        for (Campaign.Item it : c.items) {
            posted += it.state == Campaign.State.POSTED ? 1 : 0;
        }
        return (c.name == null ? "The campaign" : c.name) + " is " + c.status.name().toLowerCase(Locale.ROOT) + ": " + posted + " of " + c.items.size()
                + " posts out.";
    }

    /**
     * "Post the next post now", "show me the content and the media", "how did my campaigns do today?" from a chat that
     * isn't the campaign's own (the Learning chat). Done here, so the API model never answers them. False when it isn't
     * one of those.
     */
    boolean direct(String text) {
        if (text == null) {
            return false;
        }
        String low = text.trim().toLowerCase(Locale.ROOT).replaceAll("[.!?]+$", "");
        boolean post = ai.ibiko.social.campaign.CampaignControls.postNowAsked(low);
        boolean content = ai.ibiko.social.campaign.CampaignControls.contentAsked(low);
        boolean how = ai.ibiko.social.campaign.CampaignControls.howAsked(low);
        if (!post && !content && !how) {
            return false;
        }
        String id = onScreen();
        Campaign c = id == null ? null : CampaignRunner.store(a).get(id);
        if (c == null) {
            c = ai.ibiko.social.campaign.CampaignControls.theOne(CampaignRunner.store(a).all());
        }
        final String agent = a.stage == null ? "ibiko" : a.stage.agent();
        if (c == null) {
            a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, "Which campaign? Open it, or leave only one running."), null);
            return true;
        }
        if (post) {
            return postNow(c, agent);
        }
        if (content) {
            return showContent(c, agent);
        }
        a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, today(c)), null);
        return true;
    }

    /** Opens the posting screen on the next post that is still waiting. */
    private boolean postNow(Campaign c, String agent) {
        ai.ibiko.social.campaign.Campaign.Item it = ai.ibiko.social.campaign.CampaignControls.next(c);
        if (it == null) {
            a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, "There's no post waiting to go out."), null);
            return true;
        }
        a.startActivity(ai.ibiko.chat.ui.PostingActivity.intent(a, c.id, it.id));
        a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, "Posting the next one now on " + network(it.network)
                + ". You'll see the picture and the words go in, then Post."), null);
        return true;
    }

    /** The posts' words, then the pictures that are actually saved with them. */
    private boolean showContent(Campaign c, String agent) {
        final String page = a.chats.current() == null ? null : a.chats.current().id;
        a.play(ai.ibiko.turn.LocalTurn.speakAs(agent, ai.ibiko.social.campaign.CampaignControls.listing(c)), () -> {
            for (String path : ai.ibiko.social.campaign.CampaignControls.pictures(c, 12)) {
                a.chats.addTo(page, "assistant", "image", path, agent);
            }
            if (a.chatPane != null) {
                a.chatPane.show();
            }
        });
        return true;
    }

    /** Where the campaign stands today, from the counts kept, not from a guess. */
    private String today(Campaign c) {
        long now = System.currentTimeMillis();
        java.util.TimeZone zone = java.util.TimeZone.getDefault();
        ai.ibiko.social.campaign.TodaySummary s = ai.ibiko.social.campaign.TodaySummary.of(
                CampaignRunner.store(a).all(), now, zone);
        ai.ibiko.social.campaign.Results results = CampaignRunner.results(a);
        long views = 0, reactions = 0, talk = 0;
        for (Campaign.Item it : c.items) {
            if (it.state != Campaign.State.POSTED || results == null) {
                continue;
            }
            ai.ibiko.social.campaign.Results.Count n = results.of(it.id);
            if (n != null) {
                views += n.views;
                reactions += n.reactions;
                talk += n.talk;
            }
        }
        java.text.DateFormat time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
        String next = s.next > 0 ? " Next up: " + time.format(new java.util.Date(s.next))
                + (s.nextNetwork.isEmpty() ? "" : " on " + CampaignRunner.shown(s.nextNetwork)) + "." : "";
        return s.line() + ". " + views + " views, " + reactions + " reactions, " + talk
                + " comments or shares." + next + "\n[buttons: Show the posts | Post the next post now | Open the campaign]";
    }

    private static String network(String n) {
        return n == null || n.isEmpty() ? "the site" : Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private ChatBook.Section section(String id) {
        if (id == null || a.chats == null) {
            return null;
        }
        for (ChatBook.Section s : a.chats.sections()) {
            if (s.id.equals(id) && !s.archived) {
                return s;
            }
        }
        return null;
    }
}
