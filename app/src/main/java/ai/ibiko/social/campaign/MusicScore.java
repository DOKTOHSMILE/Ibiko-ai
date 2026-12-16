package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * A video's music as the model writes it, and the synthesizer that plays it: Ibiko has no tunes of its own here, it
 * plays whatever the model composed. The model writes
 * <pre>
 * {"tempo":104,"swing":0.2,"chords":["Am7","Fmaj7","C","G/B"],
 *  "drums":{"kick":"x...x...x..x....","snare":"....x.......x...","shaker":"oxoxoxoxoxoxoxox"},
 *  "parts":[{"name":"bass","play":"root","octave":2,"pattern":"x..x..x.x..x....","sound":{"wave":"saw","decay":0.25,"bright":0.3}},
 *           {"name":"keys","play":"chord","octave":4,"pattern":"..x...x...x...x.","sound":{"wave":"organ","attack":0.01,"decay":0.4}},
 *           {"name":"lead","notes":"E5 - G5 . A5 - - . C6 B5 A5 . G5 - - .","sound":{"wave":"pluck","volume":0.7}}]}
 * </pre>
 * Steps are sixteenth notes, 16 to a bar; a pattern or a line of notes repeats. In a pattern "x" plays loud, "o" soft,
 * anything else rests. In notes, a note name (C#4, Bb3) plays, "-" holds the note before, "." rests. A part plays its
 * own notes, or from the chord of the bar: "root", "fifth", "chord" (all its notes) or "arp" (its notes in turn). Any
 * chord name with a root and a quality (m, maj7, 7, m7, dim, aug, sus2, sus4, add9, 6, 9, 11, 13 and more) is read; any
 * drum name is played by the nearest drum (kick, snare, clap, hat, open hat, shaker, rim, tom, conga, log drum, bell,
 * cowbell, snap). Sounds are built from waves (sine, triangle, square, saw, pluck, bell, organ, pad, noise) with an
 * envelope (attack, decay, sustain, release in seconds), brightness, detune in cents, vibrato and volume, so the model
 * shapes each instrument rather than picking one from a list.
 */
public final class MusicScore {
    /** The fewest and most beats a minute played. */
    static final int SLOWEST = 50, FASTEST = 180;

    public int tempo = 100;
    public double swing;
    public final List<String> chords = new ArrayList<String>();
    /** Drum name to its pattern. */
    public final Map<String, String> drums = new java.util.LinkedHashMap<String, String>();
    public final List<Part> parts = new ArrayList<Part>();

    /** One instrument's line. */
    public static final class Part {
        public String name = "", play = "", pattern = "", notes = "";
        public int octave = 4;
        public Sound sound = new Sound();
    }

    /** How an instrument sounds. */
    public static final class Sound {
        public String wave = "sine";
        public double attack = 0.01, decay = 0.3, sustain = 0.0, release = 0.08, bright = 0.5, detune, vibrato, volume = 0.6;
    }

    /** The score from the model's "sound" object; null when it holds nothing that can be played. */
    public static MusicScore of(Object o) {
        Map<String, Object> m = MiniJson.obj(o);
        if (m.isEmpty()) {
            return null;
        }
        MusicScore s = new MusicScore();
        s.tempo = (int) Math.max(SLOWEST, Math.min(FASTEST, num(m.get("tempo"), 100)));
        s.swing = Math.max(0, Math.min(0.6, num(m.get("swing"), 0)));
        for (String c : MiniJson.strings(m.get("chords"))) {
            if (chord(c) != null && s.chords.size() < 16) {
                s.chords.add(c.trim());
            }
        }
        Map<String, Object> d = MiniJson.obj(m.get("drums"));
        for (Map.Entry<String, Object> e : d.entrySet()) {
            String p = MiniJson.str(e.getValue(), "").replace(" ", "");
            if (p.matches(".*[xXoO].*") && s.drums.size() < 10) {
                s.drums.put(e.getKey().trim().toLowerCase(Locale.ROOT), p.length() > 64 ? p.substring(0, 64) : p);
            }
        }
        for (Object po : MiniJson.list(m.get("parts"))) {
            Map<String, Object> pm = MiniJson.obj(po);
            Part p = new Part();
            p.name = MiniJson.str(pm.get("name"), "").trim();
            p.play = MiniJson.str(pm.get("play"), "").trim().toLowerCase(Locale.ROOT);
            p.pattern = MiniJson.str(pm.get("pattern"), "").replace(" ", "");
            p.notes = MiniJson.str(pm.get("notes"), "").trim();
            p.octave = (int) Math.max(1, Math.min(7, num(pm.get("octave"), 4)));
            p.sound = sound(MiniJson.obj(pm.get("sound")));
            boolean own = !p.notes.isEmpty() && note(p.notes.split("\\s+")[0].replace("-", "").replace(".", "")) != null
                    || p.notes.matches(".*[A-Ga-g][#b]?\\d.*");
            boolean fromChord = !p.pattern.isEmpty() && p.pattern.matches(".*[xXoO].*") && !s.chords.isEmpty();
            if ((own || fromChord) && s.parts.size() < 8) {
                s.parts.add(p);
            }
        }
        return s.drums.isEmpty() && s.parts.isEmpty() ? null : s;
    }

    static Sound sound(Map<String, Object> m) {
        Sound s = new Sound();
        s.wave = MiniJson.str(m.get("wave"), "sine").trim().toLowerCase(Locale.ROOT);
        s.attack = clamp(num(m.get("attack"), s.attack), 0.001, 4);
        s.decay = clamp(num(m.get("decay"), s.decay), 0.01, 8);
        s.sustain = clamp(num(m.get("sustain"), s.sustain), 0, 1);
        s.release = clamp(num(m.get("release"), s.release), 0.005, 4);
        s.bright = clamp(num(m.get("bright"), s.bright), 0, 1);
        s.detune = clamp(num(m.get("detune"), 0), 0, 50);
        s.vibrato = clamp(num(m.get("vibrato"), 0), 0, 1);
        s.volume = clamp(num(m.get("volume"), s.volume), 0, 1);
        return s;
    }

    private static double num(Object v, double otherwise) {
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(v).replaceAll("[^0-9.\\-].*$", "").trim());
        } catch (RuntimeException e) {
            return otherwise;
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    private static final String NAMES = "C D EF G A B";

    /** A note name (C4, F#3, Bb2) as its MIDI number; null when it isn't one. */
    static Integer note(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^([A-Ga-g])([#b]?)(-?\\d)$").matcher(t == null ? "" : t.trim());
        if (!m.find()) {
            return null;
        }
        int pc = NAMES.indexOf(Character.toUpperCase(m.group(1).charAt(0)));
        pc += "#".equals(m.group(2)) ? 1 : "b".equals(m.group(2)) ? -1 : 0;
        return 12 * (Integer.parseInt(m.group(3)) + 1) + pc;
    }

    /** A chord name as {root pitch class, intervals...}; null when it isn't one. */
    static int[] chord(String name) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^([A-Ga-g])([#b]?)(.*)$").matcher(name == null ? "" : name.trim());
        if (!m.find()) {
            return null;
        }
        int root = Math.floorMod(NAMES.indexOf(Character.toUpperCase(m.group(1).charAt(0))) + ("#".equals(m.group(2)) ? 1 : "b".equals(m.group(2)) ? -1 : 0), 12);
        String q = m.group(3).replaceAll("/.*$", "").replace("(", "").replace(")", "").trim();
        String ql = q.toLowerCase(Locale.ROOT);
        boolean minor = (q.startsWith("m") && !q.startsWith("maj") && !q.startsWith("M")) || ql.startsWith("min") || q.startsWith("-");
        List<Integer> iv = new ArrayList<Integer>();
        iv.add(0);
        if (ql.startsWith("dim")) {
            iv.add(3);
            iv.add(6);
            if (ql.contains("7")) {
                iv.add(9);
            }
        } else if (ql.startsWith("aug") || q.startsWith("+")) {
            iv.add(4);
            iv.add(8);
        } else if (ql.startsWith("sus2")) {
            iv.add(2);
            iv.add(7);
        } else if (ql.startsWith("sus")) {
            iv.add(5);
            iv.add(7);
        } else if (ql.equals("5")) {
            iv.add(7);
        } else {
            iv.add(minor ? 3 : 4);
            iv.add(ql.contains("b5") ? 6 : 7);
        }
        boolean major7 = q.contains("maj") || q.contains("M7") || q.contains("Δ");
        if (ql.matches(".*(7|9|11|13).*") && !ql.contains("add") && !ql.startsWith("dim")) {
            iv.add(major7 ? 11 : 10);
        }
        if (ql.contains("6") && !ql.contains("16")) {
            iv.add(9);
        }
        if (ql.contains("9")) {
            iv.add(14);
        }
        if (ql.contains("11")) {
            iv.add(17);
        }
        if (ql.contains("13")) {
            iv.add(21);
        }
        int[] out = new int[iv.size() + 1];
        out[0] = root;
        for (int i = 0; i < iv.size(); i++) {
            out[i + 1] = iv.get(i);
        }
        return out;
    }

    private static double hz(double midi) {
        return 440.0 * Math.pow(2, (midi - 69) / 12.0);
    }

    /** Plays the score for {@code seconds}, as interleaved 16-bit stereo at {@link ClipMusic#RATE}. */
    public short[] play(double seconds, long seed) {
        int rate = ClipMusic.RATE, n = (int) (seconds * rate);
        double[] l = new double[n], r = new double[n];
        double step = 60.0 / tempo / 4;
        int steps = (int) Math.ceil(seconds / step) + 1;
        Random noise = new Random(seed);
        // drums
        int dk = 0;
        for (Map.Entry<String, String> e : drums.entrySet()) {
            String p = e.getValue();
            double pan = 0.5 + 0.35 * Math.sin(dk++ * 2.1); // spread across left and right
            for (int s = 0; s < steps; s++) {
                char ch = p.charAt(s % p.length());
                if (ch != 'x' && ch != 'X' && ch != 'o' && ch != 'O') {
                    continue;
                }
                double at = when(s, step), loud = ch == 'x' || ch == 'X' ? 1 : 0.5;
                drum(e.getKey(), at, loud, rootAt(s), pan, l, r, noise);
            }
        }
        // the instruments
        int pk = 0;
        for (Part p : parts) {
            double pan = 0.5 + (pk++ % 2 == 0 ? -0.18 : 0.18) * Math.min(1, pk);
            if (!p.notes.isEmpty() && p.notes.matches(".*[A-Ga-g][#b]?\\d.*")) {
                String[] toks = p.notes.split("\\s+");
                for (int s = 0; s < steps; s++) {
                    Integer midi = note(toks[s % toks.length]);
                    if (midi == null) {
                        continue;
                    }
                    int hold = 1;
                    while (hold < 32 && "-".equals(toks[(s + hold) % toks.length])) {
                        hold++;
                    }
                    voice(p.sound, midi, when(s, step), hold * step, 1, pan, l, r, noise);
                }
                continue;
            }
            for (int s = 0; s < steps; s++) {
                char ch = p.pattern.charAt(s % p.pattern.length());
                if (ch != 'x' && ch != 'X' && ch != 'o' && ch != 'O') {
                    continue;
                }
                int hold = 1;
                while (hold < 16 && p.pattern.charAt((s + hold) % p.pattern.length()) == '-') {
                    hold++;
                }
                double loud = ch == 'x' || ch == 'X' ? 1 : 0.55;
                int[] c = chord(chords.get((s / 16) % chords.size()));
                int base = 12 * (p.octave + 1) + c[0];
                switch (p.play) {
                    case "fifth":
                        voice(p.sound, base + 7, when(s, step), hold * step, loud, pan, l, r, noise);
                        break;
                    case "chord":
                    case "chords":
                        for (int i = 1; i < c.length; i++) {
                            voice(p.sound, base + c[i], when(s, step), hold * step, loud / Math.sqrt(c.length - 1), pan, l, r, noise);
                        }
                        break;
                    case "arp":
                    case "arpeggio":
                        voice(p.sound, base + c[1 + s % (c.length - 1)], when(s, step), hold * step, loud, pan, l, r, noise);
                        break;
                    default: // "root"
                        voice(p.sound, base, when(s, step), hold * step, loud, pan, l, r, noise);
                }
            }
        }
        return ClipMusic.finish(l, r);
    }

    /** When step s starts, the off sixteenths pushed late by the swing. */
    private double when(int s, double step) {
        return s * step + (s % 2 == 1 ? swing * step : 0);
    }

    /** The root of the chord at step s, as MIDI in the bass (for drums tuned to the song, like a log drum). */
    private int rootAt(int s) {
        if (chords.isEmpty()) {
            return 36;
        }
        int[] c = chord(chords.get((s / 16) % chords.size()));
        return 36 + c[0];
    }

    /** One note of an instrument, added in. */
    static void voice(Sound s, int midi, double at, double length, double loud, double pan, double[] l, double[] r, Random noise) {
        int rate = ClipMusic.RATE;
        double f = hz(midi), gate = Math.max(length, s.attack), tail = s.release + (s.sustain > 0 ? 0 : s.decay * 2);
        int from = (int) (at * rate), to = Math.min(l.length, (int) ((at + gate + tail + 0.02) * rate));
        double det = Math.pow(2, s.detune / 1200.0), amp = 0.35 * s.volume * loud;
        double ph1 = 0, ph2 = 0, prev = 0;
        for (int i = Math.max(0, from); i < to; i++) {
            double t = (i - from) / (double) rate;
            double env;
            if (t < s.attack) {
                env = t / s.attack;
            } else if (t < gate) {
                env = s.sustain + (1 - s.sustain) * Math.exp(-(t - s.attack) / s.decay);
            } else {
                double atGate = s.sustain + (1 - s.sustain) * Math.exp(-(gate - s.attack) / s.decay);
                env = atGate * Math.exp(-(t - gate) / (s.release / 3));
            }
            double ff = f * (1 + s.vibrato * 0.006 * Math.sin(2 * Math.PI * 5.5 * t));
            ph1 += ff / rate;
            ph2 += ff * det / rate;
            double v = (wave(s.wave, ph1, t, s.bright, noise) + (s.detune > 0 ? wave(s.wave, ph2, t, s.bright, noise) : 0))
                    / (s.detune > 0 ? 2 : 1);
            v = prev + (0.15 + 0.85 * s.bright) * (v - prev); // darker sounds are softened
            prev = v;
            l[i] += v * env * amp * (1 - pan) * 2 * 0.5 + v * env * amp * 0.5;
            r[i] += v * env * amp * pan * 2 * 0.5 + v * env * amp * 0.5;
        }
    }

    private static double wave(String w, double ph, double t, double bright, Random noise) {
        double x = ph - Math.floor(ph);
        switch (w) {
            case "square":
                return x < 0.5 ? 0.7 : -0.7;
            case "saw":
            case "sawtooth":
                return (2 * x - 1) * 0.8;
            case "triangle":
                return 1 - 4 * Math.abs(x - 0.5);
            case "pluck":
            case "guitar":
                return Math.sin(2 * Math.PI * x) + 0.5 * Math.sin(4 * Math.PI * x) * Math.exp(-t * 6) + 0.3 * bright * Math.sin(6 * Math.PI * x) * Math.exp(-t * 12);
            case "bell":
            case "marimba":
                return Math.sin(2 * Math.PI * x) + 0.4 * Math.sin(2 * Math.PI * ph * 3.9) * Math.exp(-t * 14);
            case "organ":
                return 0.6 * Math.sin(2 * Math.PI * x) + 0.3 * Math.sin(4 * Math.PI * x) + 0.2 * Math.sin(6 * Math.PI * x) + 0.1 * Math.sin(8 * Math.PI * x);
            case "pad":
            case "strings":
                return 0.6 * Math.sin(2 * Math.PI * x) + 0.25 * Math.sin(2 * Math.PI * ph * 1.005) + 0.2 * (2 * x - 1) * bright;
            case "noise":
                return noise.nextDouble() * 2 - 1;
            default:
                return Math.sin(2 * Math.PI * x) + 0.2 * bright * Math.sin(4 * Math.PI * x);
        }
    }

    /** One drum hit, the nearest drum to the model's name. */
    static void drum(String name, double at, double loud, int root, double pan, double[] l, double[] r, Random noise) {
        int rate = ClipMusic.RATE, from = (int) (at * rate);
        String d = name.replace("_", " ").replace("-", " ");
        double len = d.contains("open") || d.contains("crash") || d.contains("ride") ? 0.5 : d.contains("kick") || d.contains("bass") || d.contains("log") || d.contains("tom") ? 0.45 : 0.25;
        int to = Math.min(l.length, from + (int) (len * rate));
        double prevN = 0;
        for (int i = Math.max(0, from); i < to; i++) {
            double t = (i - from) / (double) rate, v;
            double nz = noise.nextDouble() * 2 - 1, hp = nz - prevN; // the difference of noise: a hiss without the low end
            prevN = nz;
            if (d.contains("kick") || d.equals("bass drum") || d.equals("bd")) {
                v = Math.sin(2 * Math.PI * (48 + 70 * Math.exp(-t * 30)) * t) * Math.exp(-t * 9) * 0.95;
            } else if (d.contains("log")) {
                v = Math.sin(2 * Math.PI * hz(root) * 1.4 * Math.exp(-t * 3) * t) * Math.exp(-t * 4) * 0.85;
            } else if (d.contains("tom")) {
                v = Math.sin(2 * Math.PI * (110 + 60 * Math.exp(-t * 20)) * t) * Math.exp(-t * 8) * 0.6;
            } else if (d.contains("conga") || d.contains("bongo") || d.contains("djembe") || d.contains("talking")) {
                v = Math.sin(2 * Math.PI * (230 + 80 * Math.exp(-t * 40)) * t) * Math.exp(-t * 16) * 0.5;
            } else if (d.contains("snare")) {
                v = (Math.sin(2 * Math.PI * 190 * t) * Math.exp(-t * 30) * 0.4 + nz * Math.exp(-t * 18) * 0.45);
            } else if (d.contains("clap") || d.contains("snap")) {
                double burst = (t < 0.01 || (t > 0.012 && t < 0.02) || t > 0.024) ? 1 : 0.2;
                v = hp * burst * Math.exp(-t * (d.contains("snap") ? 45 : 22)) * 0.5;
            } else if (d.contains("rim") || d.contains("stick") || d.contains("click")) {
                v = Math.sin(2 * Math.PI * 1700 * t) * Math.exp(-t * 70) * 0.35;
            } else if (d.contains("cowbell") || d.contains("bell") || d.contains("agogo") || d.contains("gong")) {
                v = (Math.signum(Math.sin(2 * Math.PI * 545 * t)) + Math.signum(Math.sin(2 * Math.PI * 815 * t))) * 0.12 * Math.exp(-t * 12);
            } else if (d.contains("shak") || d.contains("maraca") || d.contains("cabasa") || d.contains("tamb")) {
                v = hp * Math.exp(-t * 50) * 0.3;
            } else { // hats, cymbals and anything else: a bright hiss, longer when open
                v = hp * Math.exp(-t * (len > 0.3 ? 8 : 60)) * 0.3;
            }
            v *= loud;
            l[i] += v * (1.3 - pan * 0.6);
            r[i] += v * (0.7 + pan * 0.6);
        }
    }
}
