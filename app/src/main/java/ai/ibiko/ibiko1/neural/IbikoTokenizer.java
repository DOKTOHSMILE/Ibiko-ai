package ai.ibiko.ibiko1.neural;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ibiko's own tokenizer (v2, docs/IBIKO_NEURAL.md §N7): text into numbered pieces and back, exactly.
 *
 * <pre>
 * T1  lossless       decode(encode(text)) is the text, byte for byte (spaces, new lines, emoji, any script)
 * T2  case & space   a word's case and the space before it are flags on its token, not separate vocabulary:
 *                    "The", "the" and " THE" are one id with different flags
 * T3  units          multi-word units are one token: phrasal verbs, sayings, names ("give up", "Chinua Achebe")
 * T4  whole words    a word the vocabulary knows (English, and Nigerian words: wahala, oga, japa) is one token
 * T5  word parts     an unknown word is split at its real parts when they rebuild it exactly: un + happy + -ness,
 *                    re + build, care + -ful + -ly; the spelling rules (happi-ness, runn-ing, mak-ing) are applied
 *                    when it is put back together
 * T6  pieces         otherwise the BPE pieces (neural/Tokenizer); any character left is its UTF-8 bytes
 * T7  numbers        digit by digit, so 1234 is 1·2·3·4 and every number is spelled the same way
 * </pre>
 *
 * Ids are fixed by the lists the vocabulary is built from (bytes, affixes, units, words, pieces, in that order), so the
 * same lists always give the same numbering. Pure Java.
 */
public final class IbikoTokenizer {
    /** How a token's text is cased when put back: as stored (lower), Capitalised, UPPER, or Title Case (each word). */
    public static final int LOWER = 0, CAPITAL = 1, UPPER = 2, TITLE = 3;

    /** One token: its id and piece, its case, the space before it, and whether it continues the word before it. */
    public static final class Token {
        public final int id;
        public final String piece;
        public final int kase;
        public final boolean space, joined;

        Token(int id, String piece, int kase, boolean space, boolean joined) {
            this.id = id;
            this.piece = piece;
            this.kase = kase;
            this.space = space;
            this.joined = joined;
        }

        @Override
        public String toString() {
            return (space ? "␣" : "") + (joined ? "+" : "") + piece + (kase == LOWER ? "" : kase == CAPITAL ? "ᶜ" : kase == UPPER ? "ᵁ" : "ᵀ");
        }
    }

    static final String[] PREFIXES = {"un", "re", "dis", "pre", "mis", "non", "over", "under", "anti", "inter", "sub", "super", "co",
        "de", "en", "in", "im", "il", "ir", "out", "post", "semi", "trans", "multi"};
    static final String[] SUFFIXES = {"ing", "ed", "er", "est", "ly", "ness", "ment", "tion", "ation", "able", "ible", "ful", "less",
        "ize", "ise", "ity", "ous", "ive", "al", "ish", "ship", "hood", "dom", "s", "es"};

    private final Map<String, Integer> ids = new LinkedHashMap<String, Integer>();
    private final List<String> pieces = new ArrayList<String>();
    private final java.util.Set<String> words = new java.util.HashSet<String>();
    private final Map<String, String> units = new HashMap<String, String>();
    private final int longestUnit;
    private final Tokenizer bpe;

    /**
     * @param words the whole words, commonest first (their ids follow this order)
     * @param units multi-word units ("give up", "chinua achebe"), lower case, one space between words
     * @param bpe   the subword fallback (its merged pieces are numbered in merge order), or null
     */
    public IbikoTokenizer(List<String> words, Collection<String> units, Tokenizer bpe) {
        this.bpe = bpe;
        for (int b = 0; b < 256; b++) {
            add(String.format("<0x%02X>", b));
        }
        for (String p : PREFIXES) {
            add(p + "-");
        }
        for (String s : SUFFIXES) {
            add("-" + s);
        }
        int longest = 1;
        for (String u : units) {
            String k = u.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (k.contains(" ") && k.matches("[\\p{L}' -]+")) {
                this.units.put(k, k);
                add(k);
                longest = Math.max(longest, k.split(" ").length);
            }
        }
        longestUnit = longest;
        for (String w : words) {
            String k = w.toLowerCase(Locale.ROOT);
            if (k.matches("[\\p{L}]+(?:['’-][\\p{L}]+)*")) {
                this.words.add(k);
                add(k);
            }
        }
        if (bpe != null) {
            for (String p : bpe.mergedPieces()) {
                add("##" + p.replace(Tokenizer.END, ""));
            }
        }
    }

