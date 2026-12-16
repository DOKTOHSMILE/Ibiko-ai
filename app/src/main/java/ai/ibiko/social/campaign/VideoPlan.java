package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * An advertising video as a storyboard of short scenes (5 seconds each by default), written by the running model as
 * its video director and checked against the brief: each scene's picture to make, the camera's move, the words on
 * screen, the line the voice reads and the way into the next scene. The last scene is always Ibiko's own end card
 * (the brand and its contacts, set exactly). The timeline maths (which scene a frame is in, the camera at that moment,
 * how far the words have come in) is here too, so the renderer only draws. Pure Java.
 */
public final class VideoPlan {
    /** The formats a video is made in: name, width, height. */
    public static final Object[][] FORMATS = {
            {"Vertical (TikTok, Reels, Shorts, WhatsApp Status)", 1080, 1920}, {"Landscape (YouTube)", 1920, 1080},
            {"Feed (Instagram, Facebook)", 1080, 1350}, {"Square", 1080, 1080},
    };
    public static final String[] CAMERAS = {"push-in", "pull-out", "pan-left", "pan-right", "rise", "drift"};
    public static final String[] TRANSITIONS = {"fade", "slide", "zoom", "cut"};
    public static final String[] MOTIONS = {"rise", "slide", "scale", "type"};
    /**
     * How a scene's words are laid out: "full" (the words over the picture), "steps" (up to 3 numbered steps coming in
     * one after another), "benefits" (up to 3 ticked lines) or "price" (the words with a price tag; the price only when
     * the brief gives it).
     */
    public static final String[] LAYOUTS = {"full", "steps", "benefits", "price"};
    /** The most lines a steps or benefits scene shows, and the most words in each. */
    static final int MOST_ITEMS = 3, ITEM_WORDS = 5;
    /** Scene lengths a plan may use, and the longest video. */
    static final int SHORTEST = 3, LONGEST = 10, MOST_SECONDS = 60, MOST_SCENES = 12;
    /** How long a transition into the next scene takes. */
    public static final float BLEND = 0.6f;
    /** How long the opening brand sting holds before the first scene clears through. */
    public static final float STING = 0.8f;

    /** One scene. */
    public static final class Scene {
        public int seconds = 5;
        public String picture = "", camera = "push-in", text = "", voice = "", transition = "fade", motion = "rise";
        /** Its layout ({@link #LAYOUTS}), the steps or benefits it lists, and the price its tag shows ("" for none). */
        public String layout = "full", price = "";
        /** For a designed scene (no photograph behind it): the backdrop the director chose ({@link #BACKDROPS}), or "". */
        public String backdrop = "";
        /** This scene's own design ({@link SceneDesign}) as the director wrote it, or "". */
        public String design = "";
        public final List<String> items = new ArrayList<String>();
        /** True for Ibiko's end card: the brand, the call to act and the contacts. */
        public boolean endCard;
    }

    public String title = "", concept = "", mood = "upbeat", style = "", cta = "";
    /** The director's music: a groove ({@link ClipMusic#GROOVES} or {@link ClipMusic#CALM_GROOVES}) and its beats a minute; "" and 0 to leave it to Ibiko. */
    public String groove = "";
    public int tempo;
    /** The director's colours: {background, main, accent} as #rrggbb, or empty. */
    public final List<String> colours = new ArrayList<String>();
    /** The director's own music and look, as it wrote them ({@link MusicScore}, {@link SceneDesign}); "" for none. */
    public String sound = "", design = "";
    /** The designed backdrops a scene may have. */
    public static final String[] BACKDROPS = {"rays", "bubbles", "bands", "rings", "dots"};
    /** The post's words this storyboard was written for ({@link #fingerprint}); "" when it is for no post. */
    public String of = "";
    /** True when the brain directed it (its scenes' pictures are made from their descriptions). */
    public boolean directed;
    /** A scene picture that is one of the post's own photos: "own:" and the photo's path. */
    public static final String OWN = "own:";
    public int width = 1080, height = 1920;
    public final List<Scene> scenes = new ArrayList<Scene>();

