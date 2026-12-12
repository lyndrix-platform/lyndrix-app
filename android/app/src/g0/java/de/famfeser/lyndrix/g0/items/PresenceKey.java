package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.security.keystore.StrongBoxUnavailableException;
import androidx.annotation.RequiresApi;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;
import de.famfeser.lyndrix.g0.crypto.CryptoHarness;
import de.famfeser.lyndrix.g0.crypto.Hex;
import de.famfeser.lyndrix.g0.crypto.P256;
import de.famfeser.lyndrix.g0.crypto.PresenceAssessment;
import de.famfeser.lyndrix.g0.crypto.PresenceStatements;
import de.famfeser.lyndrix.g0.crypto.UnauthenticatedUse;
import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The G0-13 key: an EC P-256 signing key in the Android keystore that needs a user authentication for
 * every use (biometric strong or device credential, no validity window), StrongBox when the phone has
 * it, with an attestation challenge. Everything here is a test of the platform; none of it is product
 * code, and the key never leaves the keystore.
 */
final class PresenceKey {

    static final String ALIAS = "g0_presence_key";
    static final String PROVIDER = "AndroidKeyStore";
    static final int AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL;

    /** Layout of what is signed, recorded in the report next to the real bytes. */
    static final String LAYOUT = "UTF-8 bytes of the RFC 8785 canonical JSON object "
            + "{\"challenge_id\",\"decision\",\"nonce\",\"payload_hash\",\"purpose\"} (keys sorted, no white space, "
            + "all values strings); payload_hash = lower-case hex SHA-256 of the canonical bytes of "
            + "{\"approval_hash\",\"approval_id\"}; signature = SHA256withECDSA, ASN.1 DER";

    private PresenceKey() {
    }

