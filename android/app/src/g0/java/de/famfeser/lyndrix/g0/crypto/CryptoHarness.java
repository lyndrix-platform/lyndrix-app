package de.famfeser.lyndrix.g0.crypto;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;

/**
 * G0-7 crypto checks with platform primitives only (JCA: EC key generation, ECDH, HmacSHA256 for HKDF,
 * AES-GCM, SHA256withECDSA). The design allows the core's declared dependency (pycryptodome) on the
 * server side and leaves the phone side open; the platform APIs cover everything the design names, so no
 * library is added to the app.
 *
 * <p>Plain Java: the same code runs in the JVM unit tests (JDK provider) and on the phone (Android
 * providers). The checks are known-answer tests against vectors from a reference implementation, round
 * trips, and negative cases. The exported vectors let the server side be checked in the other direction.
 * RFC 8291 (Web Push encryption) is not part of this build; it belongs to the push receiver (G0-3).</p>
 */
public final class CryptoHarness {

    /** Outcome: ordered measurements and whether every check passed. */
    public static final class Result {
        public final List<Measurement> measurements = new ArrayList<>();
        public int failures;

        void check(String name, boolean ok, String detail) {
            measurements.add(new Measurement("check." + name, ok ? "ok" : "FAILED: " + detail));
            if (!ok) {
                failures++;
            }
        }

        void info(String key, String value) {
            measurements.add(new Measurement(key, value));
        }

        public boolean passed() {
            return failures == 0;
        }
    }

    private CryptoHarness() {
    }

