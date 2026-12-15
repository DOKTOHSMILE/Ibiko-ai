package ai.ibiko;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import androidx.appcompat.app.AppCompatActivity;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import ai.ibiko.act.Actions;
import ai.ibiko.brain.BrainAnswer;
import ai.ibiko.brain.LearningJournal;
import ai.ibiko.brain.OfflineBrain;
import ai.ibiko.brain.Onboarding;
import ai.ibiko.brain.PendingAction;
import ai.ibiko.stage.StageMode;
import ai.ibiko.stage.StageListener;
import ai.ibiko.stage.StageView;
import ai.ibiko.net.Connectivity;
import ai.ibiko.net.KnowledgeStore;
import ai.ibiko.net.SyncWorker;
import ai.ibiko.turn.LocalTurn;
import ai.ibiko.turn.TurnLine;
import ai.ibiko.turn.TurnRoute;
import ai.ibiko.voice.AmbientPad;
import ai.ibiko.voice.ListenBridge;
import ai.ibiko.voice.ListenCallback;
import ai.ibiko.voice.TalkBridge;

/** Actions that leave the app (a post, a share, a copy): staged with their exact text, done only on a yes. Moved out of MainActivity. */
final class StagedActions {
    private final MainActivity a;

    StagedActions(MainActivity a) {
        this.a = a;
    }

    /**
     * Staged actions: something that leaves the app (a post, a share, a copy) is shown with its exact text and where
     * it goes, and happens only on a yes ("send it", "yes", Send it), or at once when the user turned auto-approve on.
     * A post is handed to the app, where the user presses send: Ibiko says so, never that it was posted.
     */
    boolean stagedAction(String text) {
        long now = System.currentTimeMillis();
        String lower = text.trim().toLowerCase(java.util.Locale.US);
        ai.ibiko.brain.ActionPlanner.Reply r = a.stager.reply(lower, now);
        if (r == ai.ibiko.brain.ActionPlanner.Reply.CONFIRMED) {
            doAction(a.takeStaged(), false);
            return true;
        }
        if (r == ai.ibiko.brain.ActionPlanner.Reply.CANCELLED) {
            a.takeStaged(); // the saved copy too, or the next start would arm it again
            closeStaged();
            a.play(LocalTurn.speakAs(a.stage.agent(), "Cancelled. Nothing was sent."), null);
            return true;
        }
        // a new post or share comes only from the brain's own code (§AC), never from the wording; this route only
        // answers the yes or no to one already shown
        return false;
    }

    /** The brain asked to share, post or copy (§AC): the action is shown first, and waits for the pilot's yes. */
    void stageAction(String what) {
        String[] pic = ai.ibiko.brain.PostText.picture(what);
        PendingAction p = a.stager.plan(pic[0], a.lastReply(), System.currentTimeMillis());
        if (p == null) {
            a.play(LocalTurn.speakAs(a.stage.agent(), "I couldn't tell what to share or where."), null);
            return;
        }
        // the code carries the post on one line: the copy written in the chat keeps its paragraphs
        String full = ai.ibiko.brain.PostText.paragraphs(p.content, a.recentSaid());
        if (!full.equals(p.content) || !pic[1].isEmpty()) {
            PendingAction q = new PendingAction(p.kind, full, p.app, p.createdAt, p.tags, p.target);
            q.picture = p.kind == PendingAction.Kind.COPY ? "" : pic[1];
            a.stager.offer(q);
            p = q;
        }
        if (a.prefs.getBoolean("actions_auto", false) || a.autoPost() && p.kind != PendingAction.Kind.COPY) {
            a.takeStaged();
            doAction(p, true); // the user chose auto-approve
            return;
        }
        showStaged(p);
        boolean direct = p.kind != PendingAction.Kind.COPY && ready(p);
        // said as the card says it: Ibiko presses Post when the account is signed in, the pilot does otherwise
        a.play(LocalTurn.speakAs(a.stage.agent(), ai.ibiko.brain.ActionPlanner.question(p, direct)), null);
    }

    void showStaged(final PendingAction p) {
        closeStaged();
        boolean direct = p.kind != PendingAction.Kind.COPY && ready(p);
        boolean api = p.kind == PendingAction.Kind.SHARE && api(p) != null;
        String where = p.kind == PendingAction.Kind.COPY ? "To: your clipboard"
                : api ? "To: " + (api(p) == ai.ibiko.social.Platform.FACEBOOK ? "your Facebook Page" : p.appName())
                + ", through its API (Ibiko posts it)"
                + (p.picture.isEmpty() ? "" : "\nWith a picture of " + p.picture + ", made when you press Send it")
                : direct ? "To: " + p.appName() + ", from your signed-in account (Ibiko presses Post)"
                + (p.picture.isEmpty() ? "" : "\nWith a picture of " + p.picture + ", made when you press Send it")
                + (p.tags.isEmpty() ? "" : "\nTagging: " + String.join(", ", p.tags))
                + (p.kind == PendingAction.Kind.COMMENT ? "\nUnder: " + p.target : "")
                : "To: " + p.appName() + " (it opens with this text; you press send there)";
        a.stagedCard = new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle(p.kind == PendingAction.Kind.COPY ? "Copy this?" : "Post on " + p.appName() + "?")
                .setMessage(p.content + "\n\n" + where)
                .setPositiveButton(p.kind == PendingAction.Kind.COPY ? "Copy" : "Send it", (d, w) -> {
                    PendingAction now = a.takeStaged();
                    if (now != null) {
                        doAction(now, false);
                    }
                })
                .setNegativeButton("Cancel", (d, w) -> a.takeStaged()) // dropped quietly: Cancel is not a message
                .show();
    }