    /** How the model writes the music ({@link MusicScore}). */
    static final String SOUND_HOW = "{\"tempo\":\"beats a minute\",\"swing\":\"0 to 0.5\",\"chords\":[\"one chord name a bar,"
            + " e.g. Am7, Fmaj9, C/E\"],\"drums\":{\"any drum, e.g. kick, snare, clap, hat, open hat, shaker, rim, conga,"
            + " log drum, cowbell\":\"16 steps a bar: x loud, o soft, . rest\"},\"parts\":[{\"name\":\"bass, keys, lead...\","
            + "\"play\":\"root, fifth, chord or arp (from the bar's chord)\",\"octave\":2,\"pattern\":\"16 steps: x, o, - holds,"
            + " . rest\",\"notes\":\"or your own notes, one a sixteenth: E5 - G5 . (- holds, . rests)\",\"sound\":{\"wave\":"
            + "\"sine, triangle, square, saw, pluck, bell, organ, pad or noise\",\"attack\":0.01,\"decay\":0.3,\"sustain\":0,"
            + "\"release\":0.1,\"bright\":0.5,\"detune\":0,\"vibrato\":0,\"volume\":0.6}}]}";

    /** How the model designs a scene without a photograph behind it ({@link SceneDesign}). */
    static final String DESIGN_HOW = "{\"background\":[\"#rrggbb\",\"#rrggbb (a gradient)\"],\"angle\":135,\"shapes\":[{\"shape\":"
            + "\"circle, ring, rect, diamond, triangle, star, hexagon, line, arc, wave, blob, dots, stripes or sparkle\",\"x\":50,"
            + "\"y\":40,\"size\":\"percent of the frame\",\"color\":\"#rrggbb\",\"opacity\":0.3,\"filled\":true,\"rotation\":0,"
            + "\"motion\":\"drift, rise, fall, sway, spin, pulse, orbit, grow, twinkle or none\",\"speed\":1,\"count\":1}]}";

    /** What the model is told: a director's storyboard of short scenes, as JSON. */
    public static final String SYSTEM = "You are an advertising video director. Plan one short commercial for the business"
            + " below as a storyboard of scenes, each one shot the length given (5 seconds unless told otherwise). Decide the"
            + " story first: what is advertised, for whom, the feeling, what the viewer must remember and the one action to"
            + " take. Open with a hook, build desire with real benefits, end on the action. Keep the people, places and look"
            + " consistent from scene to scene (say so in each picture: the same couple, the same estate, the same light)."
            + " Never invent a price, discount, guarantee, location, title, certification, testimonial or contact: use only"
            + " what the brief says. Pictures have no words in them: Ibiko sets every word on screen. Do not plan the final"
            + " brand and contact card: Ibiko adds it. Reply with one JSON object only: {\"title\":\"...\",\"concept\":\"one"
            + " sentence\",\"mood\":\"upbeat or calm\",\"style\":\"the look all scenes share: lighting, colour grade, lens\","
            + "\"cta\":\"2 to 5 words\",\"colours\":[\"#rrggbb background\",\"#rrggbb main\",\"#rrggbb accent\"],"
            + "\"sound\":" + SOUND_HOW + ",\"design\":" + DESIGN_HOW + ","
            + "\"scenes\":[{\"seconds\":5,\"picture\":\"the photograph for this scene: subject, setting,"
            + " people, framing\",\"camera\":\"push-in, pull-out, pan-left, pan-right, rise or drift\",\"text\":\"at most 6 words"
            + " on screen, or empty\",\"design\":\"optional: this scene's own design, as above\",\"motion\":\"rise, slide, scale or type\",\"voice\":\"one sentence the narrator says, or"
            + " empty\",\"transition\":\"fade, slide, zoom or cut\",\"layout\":\"full, steps, benefits or price\",\"items\":[\"for"
            + " steps or benefits: 2 or 3 lines of at most 5 words\"],\"price\":\"for price: the price exactly as the brief gives"
            + " it, else empty\"}]} Use the layouts to vary the video: steps for how to order or use it, benefits for why it is"
            + " worth it, price only when the brief gives a price; most scenes stay full. Compose the music yourself and design"
            + " the look yourself for this business and its buyers: any tempo, chords, rhythms, melody and instrument"
            + " sounds, any colours, shapes and motion. Ibiko plays and draws exactly what you write; nothing is chosen"
            + " for you. Use a brand's own colours when the brief gives them.";


    /** How many times the director is asked before the storyboard it gave (or Ibiko's own) is used. */
    static final int TRIES = 3;

