package de.famfeser.lyndrix.g0.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Sealing of device answers and periodic reports to a caller's public key, as the design describes
 * (device-bridge sections 5.3 and 8, P6): a fresh ephemeral P-256 key per message, ECDH, HKDF-SHA-256
 * with the context id (request or subscription id) in the info string, AES-GCM with the context id as
 * associated data. Blob = ephemeral public key (65) || nonce (12) || ciphertext || tag (16).
 *
 * <p>The design fixes the primitives but not the exact salt, info text, key size or AEAD nonce size.
 * This class makes them concrete and G0-7 exports them as test vectors, so the server side can adopt
 * them or the design can be corrected before anything ships:
 * salt = empty, info = {@value #INFO_PREFIX} + context, key = 32 bytes (AES-256), nonce = 12 bytes,
 * tag = 128 bits, AAD = the context bytes.</p>
 */
public final class SealedBox {

    public static final String INFO_PREFIX = "lyndrix/device-seal/v1|";
    public static final int NONCE_LENGTH = 12;
    public static final int TAG_BITS = 128;
    private static final int KEY_LENGTH = 32;

    private SealedBox() {
    }

    /** Seals with a fresh ephemeral key and a random nonce. */
    public static byte[] seal(ECPublicKey recipient, String context, byte[] plaintext, SecureRandom random)
            throws GeneralSecurityException {
        byte[] nonce = new byte[NONCE_LENGTH];
        random.nextBytes(nonce);
        return sealWith(P256.generate(random), nonce, recipient, context, plaintext);
    }

    /** Deterministic form for known-answer tests: the caller supplies the ephemeral key and the nonce. */
    public static byte[] sealWith(KeyPair ephemeral, byte[] nonce, ECPublicKey recipient, String context,
                                  byte[] plaintext) throws GeneralSecurityException {
        if (nonce.length != NONCE_LENGTH) {
            throw new IllegalArgumentException("nonce must be 12 bytes");
        }
        SecretKeySpec key = deriveKey((ECPrivateKey) ephemeral.getPrivate(), recipient, context);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
        c.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        byte[] ct = c.doFinal(plaintext);
        byte[] eph = P256.encodePoint((ECPublicKey) ephemeral.getPublic());
        byte[] out = new byte[eph.length + nonce.length + ct.length];
        System.arraycopy(eph, 0, out, 0, eph.length);
        System.arraycopy(nonce, 0, out, eph.length, nonce.length);
        System.arraycopy(ct, 0, out, eph.length + nonce.length, ct.length);
        return out;
    }

    /** Opens a blob; throws {@link GeneralSecurityException} on any tampering or context mismatch. */
    public static byte[] open(ECPrivateKey recipient, String context, byte[] blob)
            throws GeneralSecurityException {
        int header = P256.POINT_LENGTH + NONCE_LENGTH;
        if (blob.length < header + TAG_BITS / 8) {
            throw new GeneralSecurityException("sealed blob too short");
        }
        ECPublicKey eph = P256.decodePoint(Arrays.copyOfRange(blob, 0, P256.POINT_LENGTH));
        byte[] nonce = Arrays.copyOfRange(blob, P256.POINT_LENGTH, header);
        SecretKeySpec key = deriveKey(recipient, eph, context);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
        c.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        return c.doFinal(blob, header, blob.length - header);
    }

    private static SecretKeySpec deriveKey(ECPrivateKey priv, ECPublicKey pub, String context)
            throws GeneralSecurityException {
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(priv);
        ka.doPhase(pub, true);
        byte[] shared = ka.generateSecret();
        byte[] info = (INFO_PREFIX + context).getBytes(StandardCharsets.UTF_8);
        return new SecretKeySpec(Hkdf.derive(null, shared, info, KEY_LENGTH), "AES");
    }
}
