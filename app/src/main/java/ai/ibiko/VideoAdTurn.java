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
                int seconds = VideoPlan.seconds(what);
                Object[] format = VideoPlan.format(what);
                String ask = VideoPlan.ask(c.brief, what, seconds, format);
                String reply = a.model.remoteTask(VideoPlan.SYSTEM, ask, 2500);
                boolean local = reply == null;
                if (local) {
                    reply = a.model.task(VideoPlan.SYSTEM, ask, 1500, null);
                }
                VideoPlan plan = VideoPlan.of(reply, c.brief, seconds, format);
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
                    said = file == null ? "The video couldn't be rendered on this phone. Try again?"
                            : "Here it is: " + format[0] + ", " + plan.seconds() + " seconds, " + plan.scenes.size() + " scenes. Directed by "
                            + (local ? "the on-device brain" : "the API brain") + (plan.concept.isEmpty() ? "." : ": " + plan.concept)
                            + (made > 0 ? " Pictures by the picture model: " + made + "." : sources.isEmpty()
                            ? " For real pictures in each scene, add an OpenAI or Gemini key in AI providers." : "")
                            + (moving > 0 ? " Scenes animated by the AI video model: " + moving + "." : ai ? " The AI video model couldn't animate them ("
                            + why + "), so the camera moves them." : " Say \"animate it with AI video\" to have Sora or Veo animate each scene (they charge per clip).")
                            + (saved == null ? " Save your business profile in Campaigns and the end card carries your name and contacts, exactly." : "");
                }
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
}