    private static volatile IbikoTokenizer shared;

    /**
     * The app's tokenizer, built once from Ibiko's own files (the word vectors' 50,000 words, the extra lexicon, the
     * phrasal verbs as units, the subword pieces), off the main thread; null when the neural files aren't there.
     */
    public static IbikoTokenizer shared() {
        if (shared == null) {
            synchronized (IbikoTokenizer.class) {
                if (shared == null) {
                    Neural n = Neural.get();
                    if (n == null) {
                        return null;
                    }
                    List<String> words = new ArrayList<String>(n.embeddings.words());
                    try (java.io.InputStream in = ai.ibiko.ibiko1.TextCode.open(ai.ibiko.ibiko1.Plug.asset, "knowledge/lexicon_more.tsv")) {
                        if (in != null) {
                            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
                            String line;
                            while ((line = r.readLine()) != null) {
                                String w = line.split("\t")[0].trim();
                                if (!w.isEmpty() && !w.contains(" ")) {
                                    words.add(w);
                                }
                            }
                        }
                    } catch (java.io.IOException | RuntimeException ignored) {
                        // the vectors' words alone
                    }
                    shared = new IbikoTokenizer(words, ai.ibiko.ibiko1.language.PhrasalVerbs.TABLE_KEYS(), n.tokenizer);
                    n.embeddings.bind(shared);
                }
            }
        }
        return shared;
    }

    /** How many tokens a text is (0 for none). */
    public int count(String text) {
        return text == null || text.isEmpty() ? 0 : encode(text).size();
    }