    void closeStaged() {
        if (a.stagedCard != null && a.stagedCard.isShowing()) {
            a.stagedCard.dismiss();
        }
        a.stagedCard = null;
    }

    /** Carries out an approved (or auto-approved) action and logs it; says what really happened. */
    void doAction(PendingAction p, boolean auto) {
        closeStaged();
        if (p == null) {
            return;
        }
        if (p.kind == PendingAction.Kind.COMMENT) {
            a.comment(p, auto);
            return;
        }
        final ai.ibiko.social.Platform net = p.kind == PendingAction.Kind.SHARE ? ai.ibiko.social.SocialPoster.direct(p.app) : null;
        if (net != null && !firstTime(p)) {
            // the same post asked for again (or still on its way): never twice, never handed to the app as well
            a.play(LocalTurn.speakAs(a.stage.agent(), "This post was already sent to " + p.appName()
                    + " in the last day, so I didn't send it again. Check " + p.appName() + " for it."), null);
            return;
        }
        if (net != null && ready(p)) {
            // the pilot said yes: Ibiko posts it from their signed-in account, and says only what the network showed
            final String agent = a.stage.agent();
            a.note("Posting on " + net.shown + "\u2026");
            new Thread(() -> {
                try {
                    postNow(p, net, agent, auto);
                } catch (RuntimeException e) {
                    // Post may have been pressed before this: never handed off or retried, so it can't go twice
                    ai.ibiko.act.ActionLog.add(a.getFilesDir(), "share", p.appName(), auto ? "auto-approved" : "approved",
                            "unknown (" + e.getClass().getSimpleName() + ")", p.content);
                    a.handler.post(() -> a.play(LocalTurn.speakAs(agent, "Something went wrong while posting on " + net.shown
                            + ". Check your profile before trying again; I won't post it again, so nothing is doubled."), null));
                }
            }, "ibiko-post").start();
            return;
        }
        shareOrCopy(p, auto);
    }

    /** Posts it from the signed-in account, checks the profile and says what happened. Off the main thread. */
    private void postNow(final PendingAction p, final ai.ibiko.social.Platform net, final String agent, final boolean auto) {
        java.io.File image = null;
        String noPicture = "";
        if (!p.picture.isEmpty()) {
            a.handler.post(() -> a.note("Making the picture of " + p.picture + "\u2026"));
            String[] made = picture(p.picture);
            image = made[0] == null ? null : new java.io.File(made[0]);
            if (image == null) {
                // a post the pilot asked to carry a picture never goes out without one
                final String why = made[1];
                ai.ibiko.act.ActionLog.add(a.getFilesDir(), "share", p.appName(), auto ? "auto-approved" : "approved",
                        "failed (no picture)", p.content);
                forget(p);
                a.handler.post(() -> a.play(LocalTurn.speakAs(agent, "I couldn't make the picture (" + why
                        + "), so nothing was posted. Ask again once that's fixed, or ask me to post it without a picture."), null));
                return;
            }
        }
        if (api(p) != null) {
            // the Page's own API: posts to the Page, with its picture, and says where it went
            ai.ibiko.social.ApiPoster.Sent s = ai.ibiko.social.ApiPoster.post(a, net, p.content, image);
            ai.ibiko.act.ActionLog.add(a.getFilesDir(), "share", p.appName(), auto ? "auto-approved" : "approved",
                    s.ok ? "posted (API)" : "failed", p.content);
            if (!s.ok) {
                forget(p);
            }
            final String said = s.ok ? "Posted on your " + (net == ai.ibiko.social.Platform.FACEBOOK ? "Facebook Page" : net.shown)
                    + (image == null ? "" : " with the picture") + "." + (s.url == null || s.url.isEmpty() ? "" : "\n" + s.url)
                    : "It wasn't posted: " + s.why + ". To fix: " + ai.ibiko.social.campaign.Fix.hint(s.why);
            a.handler.post(() -> a.play(LocalTurn.speakAs(agent, said), null));
            return;
        }
        ai.ibiko.social.SocialPoster.Result r = ai.ibiko.social.SocialPoster.post(a, net, p.content, p.tags, null, image);
        String checked = null;
        if (r.posted) {
            a.ibiko1().readReply(p.content); // Ibiko v1 learns the language of what the pilot approved
            a.handler.post(() -> a.note("Checking that it's on your " + net.shown + " profile\u2026"));
            ai.ibiko.social.campaign.PostCheck.Seen seen = ai.ibiko.social.campaign.PostCheck.verify(a, net, p.content);
            checked = seen.yes() ? "Posted on " + net.shown + " and checked: it's on your profile."
                    + (seen.url == null ? "" : "\n" + seen.url)
                    : seen.no() ? "I pressed Post on " + net.shown + ", but the post isn't on your profile."
                            + " Check it there; I won't post it again, so nothing is doubled."
                    : r.said + " I couldn't check your profile to confirm it.";
        }
        final String said = checked;
        a.handler.post(() -> {
            if (r.posted) {
                a.play(LocalTurn.speakAs(agent, said), null);
                return;
            }
            if (r.said != null && r.said.contains("Pacing like a person")) {
                // only waiting its turn: handing it to the app as well could post it twice
                forget(p);
                a.play(LocalTurn.speakAs(agent, r.said + " Nothing was sent; ask again then."), null);
                return;
            }
            boolean handed = ai.ibiko.act.Actions.share(a, p); // couldn't do it here: the app, for the pilot to press Post
            ai.ibiko.act.ActionLog.add(a.getFilesDir(), "share", p.appName(), auto ? "auto-approved" : "approved",
                    handed ? "handed off" : "failed", p.content);
            if (!handed) {
                forget(p);
            }
            a.play(LocalTurn.speakAs(agent, r.said + (handed ? " I've opened " + p.appName() + " with it ready; press Post there."
                    : " Nothing was sent.")), null);
        });
    }

