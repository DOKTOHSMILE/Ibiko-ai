package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A designed scene as the model imagines it, for the renderer to draw: Ibiko has no backdrops of its own here. The
 * model writes
 * <pre>
 * {"background":["#0b132b","#1c2541","#3a506b"],"angle":135,
 *  "shapes":[{"shape":"ring","x":50,"y":38,"size":60,"color":"#5bc0be","opacity":0.3,"motion":"pulse","count":4},
 *            {"shape":"star","x":80,"y":12,"size":6,"color":"#ffd166","opacity":0.8,"motion":"spin","count":1}]}
 * </pre>
 * Places and sizes are percentages of the frame. Shapes: circle, ring, rect, square, diamond, triangle, star, hexagon,
 * line, arc, wave, blob, dots, stripes, sparkle. Motions: drift, rise, fall, sway, spin, pulse, orbit, grow, twinkle,
 * none. "count" scatters copies around the place given (the same each time). Pure Java.
 */
public final class SceneDesign {
    public final List<String> background = new ArrayList<String>();
    public float angle = 135;
    public final List<Shape> shapes = new ArrayList<Shape>();

    /** One shape, or a scatter of copies. */
    public static final class Shape {
        public String shape = "circle", color = "#ffffff", motion = "none";
        public float x = 50, y = 50, size = 10, opacity = 0.3f, speed = 1, rotation;
        public int count = 1;
        public boolean filled = true;
    }

    /** The design from the model's object; null when it has neither a background nor a shape. */
    public static SceneDesign of(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        SceneDesign d = new SceneDesign();
        Object bg = m.get("background");
        List<String> colours = bg instanceof List ? MiniJson.strings(bg) : new ArrayList<String>(java.util.Collections.singletonList(MiniJson.str(bg, "")));
        for (String c : colours) {
            String t = hex(c);
            if (t != null && d.background.size() < 4) {
                d.background.add(t);
            }
        }
        d.angle = (float) num(m.get("angle"), 135);
        for (Object so : MiniJson.list(m.get("shapes"))) {
            Map<String, Object> sm = MiniJson.obj(so);
            Shape s = new Shape();
            s.shape = MiniJson.str(sm.get("shape"), MiniJson.str(sm.get("type"), "circle")).trim().toLowerCase(Locale.ROOT);
            String c = hex(MiniJson.str(sm.get("color"), MiniJson.str(sm.get("colour"), "")));
            s.color = c == null ? "#ffffff" : c;
            s.motion = MiniJson.str(sm.get("motion"), "none").trim().toLowerCase(Locale.ROOT);
            s.x = (float) clamp(num(sm.get("x"), 50), -20, 120);
            s.y = (float) clamp(num(sm.get("y"), 50), -20, 120);
            s.size = (float) clamp(num(sm.get("size"), 10), 0.5, 200);
            s.opacity = (float) clamp(num(sm.get("opacity"), 0.3), 0, 1);
            s.speed = (float) clamp(num(sm.get("speed"), 1), 0, 5);
            s.rotation = (float) num(sm.get("rotation"), 0);
            s.count = (int) clamp(num(sm.get("count"), 1), 1, 40);
            s.filled = !Boolean.FALSE.equals(sm.get("filled"));
            if (d.shapes.size() < 24) {
                d.shapes.add(s);
            }
        }
        return d.background.isEmpty() && d.shapes.isEmpty() ? null : d;
    }

    /** The background as CSS: one colour, or a gradient at the model's angle; "" when it gave none. */
    public String css() {
        if (background.isEmpty()) {
            return "";
        }
        if (background.size() == 1) {
            return background.get(0);
        }
        return "linear-gradient(" + Math.round(angle) + "deg," + String.join(",", background) + ")";
    }