    /** A text's tokens as people read them, at most {@code most}: "Let's · drive" (subword pieces marked, bytes as ·). */
    public String shown(String text, int most) {
        List<Token> t = encode(text);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.size() && i < most; i++) {
            String p = t.get(i).piece.replaceFirst("^##", "");
            if (p.matches("<0x[0-9A-F]{2}>")) {
                int c = Integer.parseInt(p.substring(3, 5), 16);
                p = c > 32 && c < 127 ? String.valueOf((char) c) : "·"; // "?" shown as itself; other bytes as a dot
            }
            b.append(i == 0 ? "" : " | ").append(p);
        }
        if (t.size() > most) {
            b.append(" | …");
        }
        return b.toString();
    }

    private void add(String piece) {
        if (!ids.containsKey(piece)) {
            ids.put(piece, pieces.size());
            pieces.add(piece);
        }
    }

    public int size() {
        return pieces.size();
    }

    public String piece(int id) {
        return pieces.get(id);
    }

    // ------------------------------------------------------------------------------------------------------- encode

    public List<Token> encode(String text) {
        List<Token> out = new ArrayList<Token>();
        String t = text == null ? "" : text;
        int i = 0;
        boolean space = false;
        while (i < t.length()) {
            char c = t.charAt(i);
            if (c == ' ' && !space && i + 1 < t.length() && t.charAt(i + 1) != ' ' && !Character.isWhitespace(t.charAt(i + 1))) {
                space = true; // one space before the next token: a flag on it (T2)
                i++;
                continue;
            }
            if (Character.isLetter(c)) {
                int end = wordEnd(t, i);
                int unitEnd = unit(t, i, out, space);
                if (unitEnd > 0) {
                    i = unitEnd;
                } else {
                    word(t.substring(i, end), space, out);
                    i = end;
                }
                space = false;
                continue;
            }
            // digits (T7), punctuation, emoji, other spaces: their bytes
            int cp = t.codePointAt(i);
            int n = Character.charCount(cp);
            bytes(t.substring(i, i + n), space, false, out);
            space = false;
            i += n;
        }
        return out;
    }

    private static int wordEnd(String t, int i) {
        int j = i;
        while (j < t.length()) {
            char c = t.charAt(j);
            if (Character.isLetter(c) || Character.getType(c) == Character.NON_SPACING_MARK) {
                j++;
            } else if ((c == '\'' || c == '’' || c == '-') && j + 1 < t.length() && Character.isLetter(t.charAt(j + 1))) {
                j++;
            } else {
                break;
            }
        }
        return j;
    }

    /** A multi-word unit starting at i (T3): its end, or -1. */
    private int unit(String t, int i, List<Token> out, boolean space) {
        if (units.isEmpty()) {
            return -1;
        }
        int[] ends = new int[longestUnit];
        int at = i, n = 0;
        while (n < longestUnit && at < t.length() && Character.isLetter(t.charAt(at))) {
            at = wordEnd(t, at);
            ends[n++] = at;
            if (at + 1 < t.length() && t.charAt(at) == ' ' && Character.isLetter(t.charAt(at + 1))) {
                at++;
            } else {
                break;
            }
        }
        for (int k = n - 1; k >= 1; k--) {
            String raw = t.substring(i, ends[k]);
            String low = raw.toLowerCase(Locale.ROOT);
            if (!units.containsKey(low)) {
                continue;
            }
            int kase = raw.equals(low) ? LOWER : raw.equals(title(low)) ? TITLE : raw.equals(low.toUpperCase(Locale.ROOT)) ? UPPER
                    : raw.equals(capital(low)) ? CAPITAL : -1;
            if (kase < 0) {
                continue; // mixed case: read word by word
            }
            out.add(new Token(ids.get(low), low, kase, space, false));
            return ends[k];
        }
        return -1;
    }

    private void word(String raw, boolean space, List<Token> out) {
        String low = raw.toLowerCase(Locale.ROOT);
        int kase = raw.equals(low) ? LOWER : raw.equals(capital(low)) ? CAPITAL : raw.equals(low.toUpperCase(Locale.ROOT)) && raw.length() > 1 ? UPPER : -1;
        if (kase < 0 || !low.toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT).equals(low)) {
            bytes(raw, space, false, out); // mixed case ("iPhone") or a letter case can't round-trip: kept exactly
            return;
        }
        if (words.contains(low)) {
            out.add(new Token(ids.get(low), low, kase, space, false)); // T4
            return;
        }
        List<String> parts = parts(low);
        if (parts != null) {
            boolean first = true;
            for (String p : parts) {
                out.add(new Token(ids.get(p), p, first ? kase : LOWER, first && space, !first));
                first = false;
            }
            return;
        }
        // T6: BPE pieces that are numbered (a piece without a number is written as its bytes), else the word's bytes
        List<String> bp = bpe == null ? null : bpe.pieces(low);
        if (bp != null) {
            List<String> clean = new ArrayList<String>();
            StringBuilder rebuilt = new StringBuilder();
            boolean allKnown = true;
            for (String p : bp) {
                String q = p.replace(Tokenizer.END, "");
                if (!q.isEmpty()) {
                    clean.add(q);
                    rebuilt.append(q);
                    allKnown &= ids.containsKey("##" + q);
                }
            }
            if (rebuilt.toString().equals(low) && (allKnown || kase == LOWER)) {
                boolean first = true;
                for (String q : clean) {
                    if (ids.containsKey("##" + q)) {
                        out.add(new Token(ids.get("##" + q), "##" + q, first ? kase : LOWER, first && space, !first));
                    } else {
                        bytes(q, first && space, !first, out);
                    }
                    first = false;
                }
                return;
            }
        }
        bytes(raw, space, false, out);
    }

    /** A word as known parts that rebuild it exactly (T5): prefix-, root, -suffix(es); null when there are none. */
    List<String> parts(String w) {
        for (String p : PREFIXES) {
            if (w.startsWith(p) && w.length() > p.length() + 2) {
                String rest = w.substring(p.length());
                if (words.contains(rest)) {
                    return list(p + "-", rest);
                }
                List<String> inner = suffixed(rest);
                if (inner != null) {
                    List<String> all = new ArrayList<String>();
                    all.add(p + "-");
                    all.addAll(inner);
                    return all;
                }
            }
        }
        return suffixed(w);
    }

    private List<String> suffixed(String w) {
        for (String s : SUFFIXES) {
            if (!w.endsWith(s) || w.length() <= s.length() + 1) {
                continue;
            }
            String stem = w.substring(0, w.length() - s.length());
            for (String root : roots(stem)) {
                if (!join(root, s).equals(w)) {
                    continue;
                }
                if (words.contains(root)) {
                    return list(root, "-" + s);
                }
                List<String> deeper = suffixed(root); // care-ful-ly
                if (deeper != null) {
                    List<String> all = new ArrayList<String>(deeper);
                    all.add("-" + s);
                    return all;
                }
            }
        }
        return null;
    }

    /** The roots a stem may come from: as is, with an e back, a y back, or a doubled letter undone. */
    private static List<String> roots(String stem) {
        List<String> r = new ArrayList<String>();
        r.add(stem);
        r.add(stem + "e");
        if (stem.endsWith("i")) {
            r.add(stem.substring(0, stem.length() - 1) + "y");
        }
        int n = stem.length();
        if (n > 2 && stem.charAt(n - 1) == stem.charAt(n - 2)) {
            r.add(stem.substring(0, n - 1));
        }
        return r;
    }

    /** A root and a suffix put together with English spelling: happy+ness → happiness, run+ing → running. */
    static String join(String root, String suffix) {
        boolean vowelStart = "aeiouy".indexOf(suffix.charAt(0)) >= 0;
        int n = root.length();
        char last = root.charAt(n - 1);
        if (last == 'e' && vowelStart && !suffix.equals("y") && !root.endsWith("ee")) {
            return root.substring(0, n - 1) + suffix; // make + ing → making
        }
        if (last == 'y' && n > 1 && "aeiou".indexOf(root.charAt(n - 2)) < 0 && !suffix.startsWith("i")
                && !suffix.equals("s") && !suffix.equals("ing")) {
            return root.substring(0, n - 1) + (suffix.equals("s") ? "ie" : "i") + suffix; // happy + ness → happiness
        }
        if (vowelStart && n >= 3 && n <= 4 && "aeiou".indexOf(last) < 0 && "wxy".indexOf(last) < 0
                && "aeiou".indexOf(root.charAt(n - 2)) >= 0 && "aeiou".indexOf(root.charAt(n - 3)) < 0) {
            return root + last + suffix; // run + ing → running
        }
        return root + suffix;
    }

    private void bytes(String s, boolean space, boolean joined, List<Token> out) {
        if (s == null || out == null) {
            return;
        }
        boolean first = true;
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            String k = String.format("<0x%02X>", b & 0xff);
            out.add(new Token(ids.get(k), k, LOWER, first && space, joined || !first));
            first = false;
        }
    }

    // ------------------------------------------------------------------------------------------------------- decode

    public String decode(List<Token> tokens) {
        StringBuilder out = new StringBuilder();
        java.io.ByteArrayOutputStream raw = new java.io.ByteArrayOutputStream();
        StringBuilder word = new StringBuilder();
        int kase = LOWER;
        for (Token t : tokens) {
            boolean isByte = t.piece.startsWith("<0x") && t.piece.length() == 6;
            if (!t.joined) {
                flush(out, raw, word, kase);
                kase = t.kase;
                if (t.space) {
                    out.append(' ');
                }
            } else if (!isByte && raw.size() > 0) {
                word.append(new String(raw.toByteArray(), StandardCharsets.UTF_8));
                raw.reset();
            }
            if (isByte) {
                if (word.length() > 0 && !t.joined) {
                    flush(out, raw, word, kase);
                }
                raw.write(Integer.parseInt(t.piece.substring(3, 5), 16));
            } else if (t.piece.startsWith("##")) {
                word.append(t.piece.substring(2));
            } else if (t.piece.startsWith("-") && t.piece.length() > 1) {
                String w = word.toString();
                word.setLength(0);
                word.append(w.isEmpty() ? t.piece.substring(1) : join(w, t.piece.substring(1)));
            } else if (t.piece.endsWith("-") && t.piece.length() > 1) {
                word.append(t.piece, 0, t.piece.length() - 1);
            } else {
                word.append(t.piece);
            }
        }
        flush(out, raw, word, kase);
        return out.toString();
    }

    private static void flush(StringBuilder out, java.io.ByteArrayOutputStream raw, StringBuilder word, int kase) {
        if (word.length() > 0) {
            String w = word.toString();
            out.append(kase == CAPITAL ? capital(w) : kase == UPPER ? w.toUpperCase(Locale.ROOT) : kase == TITLE ? title(w) : w);
            word.setLength(0);
        }
        if (raw.size() > 0) {
            out.append(new String(raw.toByteArray(), StandardCharsets.UTF_8));
            raw.reset();
        }
    }

    static String capital(String w) {
        return w.isEmpty() ? w : w.substring(0, w.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT) + w.substring(w.offsetByCodePoints(0, 1));
    }

    static String title(String w) {
        StringBuilder b = new StringBuilder();
        for (String part : w.split(" ", -1)) {
            b.append(b.length() == 0 ? "" : " ").append(capital(part));
        }
        return b.toString();
    }

    private static List<String> list(String... s) {
        return new ArrayList<String>(java.util.Arrays.asList(s));
    }
}