    private void shareOrCopy(PendingAction p, boolean auto) {
        boolean ok = p.kind == PendingAction.Kind.COPY ? ai.ibiko.act.Actions.copy(a, p.content) : ai.ibiko.act.Actions.share(a, p);
        ai.ibiko.act.ActionLog.add(a.getFilesDir(), p.kind.name().toLowerCase(java.util.Locale.US), p.appName(), auto ? "auto-approved" : "approved",
                ok ? (p.kind == PendingAction.Kind.COPY ? "done" : "handed off") : "failed", p.content);
        String said = !ok ? "I couldn't open " + p.appName() + ". Nothing was sent."
                : p.kind == PendingAction.Kind.COPY ? "Copied to your clipboard."
                : "Handed to " + p.appName() + " with your post. Press send there; I can't see whether it went out.";
        a.play(LocalTurn.speakAs(a.stage.agent(), said), null);
    }

    /** The network's API, when the post can go through it (a Facebook Page or X with keys saved); else null. */
    private ai.ibiko.social.Platform api(PendingAction p) {
        ai.ibiko.social.Platform n = ai.ibiko.social.SocialPoster.direct(p.app);
        return n != null && p.tags.isEmpty() && ai.ibiko.social.ApiPoster.ready(a, n) ? n : null;
    }

    /** Whether Ibiko can post it itself: through the API or from the signed-in account. */
    private boolean ready(PendingAction p) {
        ai.ibiko.social.Platform n = ai.ibiko.social.SocialPoster.direct(p.app);
        return n != null && (api(p) != null || ai.ibiko.social.SocialPoster.ready(a, n));
    }

    private android.content.SharedPreferences sent() {
        return a.getSharedPreferences("ibiko_sent_posts", android.content.Context.MODE_PRIVATE);
    }

    /** True the first time this post goes to this network in a day, and remembers it; false when it already went. */
    private synchronized boolean firstTime(PendingAction p) {
        String k = ai.ibiko.brain.PostText.key(p.app, p.content);
        long now = System.currentTimeMillis();
        if (now - sent().getLong(k, 0L) < ai.ibiko.brain.PostText.AGAIN_MS) {
            return false;
        }
        sent().edit().putLong(k, now).apply();
        return true;
    }

    /** It didn't go: it may be asked for again. */
    private void forget(PendingAction p) {
        sent().edit().remove(ai.ibiko.brain.PostText.key(p.app, p.content)).apply();
    }

    /** Makes the post's picture: {path, ""} or {null, why}. Off the main thread. */
    private String[] picture(String what) {
        java.util.List<ai.ibiko.llm.ImageMaker.Source> sources = ai.ibiko.llm.ImageMaker.sources(new ai.ibiko.llm.ProviderStore(a),
                a.getSharedPreferences("ibiko", android.content.Context.MODE_PRIVATE).getString("image_model", ""));
        if (sources.isEmpty()) {
            return new String[] {null, "no picture model is set up; add an image key in Settings"};
        }
        java.io.File dir = new java.io.File(a.getCacheDir(), "post-pictures");
        dir.mkdirs();
        ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, "A clear, high-quality social media image of " + what
                + ". Accurate details and colours. No text, no letters, no watermark.", dir, ai.ibiko.llm.ImageMaker.WEB);
        return r.file != null && r.file.isFile() ? new String[] {r.file.getPath(), ""}
                : new String[] {null, r.error == null || r.error.isEmpty() ? "the picture model gave nothing back" : r.error};
    }
}
