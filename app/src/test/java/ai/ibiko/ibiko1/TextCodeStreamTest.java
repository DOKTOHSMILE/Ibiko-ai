package ai.ibiko.ibiko1;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

import org.junit.Test;

/** The .ibk text decoder reads as it goes (only the vocabulary held), gives the same bytes, and refuses damaged files. */
public class TextCodeStreamTest {
    /** The decoder as it was (whole file in memory), kept here to check the streaming one gives the very same bytes. */
    private static byte[] reference(byte[] b) {
        int[] p = {5};
        int count = Encyclopedia.varint(b, p);
        byte[][] words = new byte[count][];
        for (int i = 0; i < count; i++) {
            int n = Encyclopedia.varint(b, p);
            words[i] = java.util.Arrays.copyOfRange(b, p[0], p[0] + n);
            p[0] += n;
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        while (p[0] < b.length) {
            int code = Encyclopedia.varint(b, p);
            int v = code >>> 3, kase = (code >>> 1) & 3;
            if ((code & 1) != 0) {
                o.write(' ');
            }
            if (v == 0) {
                int n = Encyclopedia.varint(b, p);
                o.write(b, p[0], n);
                p[0] += n;
            } else {
                String w = new String(words[v - 1], StandardCharsets.UTF_8);
                byte[] out = kase == 0 ? words[v - 1] : (kase == 1 ? Encyclopedia.capital(w) : w.toUpperCase(Locale.ROOT))
                        .getBytes(StandardCharsets.UTF_8);
                o.write(out, 0, out.length);
            }
        }
        return o.toByteArray();
    }

    @Test
    public void everyShippedFileDecodesToTheSameBytes() throws Exception {
        int checked = 0;
        try (java.util.stream.Stream<java.nio.file.Path> all = Files.walk(new File("src/main/assets").toPath())) {
            for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) all.filter(x -> x.toString().endsWith(".ibk"))::iterator) {
                byte[] coded = Files.readAllBytes(f);
                if (coded.length < 5 || coded[4] != 'T') {
                    continue; // an encyclopedia shard (IBK1), not a text file
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                TextCode.decode(new ByteArrayInputStream(coded), out);
                assertArrayEquals(f.toString(), reference(coded), out.toByteArray());
                checked++;
            }
        }
        assertTrue("checked " + checked, checked >= 7);
    }

    @Test
    public void damagedFilesAreRefusedNotAllocated() {
        byte[][] bad = {
            "IBK1".getBytes(StandardCharsets.US_ASCII), // too short
            "XXXXX".getBytes(StandardCharsets.US_ASCII), // not ours
            {'I', 'B', 'K', '1', 'T', (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x0f}, // a vocabulary of billions
            {'I', 'B', 'K', '1', 'T', 1, 5, 'a', 'b'}, // a word cut off
            {'I', 'B', 'K', '1', 'T', 0, (byte) 0x80}, // a number cut off
            {'I', 'B', 'K', '1', 'T', 0, 0x10}, // word 2 of an empty vocabulary
            {'I', 'B', 'K', '1', 'T', 0, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 1}, // a number too long
        };
        for (byte[] b : bad) {
            try {
                TextCode.decode(new ByteArrayInputStream(b), new ByteArrayOutputStream());
                fail("should refuse " + java.util.Arrays.toString(b));
            } catch (IOException expected) {
                // refused
            }
        }
        assertNull("open() gives null for a file that isn't ours", TextCode.open(p -> p.endsWith(".ibk")
                ? new ByteArrayInputStream("XXXXX".getBytes(StandardCharsets.US_ASCII)) : null, "x.tsv"));
    }
}
