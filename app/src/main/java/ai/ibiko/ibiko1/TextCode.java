package ai.ibiko.ibiko1;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The Ibiko v1 text form (IBK1T, {@code tools/encode_text.py}): a knowledge file (a table, a pack) with every word a
 * number from the file's own vocabulary, most-used words the smallest. It decodes to the very same bytes as the file
 * it was made from, so whatever reads the file reads the decoded stream unchanged. The app ships only
 * {@code <name>.ibk}; {@link #open} gives the plain file's bytes from it. Pure Java.
 */
public final class TextCode {
    private TextCode() {
    }

    /** The coded form's name for a file: {@code knowledge/lexicon.tsv} is shipped as {@code knowledge/lexicon.tsv.ibk}. */
    public static String coded(String path) {
        return path + ".ibk";
    }

    /**
     * The plain bytes of {@code path}: the file itself when it is there (a build that still ships it), otherwise its
     * coded form decoded; null when neither is.
     */
    public static InputStream open(java.util.function.Function<String, InputStream> files, String path) {
        InputStream plain = files.apply(path);
        if (plain != null) {
            return plain;
        }
        InputStream in = files.apply(coded(path));
        if (in == null) {
            return null;
        }
        try {
            return new Decoding(in); // decoded as it is read: only the vocabulary is held, never the whole text
        } catch (IOException | RuntimeException e) {
            try {
                in.close();
            } catch (IOException ignored) {
                // nothing more to do
            }
            return null;
        }
    }

    /** Decodes a coded file to {@code out}. */
    public static void decode(InputStream in, OutputStream out) throws IOException {
        try (Decoding d = new Decoding(in)) {
            byte[] buf = new byte[1 << 15];
            int n;
            while ((n = d.read(buf, 0, buf.length)) > 0) {
                out.write(buf, 0, n);
            }
        }
        out.flush();
    }

    /** The most words a vocabulary may hold, and the longest a word or written-out token may be: a damaged file is refused. */
    static final int MOST_WORDS = 4_000_000, LONGEST = 1 << 20;

    /**
     * A coded file read as its plain bytes, one token at a time: the vocabulary is read first and kept; each token is
     * decoded when the reader gets to it. Lengths and word numbers are checked, so a damaged or cut-off file is an
     * IOException, never a huge allocation or a read past the end.
     */
    static final class Decoding extends InputStream {
        private final InputStream in;
        private final byte[][] words;
        private final String[] text;
        private byte[] pending = new byte[0];
        private int at;

        Decoding(InputStream raw) throws IOException {
            in = raw instanceof java.io.BufferedInputStream ? raw : new java.io.BufferedInputStream(raw, 1 << 16);
            byte[] magic = new byte[5];
            if (readFully(magic) < 5 || magic[0] != 'I' || magic[1] != 'B' || magic[2] != 'K' || magic[3] != '1' || magic[4] != 'T') {
                throw new IOException("not an IBK1T file");
            }
            int count = varint(true);
            if (count < 0 || count > MOST_WORDS) {
                throw new IOException("a vocabulary of " + count + " words: a damaged file");
            }
            words = new byte[count][];
            text = new String[count];
            for (int i = 0; i < count; i++) {
                words[i] = bytes(varint(true));
            }
        }

        private int readFully(byte[] b) throws IOException {
            int got = 0;
            while (got < b.length) {
                int n = in.read(b, got, b.length - got);
                if (n < 0) {
                    break;
                }
                got += n;
            }
            return got;
        }

        private byte[] bytes(int n) throws IOException {
            if (n < 0 || n > LONGEST) {
                throw new IOException("a token of " + n + " bytes: a damaged file");
            }
            byte[] b = new byte[n];
            if (readFully(b) < n) {
                throw new IOException("the file ends inside a token: cut off");
            }
            return b;
        }

        /** A varint (7 bits a byte, low first, at most 5 bytes); -1 at a clean end when {@code required} is false. */
        private int varint(boolean required) throws IOException {
            int v = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int c = in.read();
                if (c < 0) {
                    if (shift == 0 && !required) {
                        return -1;
                    }
                    throw new IOException("the file ends inside a number: cut off");
                }
                v |= (c & 0x7f) << shift;
                if ((c & 0x80) == 0) {
                    return v;
                }
            }
            throw new IOException("a number longer than five bytes: a damaged file");
        }

        /** The next token's bytes, or false at the end. */
        private boolean next() throws IOException {
            int code = varint(false);
            if (code < 0) {
                return false;
            }
            int v = code >>> 3, kase = (code >>> 1) & 3;
            byte[] word;
            if (v == 0) {
                word = bytes(varint(true));
            } else if (v - 1 < words.length) {
                if (kase == 0) {
                    word = words[v - 1];
                } else {
                    String w = text[v - 1];
                    if (w == null) {
                        w = new String(words[v - 1], StandardCharsets.UTF_8);
                        text[v - 1] = w;
                    }
                    word = (kase == 1 ? Encyclopedia.capital(w) : w.toUpperCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8);
                }
            } else {
                throw new IOException("a word number past the vocabulary: a damaged file");
            }
            if ((code & 1) != 0) {
                byte[] spaced = new byte[word.length + 1];
                spaced[0] = ' ';
                System.arraycopy(word, 0, spaced, 1, word.length);
                word = spaced;
            }
            pending = word;
            at = 0;
            return true;
        }

        @Override
        public int read() throws IOException {
            while (at >= pending.length) {
                if (!next()) {
                    return -1;
                }
            }
            return pending[at++] & 0xff;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            int done = 0;
            while (done < len) {
                if (at >= pending.length && !next()) {
                    break;
                }
                int n = Math.min(len - done, pending.length - at);
                System.arraycopy(pending, at, b, off + done, n);
                at += n;
                done += n;
            }
            return done == 0 ? -1 : done;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
