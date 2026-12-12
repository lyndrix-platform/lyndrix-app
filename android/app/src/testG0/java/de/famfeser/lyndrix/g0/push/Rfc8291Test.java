package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import de.famfeser.lyndrix.g0.crypto.Hex;
import de.famfeser.lyndrix.g0.crypto.P256;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import org.junit.Test;

/** Known answers of RFC 8291 section 5 and appendix A, plus the behaviour a receiver must have. */
public class Rfc8291Test {

    private static final byte[] AUTH = Rfc8291Vectors.b64(Rfc8291Vectors.RFC_EXAMPLE_AUTH_SECRET);
    private static final byte[] UA_PUBLIC = Rfc8291Vectors.b64(Rfc8291Vectors.RECEIVER_PUBLIC);

    @Test
    public void theRfcExampleChecksOutInBothDirections() {
        assertEquals("", Rfc8291Vectors.check());
    }

    @Test
    public void decryptsTheMessageOfSection5() throws Exception {
        byte[] opened = Rfc8291.decrypt(Rfc8291Vectors.b64(Rfc8291Vectors.MESSAGE), Rfc8291Vectors.receiverPrivate(),
                UA_PUBLIC, AUTH);
        assertEquals(Rfc8291Vectors.PLAINTEXT, new String(opened, StandardCharsets.US_ASCII));
    }

    @Test
    public void encryptionReproducesTheMessageOfSection5ByteForByte() throws Exception {
        byte[] msg = Rfc8291.encrypt(Rfc8291Vectors.PLAINTEXT.getBytes(StandardCharsets.US_ASCII), UA_PUBLIC, AUTH,
                Rfc8291Vectors.senderKeys(), Rfc8291Vectors.b64(Rfc8291Vectors.SALT));
        assertArrayEquals(Rfc8291Vectors.b64(Rfc8291Vectors.MESSAGE), msg);
        // 86 header + 41 plaintext + 1 delimiter + 16 tag. (The "Content-Length: 145" printed in the RFC example
        // does not match its own body; the body is what is checked here.)
        assertEquals(144, msg.length);
    }

    @Test
    public void derivedSecretsMatchAppendixA() throws Exception {
        byte[][] k = Rfc8291.deriveKeys(Rfc8291Vectors.b64(Rfc8291Vectors.RFC_EXAMPLE_ECDH_SECRET), AUTH,
                Rfc8291Vectors.b64(Rfc8291Vectors.SALT), UA_PUBLIC, Rfc8291Vectors.b64(Rfc8291Vectors.SENDER_PUBLIC));
        assertEquals(Rfc8291Vectors.CEK, Hex.base64Url(k[0]));
        assertEquals(Rfc8291Vectors.NONCE, Hex.base64Url(k[1]));
    }

    @Test
    public void base64DecodingAcceptsPaddingAndBothAlphabets() {
        assertArrayEquals(new byte[] {(byte) 0xfb, (byte) 0xff}, Hex.fromBase64Url("-_8"));
        assertArrayEquals(new byte[] {(byte) 0xfb, (byte) 0xff}, Hex.fromBase64Url("+/8="));
    }

    @Test
    public void randomRoundTripWithManySizes() throws Exception {
        SecureRandom rnd = new SecureRandom();
        KeyPair ua = P256.generate(rnd);
        byte[] uaPub = P256.encodePoint((ECPublicKey) ua.getPublic());
        byte[] auth = new byte[16];
        rnd.nextBytes(auth);
        for (int n : new int[] {0, 1, 100, 1000, 3000, Rfc8291.MAX_PLAINTEXT}) {
            byte[] plain = new byte[n];
            rnd.nextBytes(plain);
            byte[] msg = Rfc8291.encrypt(plain, uaPub, auth, rnd);
            assertEquals(n + Rfc8291.HEADER_LENGTH + 1 + Rfc8291.TAG_LENGTH, msg.length);
            assertTrue(msg.length <= 4096);
            assertArrayEquals(plain, Rfc8291.decrypt(msg, (ECPrivateKey) ua.getPrivate(), uaPub, auth));
        }
    }

    @Test
    public void refusesMoreThanTheRfcLimit() throws Exception {
        try {
            Rfc8291.encrypt(new byte[Rfc8291.MAX_PLAINTEXT + 1], UA_PUBLIC, AUTH, new SecureRandom());
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("3993"));
        }
        assertEquals(3993, Rfc8291.MAX_PLAINTEXT);
    }

    @Test
    public void anyChangedByteIsRejected() throws Exception {
        byte[] good = Rfc8291Vectors.b64(Rfc8291Vectors.MESSAGE);
        int[] positions = {0, 15, 16, 19, 21, 60, 85, 86, 100, good.length - 1};
        for (int pos : positions) {
            byte[] bad = good.clone();
            bad[pos] ^= 1;
            assertRejected(bad);
        }
        assertRejected(Arrays.copyOf(good, good.length - 1));
        assertRejected(Arrays.copyOf(good, good.length + 1));
        assertRejected(new byte[0]);
        assertRejected(new byte[200]);
    }

    @Test
    public void rejectsAWrongAuthSecretAndAWrongKey() throws Exception {
        byte[] good = Rfc8291Vectors.b64(Rfc8291Vectors.MESSAGE);
        byte[] otherAuth = AUTH.clone();
        otherAuth[0] ^= 1;
        try {
            Rfc8291.decrypt(good, Rfc8291Vectors.receiverPrivate(), UA_PUBLIC, otherAuth);
            fail();
        } catch (GeneralSecurityException expected) {
            // authentication failed, as it must
        }
        KeyPair other = P256.generate(new SecureRandom());
        try {
            Rfc8291.decrypt(good, (ECPrivateKey) other.getPrivate(), P256.encodePoint((ECPublicKey) other.getPublic()), AUTH);
            fail();
        } catch (GeneralSecurityException expected) {
            // wrong receiver key
        }
    }

    @Test
    public void rejectsASenderKeyThatIsNotOnTheCurve() throws Exception {
        byte[] bad = Rfc8291Vectors.b64(Rfc8291Vectors.MESSAGE);
        bad[21 + 64] ^= 1; // last byte of Y: still a well-formed point encoding, but not on P-256
        assertRejected(bad);
    }

    @Test
    public void rejectsAMessageOfSeveralRecords() throws Exception {
        byte[] msg = Rfc8291Vectors.b64(Rfc8291Vectors.MESSAGE);
        msg[16] = 0;
        msg[17] = 0;
        msg[18] = 0;
        msg[19] = 40; // record size smaller than the ciphertext: more records would follow
        assertRejected(msg);
    }

    @Test
    public void readsTheSenderKeyOfAHeader() {
        assertEquals(Rfc8291Vectors.SENDER_PUBLIC, Hex.base64Url(Rfc8291.senderKey(Rfc8291Vectors.b64(Rfc8291Vectors.MESSAGE))));
        assertEquals(null, Rfc8291.senderKey(new byte[10]));
    }

    private static void assertRejected(byte[] message) throws Exception {
        try {
            Rfc8291.decrypt(message, Rfc8291Vectors.receiverPrivate(), UA_PUBLIC, AUTH);
            fail("accepted a message it must reject");
        } catch (GeneralSecurityException | IllegalArgumentException expected) {
            assertNotNull(expected.getMessage() == null ? "" : expected.getMessage());
        }
        assertFalse(message == null);
    }
}
