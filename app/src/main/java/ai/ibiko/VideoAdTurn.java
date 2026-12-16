package ai.ibiko;

import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.social.campaign.VideoPlan;
import ai.ibiko.social.campaign.VideoStudio;
import ai.ibiko.turn.LocalTurn;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * An advertising video asked for in the chat (§VA). The brain in use directs it as a storyboard of 5-second scenes
 * ({@link VideoPlan}), the picture model makes each scene's picture when one is set up, and Ibiko animates them,
 * sets the words, reads the lines, adds music and the brand's end card ({@link VideoStudio}). The business comes from
 * its saved profile, so the name and contacts are exact. Not the chat screen.
 */
final class VideoAdTurn {
    private final MainActivity a;

    /** The last video made in the chat, so "save that in every size" makes it again in each format. */
    private static final class Last {
        String plan;
        List<File> pictures, clips;
        VideoStudio.Card card;
        long at;
    }

    private static Last last;

    VideoAdTurn(MainActivity a) {
        this.a = a;
    }

    void make(final String agent, final String what) {
        final String token = a.chatPane == null ? null : a.chatPane.makingImage(what);
        final String job = "video:" + (token == null ? System.nanoTime() : token);
        ai.ibiko.main.KeepAlive.status(a, job, "Making an advert video", what, -1);
        final File dir = new File(a.chatSpace(), ai.ibiko.main.ChatSpace.IMAGES);
        a.hub.worker.execute(() -> {
            File file = null;
            String said;
            try {
                Campaign c = new Campaign();
                c.id = "advert";
                Brand saved = AdvertTurn.business(ai.ibiko.social.campaign.CampaignRunner.brands(a).all(), what);
                if (saved != null) {
                    saved.into(c.brief);
                    c.brief.offer = saved.about;
                }
                if (c.brief.offer.isEmpty()) {
                    c.brief.offer = what;
                }
                final Last before = last;
                if (VideoPlan.onlySizes(what) && before != null && System.currentTimeMillis() - before.at < 6 * 3600_000L) {
                    VideoPlan again = VideoPlan.read(before.plan);
                    int n = sizes(before, again, null, dir);
                    said = n == 0 ? "The sizes couldn't be made. Try again?"
                            : n + " sizes of the last video saved to your gallery (Movies/Ibiko): vertical, landscape, feed and square.";
                    throw new Done(said);
                }
                int seconds = VideoPlan.seconds(what);
                Object[] format = VideoPlan.format(what);
                String ask = VideoPlan.ask(c.brief, what, seconds, format);
                // the API model directs it, asked again for what it left out; the phone's model only when there's no API
                VideoPlan plan = VideoPlan.direct((sys, prompt, tokens) -> {
                    String r = a.model.remoteTask(sys, prompt, tokens);
                    return r == null ? "" : r;
                }, ask, c.brief, seconds, format);
                boolean local = plan == null;
                if (local) {
                    plan = VideoPlan.of(a.model.task(VideoPlan.SYSTEM, ask, 1500, null), c.brief, seconds, format);
                }
                if (plan == null) {
                    said = "No storyboard came back from the brain, so there's no video yet. Try again, or switch to an API model for a better director.";
                } else {
                    List<ai.ibiko.llm.ImageMaker.Source> sources = ai.ibiko.llm.ImageMaker.sources(
                            new ai.ibiko.llm.ProviderStore(a), a.prefs.getString("image_model", ""));
                    List<File> pictures = new ArrayList<File>();
                    int made = 0;
                    String look = (plan.style.isEmpty() ? "" : " " + plan.style + ".")
                            + " Photorealistic, cinematic, " + ((Integer) format[1] >= (Integer) format[2] ? "wide" : "tall") + " framing."
                            + " No text, no letters, no logos, no watermark.";
                    for (VideoPlan.Scene s : plan.scenes) {
                        File f = null;
                        if (!s.endCard && !sources.isEmpty()) {
                            ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, s.picture + "." + look, dir,
                                    ai.ibiko.llm.ImageMaker.WEB);
                            f = r.file;
                            made += f == null ? 0 : 1;
                        }
                        pictures.add(f);
                    }
                    // animated by an AI video model when the ask says so (they charge per clip)
                    boolean ai = what.matches("(?is).*\\b(ai video|ai-animated|animate[ds]?|sora|veo|video model)\\b.*");
                    StringBuilder why = new StringBuilder();
                    List<File> clips = ai ? VideoStudio.animate(a, plan, pictures, dir, "advert-" + System.currentTimeMillis(), why) : null;
                    int moving = 0;
                    for (File f : clips == null ? new ArrayList<File>() : clips) {
                        moving += f == null ? 0 : 1;
                    }
                    File voices = new File(a.getCacheDir(), "video-voice-" + System.nanoTime());
                    voices.mkdirs();
                    file = VideoStudio.make(a, plan, pictures, clips, VideoStudio.Card.of(a, c), voices,
                            new File(dir, "advert-" + System.currentTimeMillis() + ".mp4"), plan.mood, null, System.nanoTime());
                    File[] left = voices.listFiles();
                    for (File f : left == null ? new File[0] : left) {
                        f.delete();
                    }
                    voices.delete();
                    if (file != null) {
                        Last now = new Last();
                        now.plan = plan.json();
                        now.pictures = pictures;
                        now.clips = clips;
                        now.card = VideoStudio.Card.of(a, c);
                        now.at = System.currentTimeMillis();
                        last = now;
                    }
                    int sized = file != null && VideoPlan.everySize(what) ? sizes(last, VideoPlan.read(last.plan), file, dir) : 0;
                    said = file == null ? "The video couldn't be rendered on this phone. Try again?"
                            : "Here it is: " + format[0] + ", " + plan.seconds() + " seconds, " + plan.scenes.size() + " scenes. Directed by "
                            + (local ? "the on-device brain" : "the API brain") + (plan.concept.isEmpty() ? "." : ": " + plan.concept)
                            + (made > 0 ? " Pictures by the picture model: " + made + "." : sources.isEmpty()
                            ? " For real pictures in each scene, add an OpenAI or Gemini key in AI providers." : "")
                            + (moving > 0 ? " Scenes animated by the AI video model: " + moving + "." : ai ? " The AI video model couldn't animate them ("
                            + why + "), so the camera moves them." : " Say \"animate it with AI video\" to have Sora or Veo animate each scene (they charge per clip).")
                            + (saved == null ? " Save your business profile in Campaigns and the end card carries your name and contacts, exactly." : "")
                            + (sized > 0 ? " Saved in " + sized + " sizes to your gallery (Movies/Ibiko): vertical, landscape, feed and square."
                            : " Say \"save it in every size\" for vertical, landscape, feed and square copies.");
                }
            } catch (Done d) {
                said = d.getMessage();
            } catch (RuntimeException e) {
                said = "I couldn't make the video (" + e.getClass().getSimpleName() + "). Try again?";
            }
            final File done = file;
            final String words = said;
            a.handler.post(() -> {
                ai.ibiko.main.KeepAlive.done(a, job);
                if (a.isDestroyed()) {
                    if (done != null && a.chats != null) {
                        a.chats.add("assistant", "video", done.getAbsolutePath(), agent);
                    }
                    return;
                }
                String path = done == null ? null : done.getAbsolutePath();
                if (a.chatPane != null && token != null) {
                    a.chatPane.madeMedia(token, path, "video");
                }
                a.play(LocalTurn.speakAs(agent, words), null);
            });
        });
    }

    /** Ends the turn early with what to say. */
    private static final class Done extends RuntimeException {
        Done(String said) {
            super(said);
        }
    }

    /**
     * The video in every format from the same storyboard, pictures and clips, each saved to the gallery ({@code made}:
     * the one already rendered, saved as it is). How many were saved.
     */
    private int sizes(Last from, VideoPlan plan, File made, File dir) {
        if (from == null || plan == null) {
            return 0;
        }
        int saved = 0;
        long stamp = System.currentTimeMillis();
        for (Object[] f : VideoPlan.FORMATS) {
            VideoPlan p = VideoPlan.read(plan.json());
            p.width = (Integer) f[1];
            p.height = (Integer) f[2];
            File out = made != null && made.isFile() && p.width == plan.width && p.height == plan.height ? made : null;
            if (out == null) {
                File voices = new File(a.getCacheDir(), "video-voice-" + System.nanoTime());
                voices.mkdirs();
                out = VideoStudio.make(a, p, from.pictures, from.clips, from.card, voices,
                        new File(dir, "advert-" + stamp + "-" + f[1] + "x" + f[2] + ".mp4"), p.mood, null, stamp);
                File[] left = voices.listFiles();
                for (File x : left == null ? new File[0] : left) {
                    x.delete();
                }
                voices.delete();
            }
            if (out != null && ai.ibiko.chat.ui.PostShareActivity.videoToGallery(a, out)) {
                saved++;
            }
        }
        return saved;
    }
}