    static KeyStore keyStore() throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance(PROVIDER);
        ks.load(null);
        return ks;
    }

    // --- environment -----------------------------------------------------------------------------

    static List<Measurement> environment(Context ctx) {
        List<Measurement> out = new ArrayList<>();
        out.add(new Measurement("env.api_level", String.valueOf(Build.VERSION.SDK_INT)));
        android.app.KeyguardManager km = (android.app.KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
        out.add(new Measurement("env.screen_lock_set", String.valueOf(km != null && km.isDeviceSecure())));
        out.add(new Measurement("env.strongbox_feature",
                String.valueOf(ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE))));
        BiometricManager bm = BiometricManager.from(ctx);
        out.add(new Measurement("env.can_authenticate.biometric_strong",
                canName(bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG))));
        out.add(new Measurement("env.can_authenticate.device_credential",
                canName(bm.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL))));
        out.add(new Measurement("env.can_authenticate.strong_or_credential", canName(bm.canAuthenticate(AUTHENTICATORS))));
        return out;
    }

    private static String canName(int code) {
        switch (code) {
            case BiometricManager.BIOMETRIC_SUCCESS:
                return "success";
            case BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED:
                return "none enrolled";
            case BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE:
                return "no hardware";
            case BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE:
                return "hardware unavailable";
            case BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED:
                return "security update required";
            case BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED:
                return "unsupported";
            default:
                return "status " + code;
        }
    }

    // --- key generation --------------------------------------------------------------------------

    /** Generates the key; the returned measurements say what was asked for and what the phone gave. */
    static List<Measurement> generate(Context ctx) {
        List<Measurement> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT < 30) {
            out.add(new Measurement("key.generated", "false"));
            out.add(new Measurement("key.error", "per-use authentication with credential needs API 30"));
            return out;
        }
        return generateApi30(ctx, out);
    }

    @RequiresApi(30)
    private static List<Measurement> generateApi30(Context ctx, List<Measurement> out) {
        byte[] challenge = new byte[32];
        new SecureRandom().nextBytes(challenge);
        boolean hasStrongBox = ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE);
        // Attempts in order of preference: StrongBox + attestation, TEE + attestation, TEE without.
        boolean[][] attempts = hasStrongBox
                ? new boolean[][] {{true, true}, {false, true}, {false, false}}
                : new boolean[][] {{false, true}, {false, false}};
        try {
            KeyStore ks = keyStore();
            if (ks.containsAlias(ALIAS)) {
                ks.deleteEntry(ALIAS);
            }
        } catch (GeneralSecurityException | IOException e) {
            out.add(new Measurement("key.delete_old_error", e.toString()));
        }
        int n = 0;
        for (boolean[] a : attempts) {
            n++;
            String label = "StrongBox=" + a[0] + ", attestation=" + a[1];
            try {
                KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setUserAuthenticationRequired(true)
                        // ADR-0014 leaves this open "depending on G0-13": set explicitly (it is also the platform
                        // default) so the report says what was asked. The "false" variant is not tested here.
                        .setInvalidatedByBiometricEnrollment(true)
                        // Timeout 0: every use needs its own authentication, no validity window.
                        .setUserAuthenticationParameters(0,
                                KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL);
                if (a[1]) {
                    b.setAttestationChallenge(challenge);
                }
                if (a[0]) {
                    b.setIsStrongBoxBacked(true);
                }
                KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER);
                g.initialize(b.build());
                long t0 = SystemClock.elapsedRealtime();
                g.generateKeyPair();
                out.add(new Measurement("key.generated", "true"));
                out.add(new Measurement("key.generation_ms", String.valueOf(SystemClock.elapsedRealtime() - t0)));
                out.add(new Measurement("key.generation_attempt_that_worked", n + " (" + label + ")"));
                out.add(new Measurement("key.strongbox_requested_and_granted", String.valueOf(a[0])));
                out.add(new Measurement("attestation.challenge_requested", String.valueOf(a[1])));
                out.add(new Measurement("attestation.challenge_hex", a[1] ? Hex.hex(challenge) : ""));
                out.addAll(keyInfo());
                return out;
            } catch (StrongBoxUnavailableException e) {
                out.add(new Measurement("key.generation_attempt_" + n + "_failed", label + ": StrongBoxUnavailableException"));
            } catch (GeneralSecurityException | RuntimeException e) {
                out.add(new Measurement("key.generation_attempt_" + n + "_failed",
                        label + ": " + e.getClass().getSimpleName() + ": " + e.getMessage()));
            }
        }
        out.add(new Measurement("key.generated", "false"));
        return out;
    }

    /** What the keystore says about the key it created. */
    static List<Measurement> keyInfo() {
        List<Measurement> out = new ArrayList<>();
        try {
            PrivateKey pk = (PrivateKey) keyStore().getKey(ALIAS, null);
            KeyInfo info = KeyFactory.getInstance(pk.getAlgorithm(), PROVIDER).getKeySpec(pk, KeyInfo.class);
            out.add(new Measurement("keyinfo.user_authentication_required", String.valueOf(info.isUserAuthenticationRequired())));
            out.add(new Measurement("keyinfo.authentication_enforced_by_secure_hardware",
                    String.valueOf(info.isUserAuthenticationRequirementEnforcedBySecureHardware())));
            out.add(new Measurement("keyinfo.validity_duration_seconds",
                    String.valueOf(info.getUserAuthenticationValidityDurationSeconds())));
            if (Build.VERSION.SDK_INT >= 24) {
                out.add(new Measurement("keyinfo.invalidated_by_biometric_enrollment",
                        info.isInvalidatedByBiometricEnrollment() + " (the setting as requested; what the phone does "
                                + "after a new fingerprint is the key_check lines)"));
            }
            if (Build.VERSION.SDK_INT >= 30) {
                out.add(new Measurement("keyinfo.authentication_type_mask", String.valueOf(info.getUserAuthenticationType())
                        + " (1 = device credential, 2 = biometric)"));
            }
            if (Build.VERSION.SDK_INT >= 31) {
                String level = securityLevelName(info.getSecurityLevel());
                out.add(new Measurement("keyinfo.security_level", level));
                out.add(new Measurement("key.hardware_backing", backingName(level)));
            } else {
                out.add(new Measurement("keyinfo.inside_secure_hardware", String.valueOf(info.isInsideSecureHardware())));
                out.add(new Measurement("key.hardware_backing", info.isInsideSecureHardware()
                        ? "hardware-backed; " + PresenceAssessment.BACKING_UNDISTINGUISHABLE : "SOFTWARE"));
            }
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            out.add(new Measurement("keyinfo.error", e.toString()));
        }
        return out;
    }

    private static String backingName(String level) {
        switch (level) {
            case "STRONGBOX":
                return "StrongBox";
            case "TRUSTED_ENVIRONMENT":
                return "TEE (trusted execution environment, not StrongBox)";
            case "SOFTWARE":
                return "SOFTWARE";
            default:
                return level;
        }
    }

    private static String securityLevelName(int level) {
        switch (level) {
            case KeyProperties.SECURITY_LEVEL_SOFTWARE:
                return "SOFTWARE";
            case KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT:
                return "TRUSTED_ENVIRONMENT";
            case KeyProperties.SECURITY_LEVEL_STRONGBOX:
                return "STRONGBOX";
            default:
                return "UNKNOWN(" + level + ")";
        }
    }

    // --- signing ---------------------------------------------------------------------------------

    /** A fresh test statement in the design's layout. */
    static final class Statement {
        final String challengeId = UUID.randomUUID().toString();
        final String nonce;
        final String approvalId = "g0-approval-" + UUID.randomUUID();
        final String approvalHash;
        final String payloadHash;
        final String decision;
        final byte[] bytes;

        Statement(SecureRandom random, String decision) {
            byte[] n = new byte[32];
            random.nextBytes(n);
            nonce = Hex.base64Url(n);
            byte[] h = new byte[16];
            random.nextBytes(h);
            approvalHash = Hex.hex(h);
            payloadHash = PresenceStatements.approvalPayloadHash(approvalId, approvalHash);
            this.decision = decision;
            bytes = PresenceStatements.decision("approval", challengeId, nonce, payloadHash, decision);
        }

        Statement withDecision(String other) {
            return new Statement(this, other);
        }

        private Statement(Statement base, String decision) {
            this.nonce = base.nonce;
            this.approvalHash = base.approvalHash;
            this.payloadHash = base.payloadHash;
            this.decision = decision;
            bytes = PresenceStatements.decision("approval", base.challengeId, nonce, payloadHash, decision);
        }

        String utf8() {
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    /** Opens a signing operation. Throws KeyPermanentlyInvalidatedException when the platform invalidated the key. */
    static Signature initSign() throws GeneralSecurityException, IOException {
        PrivateKey key = (PrivateKey) keyStore().getKey(ALIAS, null);
        if (key == null) {
            throw new GeneralSecurityException("no key under alias " + ALIAS);
        }
        Signature s = Signature.getInstance(PresenceStatements.SIGNATURE_ALGORITHM);
        s.initSign(key);
        return s;
    }

    static ECPublicKey publicKey() throws GeneralSecurityException, IOException {
        Certificate c = keyStore().getCertificate(ALIAS);
        if (c == null) {
            throw new GeneralSecurityException("no certificate for " + ALIAS);
        }
        return (ECPublicKey) c.getPublicKey();
    }

    /** Result of a signing attempt (through the prompt or without it). */
    static final class SignOutcome {
        boolean signed;
        String failure = "";
        String authenticationType = "";
        long promptToResultMs;
        int rejectedAttempts;
        byte[] signature = new byte[0];
        boolean verified;
        boolean otherDecisionRejected;
        String secondUseWithoutPrompt = "";
        /** Second use right after an authentication; REFUSED_NOT_AUTHENTICATED is the expected value. */
        UnauthenticatedUse.Outcome secondUse = UnauthenticatedUse.Outcome.INCONCLUSIVE;
        /** Result of the attempt without any authentication (signWithoutAuthentication only). */
        UnauthenticatedUse.Outcome unauth = UnauthenticatedUse.Outcome.INCONCLUSIVE;
        String exceptionClass = "";
        String exceptionMessage = "";
    }

    interface SignCallback {
        void done(Statement statement, SignOutcome outcome);
    }

    /** Signs a fresh statement after a BiometricPrompt that carries the signature as CryptoObject. */
    static void signWithPrompt(FragmentActivity activity, String title, SignCallback callback) {
        Statement st = new Statement(new SecureRandom(), "approve");
        SignOutcome out = new SignOutcome();
        Signature signature;
        try {
            signature = initSign();
        } catch (KeyPermanentlyInvalidatedException e) {
            out.failure = "KeyPermanentlyInvalidatedException at initSign";
            callback.done(st, out);
            return;
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            out.failure = "initSign: " + e.getClass().getSimpleName() + ": " + e.getMessage();
            callback.done(st, out);
            return;
        }
        long t0 = SystemClock.elapsedRealtime();
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle("G0-13 test statement; nothing is sent anywhere")
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build();
        BiometricPrompt prompt = new BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        out.promptToResultMs = SystemClock.elapsedRealtime() - t0;
                        out.authenticationType = typeName(result.getAuthenticationType());
                        try {
                            Signature s = result.getCryptoObject().getSignature();
                            s.update(st.bytes);
                            out.signature = s.sign();
                            out.signed = true;
                            ECPublicKey pub = publicKey();
                            out.verified = CryptoHarness.verify(pub, st.bytes, out.signature);
                            out.otherDecisionRejected = !CryptoHarness.verify(pub, st.withDecision("deny").bytes, out.signature);
                        } catch (GeneralSecurityException | IOException | RuntimeException e) {
                            out.failure = "sign after authentication: " + e.getClass().getSimpleName() + ": " + e.getMessage();
                        }
                        // The authentication is spent: a second use right away must be refused.
                        SignOutcome again = signWithoutAuthentication(st);
                        out.secondUse = again.unauth;
                        out.secondUseWithoutPrompt = again.signed ? "SIGNED without a prompt (unexpected)" : again.failure;
                        callback.done(st, out);
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        out.promptToResultMs = SystemClock.elapsedRealtime() - t0;
                        out.failure = "prompt error " + errorCode + ": " + errString;
                        callback.done(st, out);
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        out.rejectedAttempts++;
                    }
                });
        prompt.authenticate(info, new BiometricPrompt.CryptoObject(signature));
    }

    private static String typeName(int type) {
        switch (type) {
            case BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC:
                return "BIOMETRIC";
            case BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL:
                return "DEVICE_CREDENTIAL";
            default:
                return "UNKNOWN(" + type + ")";
        }
    }

    /**
     * Why the key cannot serve as the subject of the negative test, or null when it can: the alias must
     * exist, the key must be readable and it must really require user authentication. Only then does a
     * refusal mean anything.
     */
    static String keyNotReady() {
        try {
            KeyStore ks = keyStore();
            if (!ks.containsAlias(ALIAS)) {
                return "no key under alias " + ALIAS + " (generate it first)";
            }
            PrivateKey pk = (PrivateKey) ks.getKey(ALIAS, null);
            if (pk == null) {
                return "key not readable";
            }
            KeyInfo info = KeyFactory.getInstance(pk.getAlgorithm(), PROVIDER).getKeySpec(pk, KeyInfo.class);
            if (!info.isUserAuthenticationRequired()) {
                return "the key does not require user authentication";
            }
            return null;
        } catch (KeyPermanentlyInvalidatedException e) {
            return "key permanently invalidated: generate it again";
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            return "key check failed: " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    /**
     * Tries to sign with no authentication at all; the design needs this to be refused because the user
     * is not authenticated. Any other failure (no key, invalidated key, provider error) is "inconclusive".
     */
    static SignOutcome signWithoutAuthentication(Statement st) {
        SignOutcome out = new SignOutcome();
        String notReady = keyNotReady();
        if (notReady != null) {
            out.unauth = UnauthenticatedUse.Outcome.INCONCLUSIVE;
            out.failure = "inconclusive, no valid key: " + notReady;
            return out;
        }
        try {
            Signature s = initSign();
            s.update(st.bytes);
            out.signature = s.sign();
            out.signed = true;
            out.unauth = UnauthenticatedUse.Outcome.SIGNED;
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            out.exceptionClass = e.getClass().getName();
            out.exceptionMessage = String.valueOf(e.getMessage());
            out.unauth = UnauthenticatedUse.classify(e);
            out.failure = (out.unauth == UnauthenticatedUse.Outcome.REFUSED_NOT_AUTHENTICATED
                    ? "refused, user not authenticated: " : "inconclusive, refused for another reason: ")
                    + out.exceptionClass + ": " + out.exceptionMessage;
        }
        return out;
    }

    /** One-line state of the key, for the checks after a fingerprint was added or the lock removed. */
    static String checkKeyState() {
        StringBuilder sb = new StringBuilder();
        try {
            KeyStore ks = keyStore();
            boolean present = ks.containsAlias(ALIAS);
            sb.append("alias present: ").append(present);
            if (present) {
                try {
                    initSign();
                    sb.append("; initSign ok (key usable, a prompt is still needed)");
                } catch (KeyPermanentlyInvalidatedException e) {
                    sb.append("; KeyPermanentlyInvalidatedException at initSign");
                } catch (GeneralSecurityException | RuntimeException e) {
                    sb.append("; initSign failed: ").append(e.getClass().getName()).append(": ").append(e.getMessage());
                }
            }
        } catch (GeneralSecurityException | IOException e) {
            sb.append("keystore error: ").append(e);
        }
        return sb.toString();
    }

    /** Turns a prompt result into report measurements under the given prefix. */
    static List<Measurement> describe(String prefix, Statement st, SignOutcome o) {
        List<Measurement> m = new ArrayList<>();
        m.add(new Measurement(prefix + "signed", String.valueOf(o.signed)));
        if (!o.failure.isEmpty()) {
            m.add(new Measurement(prefix + "failure", o.failure));
        }
        m.add(new Measurement(prefix + "authentication_type", o.authenticationType));
        m.add(new Measurement(prefix + "prompt_to_result_ms", String.valueOf(o.promptToResultMs)));
        m.add(new Measurement(prefix + "rejected_attempts", String.valueOf(o.rejectedAttempts)));
        if (o.signed) {
            m.add(new Measurement(prefix + "verified", String.valueOf(o.verified)));
            m.add(new Measurement(prefix + "other_decision_rejected", String.valueOf(o.otherDecisionRejected)));
            m.add(new Measurement(prefix + "signed_layout", LAYOUT));
            m.add(new Measurement(prefix + "challenge_id", st.challengeId));
            m.add(new Measurement(prefix + "nonce", st.nonce));
            m.add(new Measurement(prefix + "payload_hash", st.payloadHash));
            m.add(new Measurement(prefix + "approval_id", st.approvalId));
            m.add(new Measurement(prefix + "approval_hash", st.approvalHash));
            m.add(new Measurement(prefix + "statement_utf8", st.utf8()));
            m.add(new Measurement(prefix + "statement_hex", Hex.hex(st.bytes)));
            m.add(new Measurement(prefix + "signature_der_hex", Hex.hex(o.signature)));
            m.add(new Measurement(prefix + "signature_length_bytes", String.valueOf(o.signature.length)));
            try {
                m.add(new Measurement(prefix + "public_point_hex", Hex.hex(P256.encodePoint(publicKey()))));
            } catch (GeneralSecurityException | IOException e) {
                m.add(new Measurement(prefix + "public_point_hex", "unavailable: " + e));
            }
            m.add(new Measurement(prefix + "second_use_without_prompt", o.secondUseWithoutPrompt));
            m.add(new Measurement(prefix + "second_use_refused", o.secondUse.value()));
        }
        return m;
    }
}
