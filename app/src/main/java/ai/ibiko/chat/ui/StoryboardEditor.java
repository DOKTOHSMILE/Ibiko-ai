package ai.ibiko.chat.ui;

import android.app.Activity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.CampaignRunner;
import ai.ibiko.social.campaign.VideoPlan;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A video post's storyboard, scene by scene: the owner changes a scene's words, the narrator's line, the camera, its
 * length or its picture (one of the post's own photos), moves, copies or takes out scenes, or asks the brain to plan
 * it again. Each change is kept with the post, and the video is made again from it.
 */
final class StoryboardEditor {
    private StoryboardEditor() {
    }

    static void open(final Activity a, final Campaign c, final Campaign.Item it, final Runnable redraw) {
        final VideoPlan plan = VideoPlan.forPost(c.brief, it, Math.max(1, photos(it).size()), VideoPlan.formatFor(it.network));
        final List<String> labels = new ArrayList<String>();
        for (int i = 0; i < plan.scenes.size(); i++) {
            VideoPlan.Scene sc = plan.scenes.get(i);
            labels.add(sc.endCard ? "End card: “" + (plan.cta.isEmpty() ? "Get in touch" : plan.cta) + "”, your name and contacts"
                    : (i + 1) + ". " + sc.seconds + "s, " + sc.camera + (sc.picture.startsWith(VideoPlan.OWN) ? ", your photo" : "")
                    + (sc.text.isEmpty() ? "" : "\n“" + sc.text + "”") + (sc.voice.isEmpty() ? "" : "\nSays: " + sc.voice));
        }
        final int scenes = labels.size();
        labels.add("Ask the brain to plan it again");
        if (!it.story.isEmpty()) {
            labels.add("Go back to Ibiko's plan from the post");
        }
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("The video's scenes (" + plan.seconds() + " seconds)")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (which < scenes) {
                        scene(a, c, it, plan, which, redraw);
                    } else if (labels.get(which).startsWith("Ask the brain")) {
                        replan(a, c, it, redraw);
                    } else {
                        it.story = "";
                        PostActions.save(a, c, redraw);
                        open(a, c, it, redraw);
                    }
                })
                .setNegativeButton("Done", null)
                .show();
    }

    private static void scene(final Activity a, final Campaign c, final Campaign.Item it, final VideoPlan plan, final int i,
            final Runnable redraw) {
        final VideoPlan.Scene sc = plan.scenes.get(i);
        final List<String> labels = new ArrayList<String>();
        if (sc.endCard) {
            labels.add("Call to act on the card");
        } else {
            labels.add("Words on screen");
            labels.add("What the narrator says");
            labels.add("Camera move (" + sc.camera + ")");
            labels.add("Length (" + sc.seconds + " seconds)");
            if (!photos(it).isEmpty()) {
                labels.add("Use one of the post's photos");
            }
            if (i > 0) {
                labels.add("Move it earlier");
            }
            labels.add("Copy this scene");
            if (plan.editable() > 1) {
                labels.add("Take this scene out");
            }
        }
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle(sc.endCard ? "End card" : "Scene " + (i + 1))
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String l = labels.get(which);
                    if (l.startsWith("Call to act") || l.startsWith("Words on screen")) {
                        ask(a, l, sc.text, v -> keep(a, c, it, plan, () -> plan.set(i, "text", v, c.brief), redraw));
                    } else if (l.startsWith("What the narrator")) {
                        ask(a, l, sc.voice, v -> keep(a, c, it, plan, () -> plan.set(i, "voice", v, c.brief), redraw));
                    } else if (l.startsWith("Camera")) {
                        new androidx.appcompat.app.AlertDialog.Builder(a).setTitle("Camera move")
                                .setItems(VideoPlan.CAMERAS, (d2, w) -> keep(a, c, it, plan,
                                        () -> plan.set(i, "camera", VideoPlan.CAMERAS[w], c.brief), redraw)).show();
                    } else if (l.startsWith("Length")) {
                        final String[] secs = {"3", "4", "5", "6", "7", "8", "10"};
                        new androidx.appcompat.app.AlertDialog.Builder(a).setTitle("Seconds")
                                .setItems(secs, (d2, w) -> keep(a, c, it, plan, () -> plan.set(i, "seconds", secs[w], c.brief), redraw)).show();
                    } else if (l.startsWith("Use one")) {
                        final List<String> own = photos(it);
                        String[] names = new String[own.size()];
                        for (int k = 0; k < names.length; k++) {
                            names[k] = "Photo " + (k + 1) + ": " + new java.io.File(own.get(k)).getName();
                        }
                        new androidx.appcompat.app.AlertDialog.Builder(a).setTitle("The scene's picture")
                                .setItems(names, (d2, w) -> keep(a, c, it, plan,
                                        () -> plan.set(i, "picture", VideoPlan.OWN + own.get(w), c.brief), redraw)).show();
                    } else if (l.startsWith("Move")) {
                        keep(a, c, it, plan, () -> plan.earlier(i), redraw);
                    } else if (l.startsWith("Copy")) {
                        keep(a, c, it, plan, () -> plan.duplicate(i), redraw);
                    } else if (l.startsWith("Take")) {
                        keep(a, c, it, plan, () -> plan.remove(i), redraw);
                    }
                })
                .setNegativeButton("Back", (d, w) -> open(a, c, it, redraw))
                .show();
    }

    /** The post's own still photos, for a scene's picture. */
    private static List<String> photos(Campaign.Item it) {
        List<String> out = new ArrayList<String>();
        for (String p : it.photos) {
            String low = p.toLowerCase(Locale.ROOT);
            if (!low.endsWith(".mp4") && !low.endsWith(".webm") && !low.endsWith(".gif") && new java.io.File(p).isFile()) {
                out.add(p);
            }
        }
        return out;
    }

    /** The change made and kept with the post (written for its words as they are now); the scenes shown again. */
    private static void keep(Activity a, Campaign c, Campaign.Item it, VideoPlan plan, Runnable change, Runnable redraw) {
        change.run();
        plan.of = VideoPlan.fingerprint(it);
        it.story = plan.json();
        PostActions.save(a, c, redraw);
        open(a, c, it, redraw);
    }

    private static void ask(Activity a, String title, String now, java.util.function.Consumer<String> done) {
        final EditText box = new EditText(a);
        box.setText(now);
        box.setSelection(box.length());
        LinearLayout wrap = new LinearLayout(a);
        int p = Ui.dp(a, 20);
        wrap.setPadding(p, Ui.dp(a, 8), p, 0);
        wrap.addView(box, new LinearLayout.LayoutParams(-1, -2));
        new androidx.appcompat.app.AlertDialog.Builder(a).setTitle(title).setView(wrap)
                .setPositiveButton("Save", (d, w) -> done.accept(box.getText() == null ? "" : box.getText().toString()))
                .setNegativeButton("Cancel", null).show();
    }

    private static void replan(final Activity a, final Campaign c, final Campaign.Item it, final Runnable redraw) {
        Toast.makeText(a, "Asking the brain for a new storyboard…", Toast.LENGTH_SHORT).show();
        final android.content.Context app = a.getApplicationContext();
        ai.ibiko.Background.job(() -> {
            boolean ok = ai.ibiko.social.campaign.CampaignStudio.redirect(app, c, it);
            a.runOnUiThread(() -> {
                if (!ok) {
                    Toast.makeText(a, "No storyboard came back. Check the AI model in Campaigns, then try again.", Toast.LENGTH_LONG).show();
                    return;
                }
                Campaign fresh = CampaignRunner.store(a).get(c.id);
                if (fresh != null) {
                    c.items.clear();
                    c.items.addAll(fresh.items);
                }
                if (redraw != null) {
                    redraw.run();
                }
                open(a, c, it, redraw);
            });
        }, "ibiko-replan-video").start();
    }
}
