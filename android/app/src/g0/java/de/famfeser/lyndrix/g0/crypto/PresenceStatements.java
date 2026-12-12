package de.famfeser.lyndrix.g0.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The exact byte strings the presence key signs or hashes, as written in the design
 * (device-bridge section 5.3 and 5.3 "presence", ADR-0014). Each is the RFC 8785 canonical form of a
 * flat JSON object of strings, encoded as UTF-8. The signature algorithm is SHA256withECDSA over
 * P-256; Android emits it ASN.1 DER encoded (a server must accept DER, not raw r||s).
 */
public final class PresenceStatements {

    /** Signature algorithm name of the platform provider; the server verifies ECDSA P-256 with SHA-256. */
    public static final String SIGNATURE_ALGORITHM = "SHA256withECDSA";

    private PresenceStatements() {
    }

    /**
     * Statement signed for a decision: JCS of {purpose, challenge_id, nonce, payload_hash, decision}.
     * {@code decision} is one of approve, deny, confirm (the core rebuilds the same bytes).
     */
    public static byte[] decision(String purpose, String challengeId, String nonce, String payloadHash,
                                  String decision) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("purpose", purpose);
        m.put("challenge_id", challengeId);
        m.put("nonce", nonce);
        m.put("payload_hash", payloadHash);
        m.put("decision", decision);
        return Jcs.canonicalBytes(m);
    }

    /** Proof for PUT /self/presence-key: JCS of {purpose:"presence_key_registration", device_id, presence_pub}. */
    public static byte[] registrationProof(String deviceId, String presencePub) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("purpose", "presence_key_registration");
        m.put("device_id", deviceId);
        m.put("presence_pub", presencePub);
        return Jcs.canonicalBytes(m);
    }

    /**
     * Challenge payload hash of an approval: lower-case hex SHA-256 over JCS of {approval_id,
     * approval_hash} (64 characters, the width of the design's {@code payload_hash} column).
     */
    public static String approvalPayloadHash(String approvalId, String approvalHash) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("approval_id", approvalId);
        m.put("approval_hash", approvalHash);
        return sha256Hex(Jcs.canonicalBytes(m));
    }

    /** Payload hash of a key replacement or co-signature: SHA-256 over JCS of {device_id, presence_pub}. */
    public static String keyPayloadHash(String deviceId, String presencePub) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("device_id", deviceId);
        m.put("presence_pub", presencePub);
        return sha256Hex(Jcs.canonicalBytes(m));
    }

    public static String sha256Hex(byte[] data) {
        try {
            return Hex.hex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 missing", e);
        }
    }
}