    /**
     * The storyboard from the model, asked again with what was missing (no storyboard, no music score, no design)
     * until it is whole: the closest it came when every try falls short; null when no storyboard came back at all.
     */
    public static VideoPlan direct(CampaignPlanner.Brain brain, String ask, Campaign.Brief b, int seconds, Object[] format) {
        VideoPlan best = null;
        String why = "";
        for (int round = 0; round < TRIES; round++) {
            String reply;
            try {
                reply = brain.ask(SYSTEM, why.isEmpty() ? ask : ask + "\nYOUR LAST STORYBOARD COULDN'T BE USED WHOLE: " + why
                        + " Write the whole storyboard again with that put right.", 4500);
            } catch (RuntimeException e) {
                reply = "";
            }
            VideoPlan p = of(reply, b, seconds, format);
            if (p == null) {
                why = "No storyboard JSON came back. Reply with the one JSON object only.";
                continue;
            }
            if (best == null || whole(p) > whole(best)) {
                best = p;
            }
            why = (p.sound.isEmpty() ? "It had no \"sound\" score you composed (tempo, chords, drums, parts). " : "")
                    + (p.design.isEmpty() ? "It had no \"design\" for the look (background, shapes, motion). " : "");
            if (why.isEmpty()) {
                return p;
            }
        }
        return best;
    }

    private static int whole(VideoPlan p) {
        return (p.sound.isEmpty() ? 0 : 1) + (p.design.isEmpty() ? 0 : 1);
    }

    /** The ask: the business, the pilot's words, the length and the format. */
    public static String ask(Campaign.Brief b, String said, int seconds, Object[] format) {
        int scenes = Math.max(1, Math.round(seconds / 5f) - 1); // the last 5 seconds are the end card
        return AdDirector.ask(b, said, format[0] + " (" + format[1] + " by " + format[2] + ")")
                + "\nLength: " + seconds + " seconds: plan " + scenes + (scenes == 1 ? " scene" : " scenes") + " of 5 seconds;"
                + " Ibiko adds a 5-second end card with the brand and contacts.";
    }

