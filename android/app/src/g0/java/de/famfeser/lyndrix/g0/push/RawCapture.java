package de.famfeser.lyndrix.g0.push;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * What the distributor handed to the connector, as the key manager saw it before anything decrypted it. The
 * receiver's worker thread calls the key manager and then the message callback, so a thread-local carries the
 * observation from one to the other.
 */
final class RawCapture {

    static final class Raw {
        int length;
        String sha256Prefix = "";
        String keySource = "";
        long decryptMs;
        /** "ok", "failed" or "" when no decryption was attempted. */
        String outcome = "";
        String error = "";
    }

    private static final ThreadLocal<Raw> CURRENT = new ThreadLocal<>();

    private RawCapture() {
    }

    static Raw begin(byte[] sealed, String keySource) {
        Raw r = new Raw();
        r.length = sealed == null ? 0 : sealed.length;
        r.keySource = keySource;
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(sealed == null ? new byte[0] : sealed);
            r.sha256Prefix = de.famfeser.lyndrix.g0.crypto.Hex.hex(d).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            r.sha256Prefix = "n/a";
        }
        CURRENT.set(r);
        return r;
    }

    /** Takes the observation of the message being handled on this thread (never null). */
    static Raw take() {
        Raw r = CURRENT.get();
        CURRENT.remove();
        return r == null ? new Raw() : r;
    }
}
