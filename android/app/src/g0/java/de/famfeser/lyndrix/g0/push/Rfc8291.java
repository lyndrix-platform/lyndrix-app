package de.famfeser.lyndrix.g0.push;

import de.famfeser.lyndrix.g0.crypto.Hkdf;
import de.famfeser.lyndrix.g0.crypto.P256;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECParameterSpec;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Web Push message encryption (RFC 8291) with the "aes128gcm" content coding of RFC 8188, written out on the
 * platform primitives so the same code runs in the JVM unit tests and on the phone. Only what the design uses:
 * a single record of 4096 bytes, the application server's public key as "keyid", the receiver's P-256 key and
 * the 16-byte authentication secret. The encrypting side exists for the tests, the on-phone known-answer check
 * and to make test messages; the product's sender is the Python of the device-bridge plugin.
 */
public final class Rfc8291 {

    /** Header: salt (16), record size (4), key id length (1), key id (65). */
    public static final int HEADER_LENGTH = 86;
    public static final int RECORD_SIZE = 4096;
    public static final int AUTH_LENGTH = 16;
    public static final int TAG_LENGTH = 16;
    /** 4096 - header 86 - delimiter 1 - tag 16 (RFC 8291 section 4). */
    public static final int MAX_PLAINTEXT = RECORD_SIZE - HEADER_LENGTH - 1 - TAG_LENGTH;

    private static final byte[] WEBPUSH_INFO = ascii("WebPush: info\0");
    private static final byte[] CEK_INFO = ascii("Content-Encoding: aes128gcm\0");
    private static final byte[] NONCE_INFO = ascii("Content-Encoding: nonce\0");