    /** The length asked for in seconds (5 to 60, in fives), 30 when none is named. */
    public static int seconds(String said) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)\\b(\\d{1,3})\\s*(?:-\\s*)?(s|sec|secs|second|seconds|min|mins|minute|minutes)\\b")
                .matcher(said == null ? "" : said);
        if (!m.find()) {
            return 30;
        }
        int n = Integer.parseInt(m.group(1)) * (m.group(2).toLowerCase(Locale.ROOT).startsWith("m") ? 60 : 1);
        return Math.max(10, Math.min(MOST_SECONDS, Math.round(n / 5f) * 5));
    }

    /** True when the ask wants the video in every format (vertical, landscape, feed and square). */
    public static boolean everySize(String said) {
        return said != null && said.matches("(?is).*\\b(every|all|each)\\s+(the\\s+)?(\\d+\\s+)?(sizes?|formats?|platforms?)\\b.*");
    }

    /** True when the ask is only for the last video in every size, not a new video ("save that in every size"). */
    public static boolean onlySizes(String said) {
        if (!everySize(said)) {
            return false;
        }
        String rest = said.toLowerCase(Locale.ROOT).replaceAll("(?s)\\b(every|all|each|the|sizes?|formats?|platforms?|it|that|this|last|"
                + "same|video|ad|advert|one|in|into|for|as|of|save|make|export|render|now|please|again|also|and|my|to|gallery|phone|\\d+)\\b", " ")
                .replaceAll("[^a-z]+", " ").trim();
        return rest.isEmpty();
    }

    /** The format asked for, vertical when none is named. */
    public static Object[] format(String said) {
        String s = said == null ? "" : said.toLowerCase(Locale.ROOT);
        if (s.matches("(?s).*\\b(youtube|landscape|horizontal|widescreen|16:9|tv)\\b.*") && !s.contains("shorts")) {
            return FORMATS[1];
        }
        if (s.matches("(?s).*\\b(feed|4:5|portrait post)\\b.*")) {
            return FORMATS[2];
        }
        if (s.matches("(?s).*\\b(square|1:1)\\b.*")) {
            return FORMATS[3];
        }
        return FORMATS[0];
    }

    /** The storyboard from the model's reply, checked against the brief; the end card added. Null when there is none. */
    public static VideoPlan of(String reply, Campaign.Brief b, int seconds, Object[] format) {
        VideoPlan p = new VideoPlan();
        p.width = (Integer) format[1];
        p.height = (Integer) format[2];
        Map<String, Object> m;
        try {
            String r = reply == null ? "" : reply.replaceAll("(?s)<think>.*?(</think>|$)", "");
            int a = r.indexOf('{'), z = r.lastIndexOf('}');
            m = a < 0 || z <= a ? null : MiniJson.obj(MiniJson.parse(r.substring(a, z + 1)));
        } catch (RuntimeException e) {
            m = null;
        }
        if (m == null) {
            return null;
        }
        p.title = clip(m.get("title"), 80);
        p.concept = clip(m.get("concept"), 200);
        p.mood = "calm".equalsIgnoreCase(clip(m.get("mood"), 10)) ? "calm" : "upbeat";
        p.style = clip(m.get("style"), 200);
        p.cta = AdDirector.honest(clip(m.get("cta"), 32), b);
        music(p, MiniJson.obj(m.get("music")));
        colours(p, m.get("colours"));
        p.sound = MusicScore.of(m.get("sound")) == null ? "" : MiniJson.write(MiniJson.obj(m.get("sound")));
        p.design = SceneDesign.of(m.get("design")) == null ? "" : MiniJson.write(MiniJson.obj(m.get("design")));
        int total = 0, room = Math.max(5, Math.min(MOST_SECONDS, seconds) - 5);
        Object list = m.get("scenes");
        if (list instanceof List) {
            for (Object o : (List<?>) list) {
                Map<String, Object> s = MiniJson.obj(o);
                Scene sc = new Scene();
                sc.seconds = Math.max(SHORTEST, Math.min(LONGEST, (int) MiniJson.num(s.get("seconds"), 5)));
                sc.picture = clip(s.get("picture"), 500);
                sc.camera = pick(clip(s.get("camera"), 20), CAMERAS, CAMERAS[p.scenes.size() % CAMERAS.length]);
                sc.text = AdDirector.honest(words(clip(s.get("text"), 60), 6), b);
                sc.motion = pick(clip(s.get("motion"), 10), MOTIONS, MOTIONS[p.scenes.size() % MOTIONS.length]);
                sc.voice = AdDirector.honest(clip(s.get("voice"), 200), b);
                sc.transition = pick(clip(s.get("transition"), 10), TRANSITIONS, "fade");
                sc.backdrop = pick(clip(s.get("backdrop"), 10).toLowerCase(java.util.Locale.ROOT), BACKDROPS, "");
                sc.design = SceneDesign.of(s.get("design")) == null ? "" : MiniJson.write(MiniJson.obj(s.get("design")));
                layout(sc, clip(s.get("layout"), 12), MiniJson.list(s.get("items")), clip(s.get("price"), 24), b);
                if (sc.picture.isEmpty() || total + sc.seconds > room || p.scenes.size() >= MOST_SCENES - 1) {
                    continue;
                }
                total += sc.seconds;
                p.scenes.add(sc);
            }
        }
        if (p.scenes.isEmpty()) {
            return null;
        }
        Scene end = new Scene();
        end.endCard = true;
        end.camera = "push-in";
        end.motion = "scale";
        end.text = p.cta;
        end.voice = b.business.isEmpty() ? "" : (p.cta.isEmpty() ? "Get in touch with " : p.cta + " with ") + b.business + " today.";
        p.scenes.add(end);
        p.directed = true;
        return p;
    }

    /** The format a campaign's video goes out in on a network: YouTube's landscape, else vertical. */
    public static Object[] formatFor(String network) {
        return "youtube".equals(network) ? FORMATS[1] : FORMATS[0];
    }

    /** How long a campaign post's video runs. */
    public static final int POST_SECONDS = 15;

    /** What the director is told about one campaign post's video. */
    public static String askFor(Campaign c, Campaign.Item it) {
        String words = it.text.replaceAll("\\s+", " ").trim();
        String said = "A video for this post. Headline: " + it.headline + ". Line: " + it.line + ". Theme: " + it.theme
                + ". The post: " + (words.length() > 500 ? words.substring(0, 500) : words)
                + (it.ask.isEmpty() ? "" : ". THE OWNER ASKED FOR (follow every detail; it overrides the rest): " + it.ask);
        return ask(c.brief, said, POST_SECONDS, formatFor(it.network));
    }

    /**
     * A storyboard Ibiko writes from the post itself when the brain wrote none: the headline over the first picture,
     * the line and the post's sentences over the next, each picture moved by its own camera, and the end card.
     */
    public static VideoPlan from(Campaign.Brief b, Campaign.Item it, int pictures, Object[] format) {
        VideoPlan p = new VideoPlan();
        p.width = (Integer) format[1];
        p.height = (Integer) format[2];
        p.title = it.headline;
        List<String> lines = sentences(it.text);
        String[] texts = onScreen(it);
        int scenes = Math.max(1, Math.min(MOST_SCENES - 1, Math.max(2, Math.min(pictures, 3))));
        java.util.Random r = new java.util.Random(it.seed ^ it.id.hashCode());
        for (int i = 0; i < scenes; i++) {
            Scene sc = new Scene();
            sc.picture = "picture " + (i + 1);
            sc.camera = CAMERAS[(i + r.nextInt(CAMERAS.length)) % CAMERAS.length];
            sc.motion = MOTIONS[i % MOTIONS.length];
            sc.transition = i == 0 ? "fade" : TRANSITIONS[r.nextInt(3)];
            sc.text = i < texts.length ? words(texts[i] == null ? "" : texts[i].trim(), 6) : "";
            sc.voice = i < lines.size() ? lines.get(i) : "";
            p.scenes.add(sc);
        }
        if (p.scenes.size() == 1 || p.scenes.get(0).voice.isEmpty()) {
            p.scenes.get(0).voice = it.headline == null ? "" : it.headline;
        }
        Scene end = new Scene();
        end.endCard = true;
        end.motion = "scale";
        p.cta = "Message us";
        end.text = p.cta;
        end.voice = b.business.isEmpty() ? "" : "Message " + b.business + " today.";
        p.scenes.add(end);
        p.of = fingerprint(it);
        return p;
    }

    /** The post's sentences a narrator reads (links, hashtags and mentions left out), at most three. */
    static List<String> sentences(String text) {
        List<String> lines = new ArrayList<String>();
        for (String s : (text == null ? "" : text).replaceAll("https?://\\S+|#\\w+|@\\w+", " ").split("(?<=[.!?])\\s+|\\n+")) {
            String t = s.replaceAll("\\s+", " ").trim();
            if (t.length() > 12 && lines.size() < 3) {
                lines.add(t.length() > 160 ? t.substring(0, 160).trim() + "\u2026" : t);
            }
        }
        return lines;
    }

    private static String[] onScreen(Campaign.Item it) {
        return new String[] {it.headline == null ? "" : it.headline, it.line == null || it.line.isEmpty() ? it.theme : it.line};
    }

    /** What a post says, in short: a storyboard written for other words is out of date. */
    public static String fingerprint(Campaign.Item it) {
        String words = (it.headline + "\n" + it.line + "\n" + it.text).replaceAll("\\s+", " ").trim();
        return Integer.toHexString(words.hashCode());
    }

    /**
     * The storyboard for a post's video as it is now: the one kept with it (rewritten in the post's new words when the
     * post was edited since, keeping the director's pictures, camera, style and pace), else one Ibiko writes from it.
     */
    public static VideoPlan forPost(Campaign.Brief b, Campaign.Item it, int pictures, Object[] format) {
        VideoPlan p = read(it.story);
        if (p == null) {
            return from(b, it, pictures, format);
        }
        String now = fingerprint(it);
        if (!now.equals(p.of)) {
            List<String> lines = sentences(it.text);
            String[] texts = onScreen(it);
            int k = 0;
            for (Scene sc : p.scenes) {
                if (sc.endCard) {
                    continue;
                }
                sc.text = k < texts.length ? words(texts[k].trim(), 6) : "";
                sc.voice = k < lines.size() ? lines.get(k) : "";
                k++;
            }
            if (!p.scenes.isEmpty() && !p.scenes.get(0).endCard && p.scenes.get(0).voice.isEmpty()) {
                p.scenes.get(0).voice = it.headline == null ? "" : it.headline;
            }
            p.title = it.headline == null ? p.title : it.headline;
            p.of = now;
        }
        return p;
    }

    // ---- editing, scene by scene -----------------------------------------------------------------------------------

    /** The scenes the owner can edit: all but the end card. */
    public int editable() {
        int n = 0;
        for (Scene sc : scenes) {
            n += sc.endCard ? 0 : 1;
        }
        return n;
    }

    /** Moves scene i one place earlier; false when it can't move (the first, or the end card). */
    public boolean earlier(int i) {
        if (i <= 0 || i >= scenes.size() || scenes.get(i).endCard) {
            return false;
        }
        scenes.add(i - 1, scenes.remove(i));
        return true;
    }

    /** Takes scene i out; false for the end card or the last scene left. */
    public boolean remove(int i) {
        if (i < 0 || i >= scenes.size() || scenes.get(i).endCard || editable() <= 1) {
            return false;
        }
        scenes.remove(i);
        return true;
    }

    /** A copy of scene i after it (its picture, camera and words), for the owner to change; false for the end card. */
    public boolean duplicate(int i) {
        if (i < 0 || i >= scenes.size() || scenes.get(i).endCard || editable() >= MOST_SCENES - 1) {
            return false;
        }
        Scene a = scenes.get(i), b = new Scene();
        b.seconds = a.seconds;
        b.picture = a.picture;
        b.camera = CAMERAS[(java.util.Arrays.asList(CAMERAS).indexOf(a.camera) + 1) % CAMERAS.length];
        b.text = "";
        b.voice = "";
        b.transition = a.transition;
        b.motion = a.motion;
        scenes.add(i + 1, b);
        return true;
    }

    /** Sets a scene's words on screen (at most six), narrator's line or camera, checked against the brief. */
    public void set(int i, String what, String value, Campaign.Brief b) {
        Scene sc = scenes.get(i);
        String v = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        if ("text".equals(what)) {
            sc.text = AdDirector.honest(words(v.length() > 60 ? v.substring(0, 60) : v, 6), b);
            if (sc.endCard) {
                cta = sc.text;
            }
        } else if ("voice".equals(what)) {
            sc.voice = AdDirector.honest(v.length() > 200 ? v.substring(0, 200) : v, b);
        } else if ("camera".equals(what)) {
            sc.camera = pick(v, CAMERAS, sc.camera);
        } else if ("seconds".equals(what)) {
            try {
                sc.seconds = Math.max(SHORTEST, Math.min(LONGEST, Integer.parseInt(v)));
            } catch (NumberFormatException ignored) {
                // left as it was
            }
        } else if ("picture".equals(what)) {
            sc.picture = v;
        }
    }

    /**
     * Sets a scene's layout, checked: steps and benefits keep 2 or 3 honest short lines (else the scene stays full), and
     * a price is kept only when the brief itself gives it (else the scene stays full).
     */
    static void layout(Scene sc, String layout, List<Object> items, String price, Campaign.Brief b) {
        sc.layout = pick(layout == null ? "" : layout.toLowerCase(Locale.ROOT), LAYOUTS, "full");
        sc.items.clear();
        sc.price = "";
        if ("steps".equals(sc.layout) || "benefits".equals(sc.layout)) {
            for (Object o : items == null ? new ArrayList<Object>() : items) {
                String line = AdDirector.honest(words(clip(o, 60), ITEM_WORDS), b);
                if (!line.isEmpty() && sc.items.size() < MOST_ITEMS) {
                    sc.items.add(line);
                }
            }
            if (sc.items.size() < 2) {
                sc.items.clear();
                sc.layout = "full";
            }
        } else if ("price".equals(sc.layout)) {
            sc.price = given(price, b);
            if (sc.price.isEmpty()) {
                sc.layout = "full";
            }
        }
    }

    /** The price as written when the brief gives that amount ("₦18,000" and a brief saying "18000 naira"); else "". */
    static String given(String price, Campaign.Brief b) {
        String digits = price == null ? "" : price.replaceAll("[^0-9]", "");
        if (digits.length() < 2 || b == null) {
            return "";
        }
        String brief = b.words().replaceAll("(?<=\\d)[,.](?=\\d{3})", "");
        if (!java.util.regex.Pattern.compile("(?<!\\d)" + digits + "(?!\\d)").matcher(brief).find()) {
            return "";
        }
        String t = price.trim();
        return t.matches("[0-9,.]+") ? "\u20A6" + t : t;
    }

    /** The director's music, kept when it names a groove Ibiko plays; a calm groove makes the video calm. */
    static void music(VideoPlan p, Map<String, Object> m) {
        String g = MiniJson.str(m.get("groove"), "").trim().toLowerCase(java.util.Locale.ROOT).replace("afrobeats", "afro")
                .replace("lofi", "lo-fi").replace("amapiano", "log drum");
        boolean calm = java.util.Arrays.asList(ClipMusic.CALM_GROOVES).contains(g);
        if (!calm && !java.util.Arrays.asList(ClipMusic.GROOVES).contains(g)) {
            return;
        }
        p.groove = g;
        p.mood = calm ? "calm" : "upbeat";
        int bpm = (int) MiniJson.num(m.get("tempo"), 0);
        if (bpm == 0) {
            try {
                bpm = Integer.parseInt(MiniJson.str(m.get("tempo"), "0").replaceAll("[^0-9].*$", ""));
            } catch (NumberFormatException e) {
                bpm = 0;
            }
        }
        p.tempo = bpm <= 0 ? 0 : Math.max(60, Math.min(132, bpm));
    }

    /** The director's three colours, kept only when all three are #rrggbb. */
    static void colours(VideoPlan p, Object list) {
        List<String> got = new ArrayList<String>();
        for (Object o : MiniJson.list(list)) {
            String c = String.valueOf(o).trim().toLowerCase(java.util.Locale.ROOT);
            if (c.matches("#[0-9a-f]{6}")) {
                got.add(c);
            }
        }
        p.colours.clear();
        if (got.size() >= 3) {
            p.colours.addAll(got.subList(0, 3));
        }
    }

    /** The storyboard as JSON, to keep with a post. */
    public String json() {
        Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
        m.put("title", title);
        m.put("concept", concept);
        m.put("mood", mood);
        m.put("style", style);
        m.put("cta", cta);
        if (!groove.isEmpty()) {
            Map<String, Object> mu = new java.util.LinkedHashMap<String, Object>();
            mu.put("groove", groove);
            mu.put("tempo", tempo);
            m.put("music", mu);
        }
        if (!colours.isEmpty()) {
            m.put("colours", new ArrayList<Object>(colours));
        }
        if (!sound.isEmpty()) {
            m.put("sound", MiniJson.parse(sound));
        }
        if (!design.isEmpty()) {
            m.put("design", MiniJson.parse(design));
        }
        m.put("of", of);
        m.put("directed", directed);
        m.put("width", width);
        m.put("height", height);
        List<Object> list = new ArrayList<Object>();
        for (Scene sc : scenes) {
            Map<String, Object> s = new java.util.LinkedHashMap<String, Object>();
            s.put("seconds", sc.seconds);
            s.put("picture", sc.picture);
            s.put("camera", sc.camera);
            s.put("text", sc.text);
            s.put("motion", sc.motion);
            s.put("voice", sc.voice);
            s.put("transition", sc.transition);
            s.put("end", sc.endCard);
            if (!sc.backdrop.isEmpty()) {
                s.put("backdrop", sc.backdrop);
            }
            if (!sc.design.isEmpty()) {
                s.put("design", MiniJson.parse(sc.design));
            }
            if (!"full".equals(sc.layout)) {
                s.put("layout", sc.layout);
                s.put("items", new ArrayList<Object>(sc.items));
                s.put("price", sc.price);
            }
            list.add(s);
        }
        m.put("scenes", list);
        return MiniJson.write(m);
    }

    /** A kept storyboard ({@link #json}); null when there is none. */
    public static VideoPlan read(String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            Map<String, Object> m = MiniJson.obj(MiniJson.parse(json));
            VideoPlan p = new VideoPlan();
            p.title = MiniJson.str(m.get("title"), "");
            p.concept = MiniJson.str(m.get("concept"), "");
            p.mood = MiniJson.str(m.get("mood"), "upbeat");
            p.style = MiniJson.str(m.get("style"), "");
            p.cta = MiniJson.str(m.get("cta"), "");
            String keptMood = p.mood;
            music(p, MiniJson.obj(m.get("music")));
            p.mood = keptMood;
            colours(p, m.get("colours"));
            p.sound = m.get("sound") == null ? "" : MiniJson.write(MiniJson.obj(m.get("sound")));
            p.design = m.get("design") == null ? "" : MiniJson.write(MiniJson.obj(m.get("design")));
            p.of = MiniJson.str(m.get("of"), "");
            p.directed = !m.containsKey("directed") || Boolean.TRUE.equals(m.get("directed"));
            p.width = (int) MiniJson.num(m.get("width"), 1080);
            p.height = (int) MiniJson.num(m.get("height"), 1920);
            for (Object o : MiniJson.list(m.get("scenes"))) {
                Map<String, Object> s = MiniJson.obj(o);
                Scene sc = new Scene();
                sc.seconds = Math.max(SHORTEST, Math.min(LONGEST, (int) MiniJson.num(s.get("seconds"), 5)));
                sc.picture = MiniJson.str(s.get("picture"), "");
                sc.camera = pick(MiniJson.str(s.get("camera"), ""), CAMERAS, "push-in");
                sc.text = MiniJson.str(s.get("text"), "");
                sc.backdrop = pick(MiniJson.str(s.get("backdrop"), ""), BACKDROPS, "");
                sc.design = s.get("design") == null ? "" : MiniJson.write(MiniJson.obj(s.get("design")));
                sc.motion = pick(MiniJson.str(s.get("motion"), ""), MOTIONS, "rise");
                sc.voice = MiniJson.str(s.get("voice"), "");
                sc.transition = pick(MiniJson.str(s.get("transition"), ""), TRANSITIONS, "fade");
                sc.endCard = Boolean.TRUE.equals(s.get("end"));
                sc.layout = pick(MiniJson.str(s.get("layout"), ""), LAYOUTS, "full");
                for (Object it : MiniJson.list(s.get("items"))) {
                    sc.items.add(MiniJson.str(it, ""));
                }
                sc.price = MiniJson.str(s.get("price"), "");
                p.scenes.add(sc);
            }
            return p.scenes.isEmpty() ? null : p;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String clip(Object v, int most) {
        String s = MiniJson.str(v, "").replaceAll("\\s+", " ").trim();
        return s.length() > most ? s.substring(0, most).trim() : s;
    }

    private static String words(String s, int most) {
        String[] w = s.split("\\s+");
        if (w.length <= most) {
            return s;
        }
        return String.join(" ", java.util.Arrays.copyOf(w, most));
    }

    private static String pick(String said, String[] allowed, String otherwise) {
        String s = said.toLowerCase(Locale.ROOT).trim();
        for (String a : allowed) {
            if (a.equals(s)) {
                return a;
            }
        }
        return otherwise;
    }

    // ---- the timeline ---------------------------------------------------------------------------------------------

    public int fps = 30;

    /** The whole video's length in seconds. */
    public int seconds() {
        int s = 0;
        for (Scene sc : scenes) {
            s += sc.seconds;
        }
        return s;
    }

    public int frames() {
        return seconds() * fps;
    }

    /** When each scene starts, in milliseconds. */
    public int[] starts() {
        int[] out = new int[scenes.size()];
        int at = 0;
        for (int i = 0; i < out.length; i++) {
            out[i] = at;
            at += scenes.get(i).seconds * 1000;
        }
        return out;
    }

    /** Where frame f is: {scene, seconds into it, how far into it (0..1), how far the next scene has come in (0..1)}. */
    public float[] at(int f) {
        float t = f / (float) fps;
        float start = 0;
        for (int i = 0; i < scenes.size(); i++) {
            float len = scenes.get(i).seconds;
            if (t < start + len || i == scenes.size() - 1) {
                float into = Math.max(0, t - start);
                boolean last = i == scenes.size() - 1;
                String tr = scenes.get(i).transition;
                float blend = last || "cut".equals(tr) ? 0 : Math.max(0, Math.min(1, (into - (len - BLEND)) / BLEND));
                return new float[] {i, into, Math.min(1, into / len), blend};
            }
            start += len;
        }
        return new float[] {0, 0, 0, 0};
    }

    /** Lengthens each scene its voice line won't fit in (whole seconds, with a breath after), never past the longest. */
    public void fit(int[] spokenMs) {
        for (int i = 0; i < scenes.size() && i < spokenMs.length; i++) {
            int need = (int) Math.ceil((spokenMs[i] + 500) / 1000.0);
            Scene sc = scenes.get(i);
            sc.seconds = Math.max(sc.seconds, Math.min(LONGEST, need));
        }
    }

    /** Each scene's length in milliseconds. */
    public int[] lengths() {
        int[] ms = new int[scenes.size()];
        for (int i = 0; i < ms.length; i++) {
            ms[i] = scenes.get(i).seconds * 1000;
        }
        return ms;
    }

    /** The camera at this point of a scene: {zoom, shift across (-1..1 of the slack), shift down (-1..1)}. */
    public static float[] camera(String move, float p) {
        float e = (float) (0.5 - 0.5 * Math.cos(Math.PI * Math.max(0, Math.min(1, p)))); // eased in and out
        switch (move) {
            case "pull-out":
                return new float[] {1.22f - 0.18f * e, 0, 0};
            case "pan-left":
                return new float[] {1.16f, 0.9f - 1.8f * e, 0};
            case "pan-right":
                return new float[] {1.16f, -0.9f + 1.8f * e, 0};
            case "rise":
                return new float[] {1.16f, 0, 0.9f - 1.8f * e};
            case "drift":
                return new float[] {1.08f + 0.06f * e, -0.4f + 0.8f * e, 0.3f - 0.6f * e};
            default: // push-in
                return new float[] {1.04f + 0.18f * e, 0, 0};
        }
    }

    /** How far the words have come in, {@code seconds} into the scene: 0 (not yet) to 1 (in place). */
    public static float textIn(float seconds) {
        float p = Math.max(0, Math.min(1, (seconds - 0.35f) / 0.7f));
        return (float) (1 - Math.pow(1 - p, 3)); // eased out
    }

    /** How many of the words' characters show, for the typing motion. */
    public static int typed(String text, float seconds) {
        return Math.max(0, Math.min(text.length(), Math.round((seconds - 0.3f) * 22)));
    }
}
