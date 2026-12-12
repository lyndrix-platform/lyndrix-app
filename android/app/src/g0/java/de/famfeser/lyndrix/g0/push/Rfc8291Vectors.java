package de.famfeser.lyndrix.g0.push;

import de.famfeser.lyndrix.g0.crypto.Hex;
import de.famfeser.lyndrix.g0.crypto.P256;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;

/**
 * The example of RFC 8291 section 5 and appendix A, as published. Also used by the on-phone known-answer
 * check, so the phone's own AES-GCM, ECDH and HMAC are held against the RFC and not only against this code.
 */
public final class Rfc8291Vectors {

    public static final String PLAINTEXT = "When I grow up, I want to be a watermelon";
    public static final String RFC_EXAMPLE_AUTH_SECRET = "BTBZMqHH6r4Tts7J_aSIgg";
    public static final String RECEIVER_PRIVATE = "q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94";
    public static final String RECEIVER_PUBLIC =
            "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4";
    public static final String SENDER_PRIVATE = "yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw";
    public static final String SENDER_PUBLIC =
            "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8";
    public static final String SALT = "DGv6ra1nlYgDCS1FRnbzlw";
    public static final String RFC_EXAMPLE_ECDH_SECRET = "kyrL1jIIOHEzg3sM2ZWRHDRB62YACZhhSlknJ672kSs";
    public static final String IKM = "S4lYMb_L0FxCeq0WhDx813KgSYqU26kOyzWUdsXYyrg";
    public static final String CEK = "oIhVW04MRdy2XN9CiKLxTg";
    public static final String NONCE = "4h_95klXJ5E_qnoN";
    /** The complete request body of section 5 (header and ciphertext). */
    public static final String MESSAGE =
            "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK"
                    + "6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN";

    private Rfc8291Vectors() {
    }

    public static byte[] b64(String s) {
        return Hex.fromBase64Url(s);
    }

    public static KeyPair senderKeys() throws GeneralSecurityException {
        return keyPair(b64(SENDER_PRIVATE), b64(SENDER_PUBLIC));
    }

    public static ECPrivateKey receiverPrivate() throws GeneralSecurityException {
        return P256.privateFromScalar(new BigInteger(1, b64(RECEIVER_PRIVATE)));
    }

    private static KeyPair keyPair(byte[] scalar, byte[] point) throws GeneralSecurityException {
        return new KeyPair(P256.decodePoint(point), P256.privateFromScalar(new BigInteger(1, scalar)));
    }

    /**
     * Runs the example in both directions and the intermediate values. Returns an empty string when everything
     * matches, otherwise a description of the first mismatch.
     */
    public static String check() {
        try {
            byte[] receiverPub = b64(RECEIVER_PUBLIC);
            byte[] auth = b64(RFC_EXAMPLE_AUTH_SECRET);
            byte[] plain = PLAINTEXT.getBytes(StandardCharsets.US_ASCII);
            byte[] expected = b64(MESSAGE);
            byte[] encrypted = Rfc8291.encrypt(plain, receiverPub, auth, senderKeys(), b64(SALT));
            if (!Arrays.equals(encrypted, expected)) {
                return "encryption differs from the RFC 8291 section 5 message";
            }
            byte[] opened = Rfc8291.decrypt(expected, receiverPrivate(), receiverPub, auth);
            if (!Arrays.equals(opened, plain)) {
                return "decryption of the RFC 8291 section 5 message gives another plaintext";
            }
            byte[][] keys = Rfc8291.deriveKeys(b64(RFC_EXAMPLE_ECDH_SECRET), auth, b64(SALT), receiverPub, b64(SENDER_PUBLIC));
            if (!Arrays.equals(keys[0], b64(CEK)) || !Arrays.equals(keys[1], b64(NONCE))) {
                return "content encryption key or nonce differ from appendix A";
            }
            return "";
        } catch (GeneralSecurityException | RuntimeException e) {
            return "exception: " + e;
        }
    }

    /** Public key as an {@link ECPublicKey}, for tests. */
    public static ECPublicKey receiverPublicKey() throws GeneralSecurityException {
        return P256.decodePoint(b64(RECEIVER_PUBLIC));
    }
}
