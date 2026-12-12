package de.famfeser.lyndrix.g0.crypto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import org.junit.Test;

public class AttestationRecordTest {

    private static byte[] tlv(int tag, byte[] value) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(tag);
        if (value.length < 0x80) {
            o.write(value.length);
        } else {
            o.write(0x82);
            o.write(value.length >> 8);
            o.write(value.length & 0xff);
        }
        o.write(value, 0, value.length);
        return o.toByteArray();
    }

    private static byte[] cat(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) {
            o.write(p, 0, p.length);
        }
        return o.toByteArray();
    }

    private static byte[] extension(int av, int asl, int kv, int ksl, byte[] challenge) {
        byte[] seq = tlv(0x30, cat(tlv(0x02, new byte[] {(byte) av}), tlv(0x0a, new byte[] {(byte) asl}),
                tlv(0x02, new byte[] {0x01, (byte) kv}), tlv(0x0a, new byte[] {(byte) ksl}),
                tlv(0x04, challenge), tlv(0x04, new byte[0]), tlv(0x30, new byte[0]), tlv(0x30, new byte[0])));
        return tlv(0x04, seq);
    }

    @Test
    public void parsesVersionsLevelsAndChallenge() {
        byte[] challenge = new byte[200]; // forces the long length form
        challenge[0] = 7;
        AttestationRecord r = AttestationRecord.parse(extension(4, 2, 0x04, 1, challenge));
        assertEquals(4, r.attestationVersion);
        assertEquals(2, r.attestationSecurityLevel);
        assertEquals(0x104, r.keyMintVersion);
        assertEquals(1, r.keyMintSecurityLevel);
        assertTrue(r.challengeEquals(challenge));
        challenge[1] = 1;
        assertFalse(r.challengeEquals(challenge));
    }

    @Test
    public void namesLevels() {
        assertEquals("Software", AttestationRecord.levelName(0));
        assertEquals("TrustedEnvironment", AttestationRecord.levelName(1));
        assertEquals("StrongBox", AttestationRecord.levelName(2));
        assertEquals("unknown(9)", AttestationRecord.levelName(9));
    }

    @Test
    public void rejectsMalformedInput() {
        assertThrows(IllegalArgumentException.class, () -> AttestationRecord.parse(new byte[] {1, 2, 3}));
        byte[] good = extension(3, 1, 4, 1, new byte[4]);
        byte[] truncated = java.util.Arrays.copyOf(good, good.length - 3);
        assertThrows(IllegalArgumentException.class, () -> AttestationRecord.parse(truncated));
    }
}
