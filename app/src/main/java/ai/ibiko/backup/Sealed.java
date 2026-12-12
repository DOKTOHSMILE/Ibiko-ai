package ai.ibiko.backup;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * A file sealed with a password, streamed so a large backup never sits in memory: "IBK1", salt, iv, the data in
 * AES-CTR, then an HMAC-SHA256 of all before it. The password makes both keys (PBKDF2). Pure Java.
 */
public final class Sealed {
    static final byte[] MAGIC = {'I', 'B', 'K', '1'};
    private static final int ROUNDS = 120_000, MAC = 32;

    private Sealed() {
    }

    public static final class WrongPassword extends IOException {
        WrongPassword() {
            super("Wrong password for this backup (or the file is damaged).");
        }
    }

    private static byte[][] keys(String password, byte[] salt) throws IOException {
        try {
            byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(password.toCharArray(), salt, ROUNDS, 512)).getEncoded();
            return new byte[][]{Arrays.copyOfRange(k, 0, 32), Arrays.copyOfRange(k, 32, 64)};
        } catch (java.security.GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    /** Writes sealed into {@code to}; closing the stream writes the check at the end (and closes {@code to}). */
    public static OutputStream writer(final OutputStream to, String password) throws IOException {
        byte[] salt = new byte[16], iv = new byte[16];
        SecureRandom r = new SecureRandom();
        r.nextBytes(salt);
        r.nextBytes(iv);
        byte[][] k = keys(password, salt);
        try {
            final Cipher c = Cipher.getInstance("AES/CTR/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k[0], "AES"), new IvParameterSpec(iv));
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(k[1], "HmacSHA256"));
            for (byte[] head : new byte[][]{MAGIC, salt, iv}) {
                to.write(head);
                mac.update(head);
            }
            return new FilterOutputStream(to) {
                @Override
                public void write(int b) throws IOException {
                    write(new byte[]{(byte) b}, 0, 1);
                }

                @Override
                public void write(byte[] b, int off, int len) throws IOException {
                    byte[] out = c.update(b, off, len);
                    if (out != null && out.length > 0) {
                        mac.update(out);
                        to.write(out);
                    }
                }

                @Override
                public void close() throws IOException {
                    try {
                        byte[] last = c.doFinal();
                        if (last.length > 0) {
                            mac.update(last);
                            to.write(last);
                        }
                        to.write(mac.doFinal());
                    } catch (java.security.GeneralSecurityException e) {
                        throw new IOException(e);
                    }
                    to.close();
                }
            };
        } catch (java.security.GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    /** Opens a sealed stream of {@code length} bytes: the check is read first (a first pass), then the data is given. */
    public interface Source {
        InputStream open() throws IOException;
    }

    /** Throws {@link WrongPassword} unless the whole file checks out with this password. */
    public static void check(Source src, long length, String password) throws IOException {
        try (InputStream in = src.open()) {
            byte[] head = readFully(in, 36);
            if (!Arrays.equals(Arrays.copyOf(head, 4), MAGIC)) {
                throw new IOException("That isn't an Ibiko backup.");
            }
            byte[][] k = keys(password, Arrays.copyOfRange(head, 4, 20));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(k[1], "HmacSHA256"));
            mac.update(head);
            long left = length - 36 - MAC;
            if (left < 0) {
                throw new IOException("The backup file is cut short.");
            }
            byte[] buf = new byte[1 << 16];
            while (left > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) {
                    throw new IOException("The backup file is cut short.");
                }
                mac.update(buf, 0, n);
                left -= n;
            }
            if (!MessageDigest.isEqual(mac.doFinal(), readFully(in, MAC))) {
                throw new WrongPassword();
            }
        } catch (java.security.GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    /** The data, decrypted (call {@link #check} first: this doesn't). */
    public static InputStream reader(Source src, final long length, String password) throws IOException {
        final InputStream in = src.open();
        byte[] head = readFully(in, 36);
        byte[][] k = keys(password, Arrays.copyOfRange(head, 4, 20));
        try {
            final Cipher c = Cipher.getInstance("AES/CTR/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k[0], "AES"), new IvParameterSpec(Arrays.copyOfRange(head, 20, 36)));
            return new InputStream() {
                long left = length - 36 - MAC;

                @Override
                public int read() throws IOException {
                    byte[] one = new byte[1];
                    int n = read(one, 0, 1);
                    return n <= 0 ? -1 : one[0] & 0xff;
                }

                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    while (left > 0) {
                        int n = in.read(b, off, (int) Math.min(len, left));
                        if (n < 0) {
                            throw new IOException("The backup file is cut short.");
                        }
                        left -= n;
                        byte[] plain = c.update(b, off, n);
                        if (plain != null && plain.length > 0) { // a cipher may hold bytes back: never a false end
                            System.arraycopy(plain, 0, b, off, plain.length);
                            return plain.length;
                        }
                    }
                    try {
                        byte[] last = c.doFinal();
                        if (last.length > 0) {
                            System.arraycopy(last, 0, b, off, Math.min(len, last.length));
                            return Math.min(len, last.length);
                        }
                    } catch (java.security.GeneralSecurityException e) {
                        throw new IOException(e);
                    }
                    return -1;
                }

                @Override
                public void close() throws IOException {
                    in.close();
                }
            };
        } catch (java.security.GeneralSecurityException e) {
            in.close();
            throw new IOException(e);
        }
    }

    private static byte[] readFully(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int got = 0;
        while (got < n) {
            int r = in.read(b, got, n - got);
            if (r < 0) {
                throw new IOException("The backup file is cut short.");
            }
            got += r;
        }
        return b;
    }
}
