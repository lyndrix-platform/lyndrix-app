package de.famfeser.lyndrix.g0.crypto;

import java.util.Arrays;

/**
 * The leading fields of the Android key attestation extension (OID 1.3.6.1.4.1.11129.2.1.17),
 * enough for G0-13: versions, security levels and the challenge. Reads DER with a tiny reader; it does
 * not validate the certificate chain and does not read the authorisation lists.
 *
 * <pre>
 * KeyDescription ::= SEQUENCE {
 *   attestationVersion INTEGER, attestationSecurityLevel ENUMERATED,
 *   keyMintVersion INTEGER, keyMintSecurityLevel ENUMERATED,
 *   attestationChallenge OCTET STRING, uniqueId OCTET STRING, ... }
 * </pre>
 */
public final class AttestationRecord {

    public static final String OID = "1.3.6.1.4.1.11129.2.1.17";

    public final int attestationVersion;
    public final int attestationSecurityLevel;
    public final int keyMintVersion;
    public final int keyMintSecurityLevel;
    public final byte[] challenge;

    private AttestationRecord(int av, int asl, int kv, int ksl, byte[] challenge) {
        this.attestationVersion = av;
        this.attestationSecurityLevel = asl;
        this.keyMintVersion = kv;
        this.keyMintSecurityLevel = ksl;
        this.challenge = challenge;
    }

    /** Name of an attestation security level value (0, 1, 2). */
    public static String levelName(int level) {
        switch (level) {
            case 0:
                return "Software";
            case 1:
                return "TrustedEnvironment";
            case 2:
                return "StrongBox";
            default:
                return "unknown(" + level + ")";
        }
    }

    /**
     * @param extensionValue the bytes {@code X509Certificate.getExtensionValue(OID)} returns: a DER
     *                       OCTET STRING that wraps the extension's own DER value
     * @throws IllegalArgumentException when the bytes are not a well-formed key description
     */
    public static AttestationRecord parse(byte[] extensionValue) {
        byte[] inner = unwrap(extensionValue, 0x04);
        byte[] seq = unwrap(inner, 0x30);
        int[] pos = {0};
        int av = readInt(seq, pos, 0x02);
        int asl = readInt(seq, pos, 0x0a);
        int kv = readInt(seq, pos, 0x02);
        int ksl = readInt(seq, pos, 0x0a);
        byte[] ch = readBytes(seq, pos, 0x04);
        return new AttestationRecord(av, asl, kv, ksl, ch);
    }

    public boolean challengeEquals(byte[] expected) {
        return Arrays.equals(challenge, expected);
    }

    // --- DER reading -----------------------------------------------------------------------------

    /** Reads one TLV that must have the given tag and spans the whole input; returns its value. */
    private static byte[] unwrap(byte[] der, int tag) {
        int[] pos = {0};
        byte[] v = readBytes(der, pos, tag);
        if (pos[0] != der.length) {
            throw new IllegalArgumentException("trailing bytes after TLV");
        }
        return v;
    }

    private static int readInt(byte[] der, int[] pos, int tag) {
        byte[] v = readBytes(der, pos, tag);
        if (v.length == 0 || v.length > 4) {
            throw new IllegalArgumentException("integer length " + v.length);
        }
        int n = 0;
        for (byte b : v) {
            n = (n << 8) | (b & 0xff);
        }
        return n;
    }

    private static byte[] readBytes(byte[] der, int[] pos, int tag) {
        int p = pos[0];
        if (p + 2 > der.length || (der[p] & 0xff) != tag) {
            throw new IllegalArgumentException("expected tag 0x" + Integer.toHexString(tag) + " at " + p);
        }
        int len = der[p + 1] & 0xff;
        int start = p + 2;
        if (len >= 0x80) {
            int n = len & 0x7f;
            if (n < 1 || n > 3 || start + n > der.length) {
                throw new IllegalArgumentException("bad length encoding");
            }
            len = 0;
            for (int i = 0; i < n; i++) {
                len = (len << 8) | (der[start + i] & 0xff);
            }
            start += n;
        }
        if (len < 0 || start + len > der.length) {
            throw new IllegalArgumentException("length beyond input");
        }
        pos[0] = start + len;
        return Arrays.copyOfRange(der, start, start + len);
    }
}
