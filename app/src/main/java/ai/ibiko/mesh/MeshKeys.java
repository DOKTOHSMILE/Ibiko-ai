package ai.ibiko.mesh;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;

/**
 * This installation's signing key: an EC P-256 pair kept in the Android Keystore, so the private half never leaves the
 * phone. Every packet this phone sends is signed with it, and every Ibiko is known by its public key.
 */
public final class MeshKeys {
    private MeshKeys() {
    }

    static final String ALIAS = "ibiko_mesh_sign";
    static final String ALGORITHM = "SHA256withECDSA";

    /** Signs bytes and gives the public key that checks them. */
    public interface Signer {
        byte[] publicKey();

        byte[] sign(byte[] data) throws GeneralSecurityException;
    }

    /** The Keystore key, made the first time it is needed. */
    public static Signer keystore() throws GeneralSecurityException, java.io.IOException {
        java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(ALIAS)) {
            KeyPairGenerator g = KeyPairGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_EC,
                    "AndroidKeyStore");
            g.initialize(new android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
                    android.security.keystore.KeyProperties.PURPOSE_SIGN | android.security.keystore.KeyProperties.PURPOSE_VERIFY)
                    .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                    .setDigests(android.security.keystore.KeyProperties.DIGEST_SHA256)
                    .build());
            g.generateKeyPair();
        }
        PrivateKey key = (PrivateKey) ks.getKey(ALIAS, null);
        PublicKey pub = ks.getCertificate(ALIAS).getPublicKey();
        return of(key, pub);
    }

    /** A key held in memory: for tests, and never kept. */
    public static Signer memory() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair p = g.generateKeyPair();
        return of(p.getPrivate(), p.getPublic());
    }

    private static Signer of(final PrivateKey key, PublicKey pub) {
        final byte[] encoded = pub.getEncoded();
        return new Signer() {
            @Override
            public byte[] publicKey() {
                return encoded.clone();
            }

            @Override
            public byte[] sign(byte[] data) throws GeneralSecurityException {
                Signature s = Signature.getInstance(ALGORITHM);
                s.initSign(key);
                s.update(data);
                return s.sign();
            }
        };
    }

    /** Whether the signature over the data was made with the private half of this public key. */
    public static boolean verify(byte[] publicKey, byte[] data, byte[] signature) {
        try {
            PublicKey pub = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(publicKey));
            Signature s = Signature.getInstance(ALGORITHM);
            s.initVerify(pub);
            s.update(data);
            return s.verify(signature);
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }
}
