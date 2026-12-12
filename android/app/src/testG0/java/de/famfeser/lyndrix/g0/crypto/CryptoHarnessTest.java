package de.famfeser.lyndrix.g0.crypto;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import org.junit.Test;

public class CryptoHarnessTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Test
    public void everyHarnessCheckPassesOnTheJvm() {
        CryptoHarness.Result r = CryptoHarness.run(RANDOM);
        StringBuilder failed = new StringBuilder();
        int checks = 0;
        for (Measurement m : r.measurements) {
            if (m.key.startsWith("check.")) {
                checks++;
                if (!m.value.equals("ok")) {
                    failed.append(m.key).append(" -> ").append(m.value).append('\n');
                }
            }
        }
        assertEquals(failed.toString(), 0, r.failures);
        assertTrue(r.passed());
        assertTrue("expected a full check list, got " + checks, checks >= 14);
    }

    @Test
    public void harnessExportsFixedAndFreshVectors() {
        CryptoHarness.Result r = CryptoHarness.run(RANDOM);
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (Measurement m : r.measurements) {
            keys.add(m.key);
        }
        assertTrue(keys.contains("vector.fixed.seal.blob_hex"));
        assertTrue(keys.contains("vector.fresh.seal.blob_hex"));
        assertTrue(keys.contains("vector.fresh.sign.signature_der_hex"));
        assertTrue(keys.contains("vector.format.seal"));
    }

    @Test
    public void hkdfMatchesRfc5869Case1() throws Exception {
        byte[] okm = Hkdf.derive(Hex.fromHex(KnownAnswers.RFC5869_1_SALT), Hex.fromHex(KnownAnswers.RFC5869_1_IKM),
                Hex.fromHex(KnownAnswers.RFC5869_1_INFO), 42);
        assertEquals(KnownAnswers.RFC5869_1_OKM, Hex.hex(okm));
    }

    @Test
    public void hkdfEmptySaltEqualsZeroSalt() throws Exception {
        byte[] ikm = new byte[22];
        assertArrayEquals(Hkdf.derive(null, ikm, new byte[0], 42), Hkdf.derive(new byte[32], ikm, new byte[0], 42));
    }

    @Test
    public void sealedBlobLengthAndLayout() throws Exception {
        KeyPair kp = P256.generate(RANDOM);
        byte[] blob = SealedBox.seal((ECPublicKey) kp.getPublic(), "ctx", new byte[10], RANDOM);
        assertEquals(65 + 12 + 10 + 16, blob.length);
        assertEquals(4, blob[0]);
    }

    @Test
    public void sealingTwiceGivesDifferentBlobs() throws Exception {
        KeyPair kp = P256.generate(RANDOM);
        byte[] a = SealedBox.seal((ECPublicKey) kp.getPublic(), "ctx", new byte[4], RANDOM);
        byte[] b = SealedBox.seal((ECPublicKey) kp.getPublic(), "ctx", new byte[4], RANDOM);
        assertFalse(java.util.Arrays.equals(a, b));
    }

    @Test
    public void truncatedBlobIsRejected() throws Exception {
        KeyPair kp = P256.generate(RANDOM);
        assertThrows(GeneralSecurityException.class,
                () -> SealedBox.open((ECPrivateKey) kp.getPrivate(), "ctx", new byte[50]));
    }

    @Test
    public void pointEncodingRoundTrips() throws Exception {
        ECPublicKey pub = (ECPublicKey) P256.generate(RANDOM).getPublic();
        byte[] point = P256.encodePoint(pub);
        assertEquals(65, point.length);
        assertEquals(pub.getW(), P256.decodePoint(point).getW());
    }

    @Test
    public void decodePointRejectsCompressedForm() {
        byte[] bad = new byte[33];
        bad[0] = 2;
        assertThrows(GeneralSecurityException.class, () -> P256.decodePoint(bad));
    }

    @Test
    public void verifyTreatsGarbageAsNotVerified() throws Exception {
        ECPublicKey pub = (ECPublicKey) P256.generate(RANDOM).getPublic();
        assertFalse(CryptoHarness.verify(pub, "m".getBytes(StandardCharsets.UTF_8), new byte[] {1, 2, 3}));
    }

    @Test
    public void base64Variants() {
        assertEquals("", Hex.base64Url(new byte[0]));
        assertEquals("Zg", Hex.base64Url("f".getBytes(StandardCharsets.UTF_8)));
        assertEquals("Zm8", Hex.base64Url("fo".getBytes(StandardCharsets.UTF_8)));
        assertEquals("Zm9v", Hex.base64Url("foo".getBytes(StandardCharsets.UTF_8)));
        assertEquals("_-4", Hex.base64Url(new byte[] {(byte) 0xff, (byte) 0xee}));
        assertEquals("/+4=", Hex.base64(new byte[] {(byte) 0xff, (byte) 0xee}));
        assertEquals(43, Hex.base64Url(new byte[32]).length());
        assertNotNull(Hex.fromHex("00ff"));
        assertThrows(IllegalArgumentException.class, () -> Hex.fromHex("0"));
        assertThrows(IllegalArgumentException.class, () -> Hex.fromHex("zz"));
    }
}
