package ai.ibiko.design;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 2D illustrator cartoons: the look the designer is asked for, and a cartoon video's storyboard (a cast that stays the
 * same in every scene, and scenes each with a line read aloud). Pure Java.
 */
public final class Cartoon {
    private Cartoon() {
    }

    /** Most scenes in a cartoon video. */
    public static final int MOST_SCENES = 5;

    /** Whether a cartoon (2D, illustrated, animated) is asked for. */
    public static boolean asked(String what) {
        String t = what == null ? "" : what.toLowerCase(Locale.US);
        return t.matches("(?s).*\\b(cartoons?|cartoony|2d|2-d|two-d|comic|comics|toon|toons|animated|animation|anime|storybook"
                + "|children'?s book|kids'? book|flat illustration|vector illustration|illustrator|mascot|character design)\\b.*");
    }

    /** Whether it is a cartoon video that is asked for, not a still. */
    public static boolean video(String what) {
        String t = what == null ? "" : what.toLowerCase(Locale.US);
        boolean moving = t.matches("(?s).*\\b(videos?|clips?|animation|animated|reels?|short film|film|movie|episode)\\b.*");
        return moving && (asked(t) || t.matches("(?s).*\\b(illustrated|illustration)\\b.*"));
    }

    /** The look, added to the designer's brief. */
    public static final String STYLE = "Style: a 2D illustrator cartoon drawn in inline SVG: flat vector shapes, bold clean"
            + " dark outlines (3 to 6px, round joins), simple cel shading (one darker tone per colour), a bright friendly"
            + " palette of 5 to 7 colours, round expressive characters with big eyes and clear poses that fill the frame,"
            + " and a simple background with depth (sky or wall, ground, a few props). Everything drawn with SVG paths,"
            + " circles and ellipses: no photos, no emoji as art, and no words on the picture unless they were asked for.";

    /** The prompt that plans a cartoon video. */
    public static final String STORYBOARD = "You plan a short 2D cartoon video. Reply with plain lines only, no other text.\n"
            + "First line: CAST: how each character looks (what it is, colours, clothes, features), so every scene draws"
            + " them the same.\n"
            + "Then 3 to " + MOST_SCENES + " lines, in order: SCENE: what we see (the characters, their action and pose, the"
            + " setting, the colours) | one narration sentence read aloud, at most 18 words.\n"
            + "The scenes tell one small story with a beginning, a middle and an end.";

    /** A cartoon video's plan. */
    public static final class Story {
        public String cast = "";
        public final List<String> scenes = new ArrayList<String>();
        public final List<String> lines = new ArrayList<String>();
    }

    /** The plan in the brain's reply; when it gave none, one scene of what was asked. */
    public static Story story(String reply, String what) {
        Story s = new Story();
        for (String raw : (reply == null ? "" : reply).split("\n")) {
            String l = raw.replaceAll("[*_#`>]", "").replaceAll("^\\s*(\\d+[.)]|-)\\s*", "").trim();
            String low = l.toLowerCase(Locale.US);
            if (low.startsWith("cast:")) {
                s.cast = l.substring(5).trim();
            } else if (low.matches("^scene\\s*\\d*\\s*:.*") && s.scenes.size() < MOST_SCENES) {
                String body = l.substring(l.indexOf(':') + 1).trim();
                int bar = body.indexOf('|');
                String scene = (bar < 0 ? body : body.substring(0, bar)).trim();
                String said = bar < 0 ? "" : body.substring(bar + 1).trim().replaceAll("^[\"']|[\"']$", "");
                if (!scene.isEmpty()) {
                    s.scenes.add(scene);
                    s.lines.add(said.isEmpty() ? scene : said);
                }
            }
        }
        if (s.scenes.isEmpty()) {
            String w = what == null ? "" : what.trim();
            s.scenes.add(w);
            s.lines.add(w);
        }
        return s;
    }

    /** The designer's brief for one scene. */
    public static String scene(Story s, int i) {
        return "Design: one frame of a 2D cartoon video, scene " + (i + 1) + " of " + s.scenes.size() + ": " + s.scenes.get(i)
                + (s.cast.isEmpty() ? "" : "\nThe characters, drawn exactly the same in every scene: " + s.cast)
                + "\nNo words on the picture: the narration is added under it.\n" + STYLE;
    }
}