    private Rfc8291() {
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Encrypts with explicit ephemeral key and salt (needed for the RFC example). The sender's public key
     * becomes the key id in the header.
     */
    public static byte[] encrypt(byte[] plaintext, byte[] uaPublic, byte[] auth, KeyPair sender, byte[] salt)
            throws GeneralSecurityException {
        if (plaintext.length > MAX_PLAINTEXT) {
            throw new IllegalArgumentException("plaintext longer than " + MAX_PLAINTEXT + " bytes");
        }
        if (salt.length != 16 || auth.length != AUTH_LENGTH) {
            throw new IllegalArgumentException("salt must be 16 bytes and auth 16 bytes");
        }
        byte[] asPublic = P256.encodePoint((ECPublicKey) sender.getPublic());
        byte[][] keys = deriveKeys(ecdh((ECPrivateKey) sender.getPrivate(), uaPublic), auth, salt, uaPublic, asPublic);
        byte[] padded = Arrays.copyOf(plaintext, plaintext.length + 1);
        padded[plaintext.length] = 2; // delimiter of the last (only) record
        byte[] ct = aes(Cipher.ENCRYPT_MODE, keys[0], keys[1], padded);
        ByteBuffer out = ByteBuffer.allocate(HEADER_LENGTH + ct.length);
        out.put(salt).putInt(RECORD_SIZE).put((byte) asPublic.length).put(asPublic).put(ct);
        return out.array();
    }

    /** Encrypts with a fresh ephemeral key pair and random salt. */
    public static byte[] encrypt(byte[] plaintext, byte[] uaPublic, byte[] auth, SecureRandom random)
            throws GeneralSecurityException {
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        return encrypt(plaintext, uaPublic, auth, P256.generate(random), salt);
    }

    /**
     * Decrypts one push message.
     *
     * @throws GeneralSecurityException for anything that is not a valid single-record message for this key
     *                                  (bad header, point not on the curve, authentication failure, padding)
     */
    public static byte[] decrypt(byte[] message, ECPrivateKey uaPrivate, byte[] uaPublic, byte[] auth)
            throws GeneralSecurityException {
        if (message == null || message.length < HEADER_LENGTH + TAG_LENGTH + 1) {
            throw new GeneralSecurityException("message too short");
        }
        if (auth.length != AUTH_LENGTH) {
            throw new IllegalArgumentException("auth secret must be 16 bytes");
        }
        ByteBuffer in = ByteBuffer.wrap(message);
        byte[] salt = new byte[16];
        in.get(salt);
        long rs = in.getInt() & 0xffffffffL;
        int idLen = in.get() & 0xff;
        if (idLen != P256.POINT_LENGTH) {
            throw new GeneralSecurityException("key id is not an uncompressed P-256 point");
        }
        byte[] asPublic = new byte[idLen];
        in.get(asPublic);
        int ctLen = in.remaining();
        // RFC 8291 section 4: one record. A record size smaller than the ciphertext means more records follow.
        if (rs < TAG_LENGTH + 2 || rs > RECORD_SIZE || ctLen > rs) {
            throw new GeneralSecurityException("record size " + rs + " not usable for a single record of " + ctLen);
        }
        byte[] ct = new byte[ctLen];
        in.get(ct);
        byte[][] keys = deriveKeys(ecdh(uaPrivate, asPublic), auth, salt, uaPublic, asPublic);
        byte[] padded = aes(Cipher.DECRYPT_MODE, keys[0], keys[1], ct);
        int end = padded.length;
        while (end > 0 && padded[end - 1] == 0) {
            end--;
        }
        if (end == 0 || padded[end - 1] != 2) {
            throw new GeneralSecurityException("missing final record delimiter");
        }
        return Arrays.copyOf(padded, end - 1);
    }

    /** Key id (the sender's public key) of a message, for diagnostics; null if the header is not usable. */
    public static byte[] senderKey(byte[] message) {
        if (message == null || message.length < HEADER_LENGTH || (message[20] & 0xff) != P256.POINT_LENGTH) {
            return null;
        }
        return Arrays.copyOfRange(message, 21, HEADER_LENGTH);
    }

    /** Returns {CEK (16 bytes), nonce (12 bytes)}. */
    static byte[][] deriveKeys(byte[] ecdh, byte[] auth, byte[] salt, byte[] uaPublic, byte[] asPublic)
            throws GeneralSecurityException {
        byte[] keyInfo = new byte[WEBPUSH_INFO.length + uaPublic.length + asPublic.length];
        System.arraycopy(WEBPUSH_INFO, 0, keyInfo, 0, WEBPUSH_INFO.length);
        System.arraycopy(uaPublic, 0, keyInfo, WEBPUSH_INFO.length, uaPublic.length);
        System.arraycopy(asPublic, 0, keyInfo, WEBPUSH_INFO.length + uaPublic.length, asPublic.length);
        byte[] ikm = Hkdf.derive(auth, ecdh, keyInfo, 32);
        byte[] cek = Hkdf.derive(salt, ikm, CEK_INFO, 16);
        byte[] nonce = Hkdf.derive(salt, ikm, NONCE_INFO, 12);
        return new byte[][] {cek, nonce};
    }

    private static byte[] ecdh(ECPrivateKey priv, byte[] peerPoint) throws GeneralSecurityException {
        ECPublicKey peer = P256.decodePoint(peerPoint);
        if (!onCurve(peer)) {
            // RFC 8291 section 7: the receiver must verify that the public key is on the curve.
            throw new GeneralSecurityException("public key is not on the P-256 curve");
        }
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(priv);
        ka.doPhase(peer, true);
        return ka.generateSecret();
    }

    /** y^2 = x^3 + ax + b (mod p), coordinates in range, point not at infinity. */
    static boolean onCurve(ECPublicKey key) throws GeneralSecurityException {
        ECParameterSpec ps = P256.params();
        BigInteger p = ((ECFieldFp) ps.getCurve().getField()).getP();
        if (key.getW() == java.security.spec.ECPoint.POINT_INFINITY) {
            return false;
        }
        BigInteger x = key.getW().getAffineX();
        BigInteger y = key.getW().getAffineY();
        if (x.signum() < 0 || y.signum() < 0 || x.compareTo(p) >= 0 || y.compareTo(p) >= 0) {
            return false;
        }
        BigInteger lhs = y.multiply(y).mod(p);
        BigInteger rhs = x.multiply(x).multiply(x).add(ps.getCurve().getA().multiply(x))
                .add(ps.getCurve().getB()).mod(p);
        return lhs.equals(rhs);
    }

    private static byte[] aes(int mode, byte[] cek, byte[] nonce, byte[] data) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        return c.doFinal(data);
    }
}