    /** The shapes as one SVG layer for a {@code w} by {@code h} picture (a still: each where it starts); "" for none. */
    public String svg(int w, int h) {
        if (shapes.isEmpty()) {
            return "";
        }
        StringBuilder b = new StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' width='").append(w).append("' height='").append(h)
                .append("' style='position:absolute;left:0;top:0;pointer-events:none'>");
        float unit = Math.min(w, h) / 100f;
        for (Shape s : shapes) {
            for (int i = 0; i < s.count; i++) {
                float[] at = at(s, i, 0.35f);
                float x = at[0] * w / 100f, y = at[1] * h / 100f, r = s.size * unit * at[2] / 2f;
                boolean line = s.shape.matches("ring|line|arc|wave") || !s.filled;
                String paint = line ? "fill='none' stroke='" + s.color + "' stroke-width='" + f(Math.max(2, r * 0.08f)) + "'"
                        : "fill='" + s.color + "'";
                b.append("<g transform='rotate(").append(f(at[3])).append(' ').append(f(x)).append(' ').append(f(y))
                        .append(")' opacity='").append(f(s.opacity * at[4])).append("' ").append(paint).append('>');
                b.append(element(s.shape, x, y, r));
                b.append("</g>");
            }
        }
        return b.append("</svg>").toString();
    }

    private static String element(String kind, float x, float y, float r) {
        switch (kind) {
            case "rect":
            case "rectangle":
                return "<rect x='" + f(x - r * 1.6f) + "' y='" + f(y - r * 0.8f) + "' width='" + f(r * 3.2f) + "' height='" + f(r * 1.6f) + "'/>";
            case "square":
                return "<rect x='" + f(x - r) + "' y='" + f(y - r) + "' width='" + f(r * 2) + "' height='" + f(r * 2) + "'/>";
            case "line":
                return "<line x1='" + f(x - r) + "' y1='" + f(y) + "' x2='" + f(x + r) + "' y2='" + f(y) + "'/>";
            case "arc":
                return "<path d='M" + f(x - r) + ' ' + f(y) + " A" + f(r) + ' ' + f(r) + " 0 0 1 " + f(x + r) + ' ' + f(y) + "'/>";
            case "wave": {
                StringBuilder d = new StringBuilder("<path d='M").append(f(x - r * 2)).append(' ').append(f(y));
                for (int i = 1; i <= 40; i++) {
                    d.append(" L").append(f(x - r * 2 + i * r / 10f)).append(' ').append(f(y + (float) Math.sin(i / 40f * Math.PI * 4) * r * 0.3f));
                }
                return d.append("'/>").toString();
            }
            case "dots": {
                StringBuilder d = new StringBuilder();
                float gap = Math.max(6, r / 3);
                for (float yy = y - r; yy <= y + r; yy += gap) {
                    for (float xx = x - r; xx <= x + r; xx += gap) {
                        d.append("<circle cx='").append(f(xx)).append("' cy='").append(f(yy)).append("' r='").append(f(gap * 0.18f)).append("'/>");
                    }
                }
                return d.toString();
            }
            case "stripes": {
                StringBuilder d = new StringBuilder();
                float band = Math.max(4, r / 4);
                for (float xx = x - r; xx < x + r; xx += band * 2) {
                    d.append("<rect x='").append(f(xx)).append("' y='").append(f(y - r)).append("' width='").append(f(band)).append("' height='").append(f(r * 2)).append("'/>");
                }
                return d.toString();
            }
            case "triangle":
                return polygon(x, y, r, 3, 1f);
            case "diamond":
                return polygon(x, y, r, 4, 1f);
            case "hexagon":
                return polygon(x, y, r, 6, 1f);
            case "star":
                return polygon(x, y, r, 5, 0.45f);
            case "sparkle":
                return polygon(x, y, r, 4, 0.25f);
            case "blob": {
                StringBuilder d = new StringBuilder("<path d='");
                for (int i = 0; i <= 24; i++) {
                    double a = Math.PI * 2 * i / 24;
                    float rad = r * (0.85f + 0.15f * (float) Math.sin(a * 3));
                    d.append(i == 0 ? "M" : " L").append(f(x + (float) Math.cos(a) * rad)).append(' ').append(f(y + (float) Math.sin(a) * rad));
                }
                return d.append(" Z'/>").toString();
            }
            default:
                return "<circle cx='" + f(x) + "' cy='" + f(y) + "' r='" + f(r) + "'/>";
        }
    }