    public static Result run(SecureRandom random) {
        Result r = new Result();
        try {
            providers(r);
            knownAnswers(r);
            roundTrips(r, random);
            exportVectors(r, random);
        } catch (GeneralSecurityException | RuntimeException e) {
            r.check("harness", false, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return r;
    }

    // ---------------------------------------------------------------------------------------------

    private static void providers(Result r) throws GeneralSecurityException {
        r.info("provider.keypair_ec", java.security.KeyPairGenerator.getInstance("EC").getProvider().getName());
        r.info("provider.ecdh", KeyAgreement.getInstance("ECDH").getProvider().getName());
        r.info("provider.aes_gcm", Cipher.getInstance("AES/GCM/NoPadding").getProvider().getName());
        r.info("provider.ecdsa", Signature.getInstance(PresenceStatements.SIGNATURE_ALGORITHM).getProvider().getName());
    }

    private static void knownAnswers(Result r) throws GeneralSecurityException {
        byte[] okm1 = Hkdf.derive(Hex.fromHex(KnownAnswers.RFC5869_1_SALT), Hex.fromHex(KnownAnswers.RFC5869_1_IKM),
                Hex.fromHex(KnownAnswers.RFC5869_1_INFO), 42);
        r.check("hkdf_rfc5869_case1", Hex.hex(okm1).equals(KnownAnswers.RFC5869_1_OKM), Hex.hex(okm1));
        byte[] okm3 = Hkdf.derive(null, Hex.fromHex(KnownAnswers.RFC5869_1_IKM), new byte[0], 42);
        r.check("hkdf_rfc5869_case3", Hex.hex(okm3).equals(KnownAnswers.RFC5869_3_OKM), Hex.hex(okm3));

        ECPrivateKey recipient = P256.privateFromScalar(new BigInteger(KnownAnswers.SEAL_RECIPIENT_D, 16));
        ECPublicKey recipientPub = publicFromXy(KnownAnswers.SEAL_RECIPIENT_X, KnownAnswers.SEAL_RECIPIENT_Y);
        byte[] plain = SealedBox.open(recipient, KnownAnswers.SEAL_CONTEXT, Hex.fromHex(KnownAnswers.SEAL_BLOB));
        r.check("seal_open_reference_blob",
                new String(plain, StandardCharsets.UTF_8).equals(KnownAnswers.SEAL_PLAINTEXT), "plaintext differs");

        ECPrivateKey ephPriv = P256.privateFromScalar(new BigInteger(KnownAnswers.SEAL_EPHEMERAL_D, 16));
        ECPublicKey ephPub = P256.decodePoint(Arrays.copyOfRange(Hex.fromHex(KnownAnswers.SEAL_BLOB), 0, 65));
        byte[] again = SealedBox.sealWith(new KeyPair(ephPub, ephPriv), Hex.fromHex(KnownAnswers.SEAL_NONCE),
                recipientPub, KnownAnswers.SEAL_CONTEXT, KnownAnswers.SEAL_PLAINTEXT.getBytes(StandardCharsets.UTF_8));
        r.check("seal_reproduces_reference_blob", Hex.hex(again).equals(KnownAnswers.SEAL_BLOB), Hex.hex(again));

        ECPublicKey signer = publicFromXy(KnownAnswers.SIG_PUBLIC_X, KnownAnswers.SIG_PUBLIC_Y);
        byte[] msg = KnownAnswers.SIG_MESSAGE.getBytes(StandardCharsets.UTF_8);
        r.check("ecdsa_verify_reference_signature", verify(signer, msg, Hex.fromHex(KnownAnswers.SIG_DER)),
                "reference signature rejected");
        r.check("ecdsa_reference_signature_other_message_rejected",
                !verify(signer, (KnownAnswers.SIG_MESSAGE + " ").getBytes(StandardCharsets.UTF_8),
                        Hex.fromHex(KnownAnswers.SIG_DER)), "accepted a changed message");

        byte[] stmt = PresenceStatements.decision("approval", "c1", "n", "h", "approve");
        r.check("jcs_decision_statement", new String(stmt, StandardCharsets.UTF_8).equals(KnownAnswers.SIG_MESSAGE),
                new String(stmt, StandardCharsets.UTF_8));
    }

    private static void roundTrips(Result r, SecureRandom random) throws GeneralSecurityException {
        KeyPair recipient = P256.generate(random);
        ECPublicKey pub = (ECPublicKey) recipient.getPublic();
        ECPrivateKey priv = (ECPrivateKey) recipient.getPrivate();
        byte[] plain = "{\"value\":42}".getBytes(StandardCharsets.UTF_8);

        for (String ctx : new String[] {"request-3f2b7c1e-0000-4000-8000-00000000aaaa",
                "sub-3f2b7c1e-0000-4000-8000-00000000bbbb"}) {
            byte[] blob = SealedBox.seal(pub, ctx, plain, random);
            boolean ok = Arrays.equals(plain, SealedBox.open(priv, ctx, blob))
                    && blob.length == 65 + 12 + plain.length + 16;
            r.check("seal_roundtrip_" + (ctx.startsWith("sub") ? "report" : "request"), ok, "mismatch");
        }

        String ctx = "sub-1";
        byte[] blob = SealedBox.seal(pub, ctx, plain, random);
        byte[] flipped = blob.clone();
        flipped[flipped.length - 1] ^= 1;
        r.check("seal_tampered_ciphertext_rejected", opens(priv, ctx, flipped) == null, "tampered blob opened");
        r.check("seal_wrong_context_rejected", opens(priv, "sub-2", blob) == null, "other context opened");
        r.check("seal_wrong_key_rejected", opens((ECPrivateKey) P256.generate(random).getPrivate(), ctx, blob) == null,
                "other key opened");

        KeyPair signer = P256.generate(random);
        byte[] msg = PresenceStatements.decision("approval", "id-1", Hex.base64Url(new byte[32]),
                PresenceStatements.approvalPayloadHash("a-1", "h-1"), "approve");
        byte[] der = sign((ECPrivateKey) signer.getPrivate(), msg);
        r.check("ecdsa_software_sign_verify", verify((ECPublicKey) signer.getPublic(), msg, der), "own signature rejected");
        r.check("ecdsa_software_changed_decision_rejected",
                !verify((ECPublicKey) signer.getPublic(), PresenceStatements.decision("approval", "id-1",
                        Hex.base64Url(new byte[32]), PresenceStatements.approvalPayloadHash("a-1", "h-1"), "deny"),
                        der), "signature valid for another decision");
    }

    /** Vectors for the server side: a fresh sealed blob for the fixed throwaway recipient, a fresh signature. */
    private static void exportVectors(Result r, SecureRandom random) throws GeneralSecurityException {
        r.info("vector.fixed.seal.recipient_public_x_hex", KnownAnswers.SEAL_RECIPIENT_X);
        r.info("vector.fixed.seal.recipient_public_y_hex", KnownAnswers.SEAL_RECIPIENT_Y);
        r.info("vector.note.private_keys",
                "no private key is exported. The fixed recipient's private scalar is the published test constant "
                        + "SEAL_RECIPIENT_D in KnownAnswers.java of this repository (throwaway test key, protects nothing); "
                        + "the fresh sealed blob below is sealed to that same recipient, so the server side opens it with it");
        r.info("vector.fixed.seal.context", KnownAnswers.SEAL_CONTEXT);
        r.info("vector.fixed.seal.blob_hex", KnownAnswers.SEAL_BLOB);
        r.info("vector.fixed.seal.expected_plaintext", KnownAnswers.SEAL_PLAINTEXT);
        r.info("vector.fixed.sign.public_x_hex", KnownAnswers.SIG_PUBLIC_X);
        r.info("vector.fixed.sign.public_y_hex", KnownAnswers.SIG_PUBLIC_Y);
        r.info("vector.fixed.sign.message", KnownAnswers.SIG_MESSAGE);
        r.info("vector.fixed.sign.signature_der_hex", KnownAnswers.SIG_DER);
        r.info("vector.format.seal",
                "blob = ephemeral public key (65 B, 0x04||X||Y) || nonce (12 B) || AES-256-GCM ciphertext || tag (16 B); "
                        + "key = HKDF-SHA-256(salt = empty, ikm = ECDH x-coordinate, info = \"" + SealedBox.INFO_PREFIX
                        + "\" + context, L = 32); AAD = context (UTF-8)");
        r.info("vector.format.context",
                "the AAD and HKDF context string is \"request-<request id>\" for a request and \"sub-<subscription id>\" "
                        + "for a report; the design names only the request id and the subscription id, the prefixes are this "
                        + "harness's choice");
        r.info("vector.format.signature",
                "SHA256withECDSA, ASN.1 DER (not raw r||s), over the UTF-8 JCS (RFC 8785) statement");

        ECPublicKey recipientPub = publicFromXy(KnownAnswers.SEAL_RECIPIENT_X, KnownAnswers.SEAL_RECIPIENT_Y);
        String context = "request-" + Hex.hex(randomBytes(random, 8));
        byte[] plain = ("{\"g0\":\"" + Hex.hex(randomBytes(random, 4)) + "\"}").getBytes(StandardCharsets.UTF_8);
        byte[] blob = SealedBox.seal(recipientPub, context, plain, random);
        r.info("vector.fresh.seal.recipient", "the fixed recipient above (fresh ephemeral key and nonce per run)");
        r.info("vector.fresh.seal.context", context);
        r.info("vector.fresh.seal.plaintext", new String(plain, StandardCharsets.UTF_8));
        r.info("vector.fresh.seal.blob_hex", Hex.hex(blob));

        KeyPair signer = P256.generate(random);
        String nonce = Hex.base64Url(randomBytes(random, 32));
        String payloadHash = PresenceStatements.approvalPayloadHash("approval-1", "hash-1");
        byte[] stmt = PresenceStatements.decision("approval", "challenge-1", nonce, payloadHash, "approve");
        r.info("vector.fresh.sign.public_point_hex", Hex.hex(P256.encodePoint((ECPublicKey) signer.getPublic())));
        r.info("vector.fresh.sign.public_spki_base64", Hex.base64(signer.getPublic().getEncoded()));
        r.info("vector.fresh.sign.approval_payload_hash", payloadHash);
        r.info("vector.fresh.sign.statement_utf8", new String(stmt, StandardCharsets.UTF_8));
        r.info("vector.fresh.sign.statement_hex", Hex.hex(stmt));
        r.info("vector.fresh.sign.signature_der_hex", Hex.hex(sign((ECPrivateKey) signer.getPrivate(), stmt)));
    }

    // ---------------------------------------------------------------------------------------------

    private static ECPublicKey publicFromXy(String xHex, String yHex) throws GeneralSecurityException {
        ECPoint w = new ECPoint(new BigInteger(xHex, 16), new BigInteger(yHex, 16));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(w, P256.params()));
    }

    private static byte[] opens(ECPrivateKey key, String ctx, byte[] blob) {
        try {
            return SealedBox.open(key, ctx, blob);
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    static byte[] sign(ECPrivateKey key, byte[] message) throws GeneralSecurityException {
        Signature s = Signature.getInstance(PresenceStatements.SIGNATURE_ALGORITHM);
        s.initSign(key);
        s.update(message);
        return s.sign();
    }

    /** Verifies a DER signature; any malformed input counts as "not verified". */
    public static boolean verify(ECPublicKey key, byte[] message, byte[] der) {
        try {
            Signature s = Signature.getInstance(PresenceStatements.SIGNATURE_ALGORITHM);
            s.initVerify(key);
            s.update(message);
            return s.verify(der);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static byte[] randomBytes(SecureRandom random, int n) {
        byte[] b = new byte[n];
        random.nextBytes(b);
        return b;
    }
}
