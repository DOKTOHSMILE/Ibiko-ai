package ai.ibiko;

import ai.ibiko.turn.LocalTurn;

/**
 * Makes a picture in the background (§IM) and pastes it into the chat when it is ready. The chat carries on
 * meanwhile: a card with a turning ring stands where the picture will go. Designs (icons, logos, diagrams) are drawn
 * in the app by the brain in use (design/SvgDraw); a photo-like picture goes to an image model, and when none is set
 * up or it fails, the brain draws it instead. Not the chat screen.
 */
final class ImageTurn {
    private final MainActivity a;

    ImageTurn(MainActivity a) {
        this.a = a;
    }

    void make(final String agent, final String what) {
        final String token = a.chatPane == null ? null : a.chatPane.makingImage(what);
        final String job = "image:" + (token == null ? System.nanoTime() : token);
        // carries on with the screen off or another app open, in the one "working" notification
        ai.ibiko.main.KeepAlive.status(a, job, "Making a picture", what, -1);
        final java.io.File out = new java.io.File(a.chatSpace(), ai.ibiko.main.ChatSpace.IMAGES); // deleted with its chat
        final java.util.List<ai.ibiko.llm.ImageMaker.Source> sources = ai.ibiko.llm.ImageMaker.sources(
                new ai.ibiko.llm.ProviderStore(a), a.prefs.getString("image_model", ""));
        // drawn from HTML unless a photograph-like picture (or a cartoon) is asked for and an image model can make it
        final boolean cartoon = ai.ibiko.design.Cartoon.asked(what);
        final boolean film = ai.ibiko.design.Cartoon.video(what);
        final boolean design = !(ai.ibiko.design.HtmlDraw.wantsPhoto(what) || cartoon) || sources.isEmpty();
        if (film) {
            ai.ibiko.main.KeepAlive.status(a, job, "Making a cartoon video", what, -1);
        }
        a.hub.worker.execute(() -> {
            Made made;
            try {
                made = film ? film(what, out) : draw(what, sources, design, out);
            } catch (RuntimeException e) {
                made = new Made(); // said, never left hanging: the "done" notice and the reply still come
                made.error = "I couldn't make it (" + e.getClass().getSimpleName() + "). Try again?";
            }
            final Made m = made;
            a.handler.post(() -> {
                ai.ibiko.main.KeepAlive.done(a, job);
                if (a.isDestroyed()) {
                    // the screen went: the picture is still kept in the chat it was asked in
                    if (m.file != null && a.chats != null) {
                        a.chats.add("assistant", film ? "video" : "image", m.file.getAbsolutePath(), agent);
                    }
                    return;
                }
                String path = m.file == null ? null : m.file.getAbsolutePath();
                String kind = film ? "video" : "image";
                if (a.chatPane != null && token != null) {
                    a.chatPane.madeMedia(token, path, kind);
                } else if (a.chatPane != null && path != null) {
                    if (film) {
                        a.chatPane.video(path);
                    } else {
                        a.chatPane.image(path);
                    }
                }
                a.play(LocalTurn.speakAs(agent, m.file != null ? "Here it is, made by " + m.by + "." : m.error), null);
            });
        });
    }

    /** What came of it: the picture, who made it, or why not. */
    static final class Made {
        java.io.File file;
        String by, error;
    }

    /**
     * The brain's whole part: it imagines the picture (subject, composition, colours, light, style) in a short
     * paragraph. The generator then makes exactly that: an image model, or Ibiko's design board.
     */
    static final String IMAGINE = "You imagine pictures for an image generator. Describe the one picture asked for in a single"
            + " paragraph of at most 90 words: the subject, its pose or shape, the composition and framing, the colours, the"
            + " light, the style (photo, flat icon, illustration, 3D render, line art) and the background. Concrete and"
            + " visual, no story, no preamble, no quotes, no lists.";

    /** What the brain imagined, or the ask itself when no brain answered. */
    String imagine(String what) {
        String said = a.model.remoteTask(IMAGINE, what, 300);
        if (said == null) {
            said = a.model.task(IMAGINE, what, 220, null);
        }
        return imagined(what, said);
    }

    /** The brain's picture when it is a usable description; otherwise the pilot's own words. */
    static String imagined(String what, String said) {
        String t = said == null ? "" : said.replaceAll("(?s)```.*?```", "").replaceAll("[*_#>`]", "").trim();
        if (t.length() < 20 || t.length() > 1200 || t.contains("<svg")) {
            return what;
        }
        return t;
    }