    /** A regular shape; with {@code inner} below 1, a star of that many points. */
    private static String polygon(float x, float y, float r, int sides, float inner) {
        StringBuilder d = new StringBuilder("<polygon points='");
        int n = inner < 1 ? sides * 2 : sides;
        for (int i = 0; i < n; i++) {
            double a = -Math.PI / 2 + Math.PI * 2 * i / n;
            float rad = inner < 1 && i % 2 == 1 ? r * inner : r;
            d.append(f(x + (float) Math.cos(a) * rad)).append(',').append(f(y + (float) Math.sin(a) * rad)).append(' ');
        }
        return d.append("'/>").toString();
    }

    private static String f(float v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    /** How light a #rrggbb colour looks, 0 (black) to 1 (white); 0 when it isn't a colour. */
    public static double lum(String c) {
        String t = hex(c);
        if (t == null) {
            return 0;
        }
        int v = Integer.parseInt(t.substring(1), 16);
        return (0.299 * (v >> 16 & 255) + 0.587 * (v >> 8 & 255) + 0.114 * (v & 255)) / 255.0;
    }

    /** #rrggbb (or #rgb, made long) in lower case; null when it isn't a colour. */
    static String hex(String c) {
        String t = c == null ? "" : c.trim().toLowerCase(Locale.ROOT);
        if (t.matches("#[0-9a-f]{3}")) {
            t = "#" + t.charAt(1) + t.charAt(1) + t.charAt(2) + t.charAt(2) + t.charAt(3) + t.charAt(3);
        }
        return t.matches("#[0-9a-f]{6}") ? t : null;
    }

    private static double num(Object v, double otherwise) {
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(v).replace("%", "").trim());
        } catch (RuntimeException e) {
            return otherwise;
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    /**
     * Where copy {@code i} of a shape is at {@code p} (0 to 1 through the scene), with its scale and turn: {x%, y%,
     * scale, degrees, opacity factor}. Copies scatter around the given place, the same each time.
     */
    static float[] at(Shape s, int i, float p) {
        java.util.Random r = new java.util.Random(i * 7919L + s.shape.hashCode() * 31L + Math.round(s.x * 13 + s.y));
        float spread = s.count > 1 ? Math.max(20, s.size * 1.5f) : 0;
        float x = s.x + (s.count > 1 ? (r.nextFloat() - 0.5f) * spread * 2 : 0), y = s.y + (s.count > 1 ? (r.nextFloat() - 0.5f) * spread * 2 : 0);
        float scale = s.count > 1 ? 0.5f + r.nextFloat() : 1, turn = s.rotation, fade = 1, phase = r.nextFloat();
        float q = p * s.speed;
        switch (s.motion) {
            case "drift":
                x += 12 * q * (r.nextBoolean() ? 1 : -1);
                y += 6 * q * (r.nextBoolean() ? 1 : -1);
                break;
            case "rise":
                y = ((y - 70 * (q + phase)) % 140 + 140) % 140 - 20;
                break;
            case "fall":
                y = ((y + 70 * (q + phase)) % 140 + 140) % 140 - 20;
                break;
            case "sway":
                x += 6 * (float) Math.sin((q + phase) * Math.PI * 2);
                break;
            case "spin":
                turn += 180 * q;
                break;
            case "pulse":
                scale *= 0.85f + 0.3f * (float) Math.sin((q + phase) * Math.PI * 4);
                break;
            case "orbit":
                x += 10 * (float) Math.cos((q + phase) * Math.PI * 2);
                y += 10 * (float) Math.sin((q + phase) * Math.PI * 2);
                break;
            case "grow":
                scale *= 0.6f + 0.6f * Math.min(1, q);
                break;
            case "twinkle":
                fade = 0.4f + 0.6f * Math.abs((float) Math.sin((q * 3 + phase) * Math.PI));
                break;
            default:
                break;
        }
        return new float[]{x, y, scale, turn, fade};
    }
}
