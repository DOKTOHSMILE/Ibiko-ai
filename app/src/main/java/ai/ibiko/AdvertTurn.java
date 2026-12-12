package ai.ibiko;

import ai.ibiko.social.campaign.AdDirector;
import ai.ibiko.social.campaign.AdPoster;
import ai.ibiko.social.campaign.Brand;
import ai.ibiko.social.campaign.Campaign;
import ai.ibiko.turn.LocalTurn;

/**
 * An advertising poster or banner asked for in the chat (§AD). The brain in use directs it ({@link AdDirector}: concept,
 * style, colours, headline, benefits, call to act, photos), the picture model makes the photos when one is set up,
 * and Ibiko sets every word and draws it ({@link AdPoster}). The business comes from its saved profile, so the name
 * and contacts are exact. Not the chat screen.
 */
final class AdvertTurn {
    private final MainActivity a;

    AdvertTurn(MainActivity a) {
        this.a = a;
    }

    /** The saved business the ask names, else the only one saved; null when none fits. */
    static Brand business(java.util.List<Brand> all, String said) {
        String s = said == null ? "" : said.toLowerCase(java.util.Locale.ROOT);
        for (Brand b : all) {
            if (!b.name.isEmpty() && s.contains(b.name.toLowerCase(java.util.Locale.ROOT))) {
                return b;
            }
        }
        return all.size() == 1 ? all.get(0) : null;
    }

    void make(final String agent, final String what) {
        final String token = a.chatPane == null ? null : a.chatPane.makingImage(what);
        final String job = "advert:" + (token == null ? System.nanoTime() : token);
        ai.ibiko.main.KeepAlive.status(a, job, "Designing an advert", what, -1);
        final java.io.File out = new java.io.File(a.chatSpace(), ai.ibiko.main.ChatSpace.IMAGES);
        a.hub.worker.execute(() -> {
            java.io.File file = null;
            String said;
            try {
                Campaign c = new Campaign();
                c.id = "advert";
                Brand saved = business(ai.ibiko.social.campaign.CampaignRunner.brands(a).all(), what);
                if (saved != null) {
                    saved.into(c.brief);
                    c.brief.offer = saved.about;
                }
                if (c.brief.offer.isEmpty()) {
                    c.brief.offer = what;
                }
                Object[] size = AdDirector.size(what);
                int w = (Integer) size[1], h = (Integer) size[2];
                String ask = AdDirector.ask(c.brief, what, size[0] + " (" + w + " by " + h + ")");
                String reply = a.model.remoteTask(AdDirector.SYSTEM, ask, 1500);
                boolean local = reply == null;
                if (local) {
                    reply = a.model.task(AdDirector.SYSTEM, ask, 900, null);
                }
                AdDirector.Plan plan = AdDirector.plan(reply, c.brief);
                Campaign.Item it = new Campaign.Item();
                it.seed = System.nanoTime();
                AdPoster.Art art = new AdPoster.Art();
                java.io.File logo = ai.ibiko.social.campaign.CampaignArt.logo(a, c);
                if (logo != null) {
                    art.logo = address(logo).replace("image/jpeg", "image/png");
                }
                if (plan != null) {
                    it.headline = plan.headline;
                    it.line = plan.line;
                    it.theme = plan.kicker;
                    AdDirector.direct(plan, art);
                } else {
                    it.headline = ai.ibiko.social.campaign.CampaignRunner.firstWords(what, 5);
                }
                // the photos: the main one and a tile for each benefit the plan shows, when a picture model is set up
                java.util.List<ai.ibiko.llm.ImageMaker.Source> sources = ai.ibiko.llm.ImageMaker.sources(
                        new ai.ibiko.llm.ProviderStore(a), a.prefs.getString("image_model", ""));
                int photos = 0;
                if (plan != null && !sources.isEmpty()) {
                    String no = " Photorealistic, natural light, professional colour grading. No text, no letters, no logos, no watermark.";
                    if (!plan.photo.isEmpty()) {
                        ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, plan.photo + no, out, ai.ibiko.llm.ImageMaker.WEB);
                        if (r.file != null) {
                            art.hero = address(r.file);
                            photos++;
                        }
                    }
                    for (String[] t : plan.tiles) {
                        ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, t[1] + no, out, ai.ibiko.llm.ImageMaker.WEB);
                        if (r.file != null) {
                            art.tiles.add(new String[] {address(r.file), t[0]});
                            photos++;
                        }
                    }
                }
                String page = AdPoster.make(c, it, art, w, h);
                file = ai.ibiko.social.campaign.CampaignImage.render(a, page, new java.io.File(out, "advert-" + System.currentTimeMillis() + ".jpg"), w, h);
                said = file == null ? "The advert couldn't be drawn. Try again?"
                        : "Here it is: " + size[0] + ", " + w + " by " + h + ". Directed by " + (local ? "the on-device brain" : "the API brain")
                        + (plan == null ? " (no plan came back, so Ibiko chose the design)" : ": " + plan.concept)
                        + (photos > 0 ? " Photos by the picture model: " + photos + "." : sources.isEmpty()
                        ? " For real photos in it, add an OpenAI or Gemini key in AI providers." : "")
                        + (saved == null ? " Save your business profile in Campaigns and the name and contacts go on it, exactly." : "");
            } catch (RuntimeException e) {
                said = "I couldn't make the advert (" + e.getClass().getSimpleName() + "). Try again?";
            }
            final java.io.File made = file;
            final String words = said;
            a.handler.post(() -> {
                ai.ibiko.main.KeepAlive.done(a, job);
                if (a.isDestroyed()) {
                    if (made != null && a.chats != null) {
                        a.chats.add("assistant", "image", made.getAbsolutePath(), agent);
                    }
                    return;
                }
                String path = made == null ? null : made.getAbsolutePath();
                if (a.chatPane != null && token != null) {
                    a.chatPane.madeMedia(token, path, "image");
                } else if (a.chatPane != null && path != null) {
                    a.chatPane.image(path);
                }
                a.play(LocalTurn.speakAs(agent, words), null);
            });
        });
    }

    private static String address(java.io.File f) {
        try {
            return "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(java.nio.file.Files.readAllBytes(f.toPath()));
        } catch (java.io.IOException | OutOfMemoryError e) {
            return "";
        }
    }
}