    private Made draw(String what, java.util.List<ai.ibiko.llm.ImageMaker.Source> sources, boolean design, java.io.File out) {
        Made m = new Made();
        String seen = imagine(what); // the brain only imagines; the generator below makes the picture
        if (!design && ai.ibiko.design.Cartoon.asked(what)) {
            seen = "2D cartoon illustration, flat vector colours, bold clean outlines, cel shading: " + seen;
        }
        if (!design) {
            // a photo-like picture: an image model on the pilot's own providers makes it best
            ai.ibiko.llm.ImageMaker.Result r = ai.ibiko.llm.ImageMaker.make(sources, seen, out, ai.ibiko.llm.ImageMaker.WEB);
            m.file = r.file;
            m.by = r.made;
            m.error = r.error;
        }
        if (m.file != null) {
            return m;
        }
        // a design, or no image model: the brain designs it as a web page and the phone's browser engine draws it
        int[] size = ai.ibiko.design.HtmlDraw.shape(what);
        String sys = ai.ibiko.design.HtmlDraw.system(size[0], size[1]);
        String ask = ai.ibiko.design.HtmlDraw.brief(what, seen);
        String reply = a.model.remoteTask(sys, ask, 6000);
        boolean local = reply == null;
        if (local) {
            reply = a.model.task(sys, ask, 3000, null);
        }
        String page = ai.ibiko.social.campaign.CampaignImage.page(reply);
        if (!page.isEmpty()) {
            java.io.File file = new java.io.File(out, "design-" + System.currentTimeMillis() + ".jpg");
            m.file = ai.ibiko.social.campaign.CampaignImage.render(a, page, file, size[0], size[1]);
        }
        if (m.file != null) {
            m.by = "Ibiko's design studio (designed by " + (local ? "the on-device brain" : "the API brain") + ")"
                    + (sources.isEmpty() && !ai.ibiko.design.SvgDraw.designish(what)
                    ? ". It's drawn as an illustration; for photo-real pictures, add an OpenAI or Gemini key in AI providers" : "");
            m.error = null;
            return m;
        }
        // the page didn't draw: the simpler SVG board, as before
        String svgAsk = ai.ibiko.design.SvgDraw.brief(what) + (seen.equals(what) ? "" : "\nAs imagined: " + seen);
        String svg = a.model.remoteTask(ai.ibiko.design.SvgDraw.SYSTEM, svgAsk, 3000);
        if (svg == null) {
            svg = a.model.task(ai.ibiko.design.SvgDraw.SYSTEM, svgAsk, 1800, null);
        }
        m.file = ai.ibiko.design.SvgDraw.save(svg, out, 1024);
        if (m.file != null) {
            m.by = "Ibiko's design board";
        } else if (m.error == null) {
            m.error = "I couldn't draw that picture: the brain didn't return a design I can draw. Try again or describe it"
                    + " more simply.";
        }
        return m;
    }

    /**
     * A cartoon video: the brain plans a few scenes with a cast that stays the same, each scene is drawn as a 2D
     * cartoon (9:16), and the scenes play in turn, gently zooming and fading, each with its line read aloud over music.
     */
    private Made film(String what, java.io.File out) {
        Made m = new Made();
        String plan = a.model.remoteTask(ai.ibiko.design.Cartoon.STORYBOARD, what, 1200);
        boolean local = plan == null;
        if (local) {
            plan = a.model.task(ai.ibiko.design.Cartoon.STORYBOARD, what, 600, null);
        }
        ai.ibiko.design.Cartoon.Story story = ai.ibiko.design.Cartoon.story(plan, what);
        String sys = ai.ibiko.design.HtmlDraw.system(1080, 1920);
        long stamp = System.currentTimeMillis();
        java.io.File dir = new java.io.File(out, "cartoon-" + stamp);
        java.util.List<java.io.File> frames = new java.util.ArrayList<>();
        java.util.List<String> lines = new java.util.ArrayList<>();
        int fellBack = 0;
        for (int i = 0; i < story.scenes.size(); i++) {
            String ask = ai.ibiko.design.Cartoon.scene(story, i);
            String reply = local ? null : a.model.remoteTask(sys, ask, 6000);
            if (reply == null) {
                fellBack += local ? 0 : 1;
                reply = a.model.task(sys, ask, 3000, null);
            }
            String page = ai.ibiko.social.campaign.CampaignImage.page(reply);
            java.io.File f = page.isEmpty() ? null
                    : ai.ibiko.social.campaign.CampaignImage.render(a, page, new java.io.File(dir, "scene" + i + ".jpg"), 1080, 1920);
            if (f != null) {
                frames.add(f);
                lines.add(story.lines.get(i));
            }
        }
        if (frames.isEmpty()) {
            m.error = "I couldn't draw the cartoon's scenes: the brain didn't return pictures I can draw. Try again or"
                    + " describe it more simply.";
            return m;
        }
        java.io.File clip = new java.io.File(out, "cartoon-" + stamp + ".mp4");
        String mood = what.toLowerCase(java.util.Locale.US).matches("(?s).*\\b(calm|gentle|soft|bedtime|sad|quiet)\\b.*")
                ? ai.ibiko.social.campaign.ClipMusic.CALM : ai.ibiko.social.campaign.ClipMusic.UPBEAT;
        m.file = ai.ibiko.social.campaign.ClipVoice.told(a, frames, lines, mood, null, stamp, new java.io.File(dir, "voice"), clip);
        if (m.file == null) {
            m.file = ai.ibiko.social.campaign.ClipVoice.shown(frames, lines, mood, stamp, clip);
        }
        if (m.file != null) {
            m.by = "Ibiko's design studio: " + frames.size() + " cartoon scene" + (frames.size() == 1 ? "" : "s")
                    + " drawn by " + (local || fellBack == story.scenes.size() ? "the on-device brain"
                            : fellBack > 0 ? "the API brain and the on-device brain" : "the API brain") + ", narrated, with music";
        } else {
            m.error = "I drew the cartoon's scenes but this phone couldn't make them into a video.";
        }
        return m;
    }
}
