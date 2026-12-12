package de.famfeser.lyndrix.g0.items;

import android.Manifest;
import android.os.Build;
import androidx.fragment.app.FragmentActivity;
import de.famfeser.lyndrix.g0.crypto.AttestationRecord;
import de.famfeser.lyndrix.g0.crypto.Hex;
import de.famfeser.lyndrix.g0.crypto.PresenceAssessment;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Suggestions;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * G0-13: keystore key with per-use user authentication (ADR on user-presence confirmation). The screen
 * runs the checks the app can run alone; adding a fingerprint or removing the screen lock needs the
 * phone's settings, so the tester does that and uses "Check the key" afterwards.
 */
final class Presence13Item extends G0Item {

    private static final long NOTIFICATION_DELAY_MS = 20_000;

    Presence13Item() {
        super("G0-13", "Keystore key with per-use user authentication");
    }

    @Override
    public String description() {
        return "Design (ADR-0014): an EC P-256 signing key in the Android keystore that needs a user authentication "
                + "for every use (biometric strong or device credential, no validity window), signed through "
                + "BiometricPrompt with a CryptoObject; the prompt must open from a notification action, also "
                + "while the phone is locked; record what happens when a fingerprint is added or the screen lock "
                + "removed, whether StrongBox is used, and the attestation chain.\n\n"
                + "Pass needs all of: a hardware-backed key (TEE or StrongBox, recorded which) whose per-use "
                + "authentication is enforced by the hardware; an attestation chain of at least two certificates "
                + "with the challenge echoed; signing without authentication refused BECAUSE the user is not "
                + "authenticated (a missing or invalidated key does not count); at least one verified signature "
                + "through the prompt; and at least one prompt started from a notification that was posted while "
                + "the phone was locked (lock state recorded when posted and when signing). Anything missing "
                + "gives not run, changed or fail, with the reasons listed.";
    }

    @Override
    public String steps() {
        return "A PASS never needs a change to a phone setting. The standard run below changes none. "
                + "Preparation: a screen lock (PIN, pattern or password) and at least one fingerprint or face "
                + "must be set on the phone. Allow notifications for this app when asked.\n\n"
                + "STANDARD RUN (changes no setting)\n"
                + "1. Tap \"1a. Inspect\", then \"1b. Generate key\". Read the security level and StrongBox lines.\n"
                + "2. Tap \"2a. Sign with the prompt\" and authenticate. Then tap \"2b. Sign without authentication\": "
                + "it must say refused because the user is not authenticated (\"inconclusive\" means the test did not "
                + "prove anything: generate the key and run it again).\n"
                + "3. Tap \"3. Record attestation chain\".\n"
                + "4. Phone unlocked: tap \"4a. Notification A now\", pull down the shade, tap the action "
                + "and authenticate. Repeat with \"4b\" (variant B).\n"
                + "5. Phone LOCKED (required for a pass): tap \"5b. Notification B in 20 s\", press the side key to "
                + "lock the phone at once and wait until it is locked and the notification shows on the lock "
                + "screen. Tap its action WITHOUT unlocking first. If you unlock first, the run is recorded as "
                + "\"unlocked first\" and does not count. Write into the notes what you saw and had to do. "
                + "Repeat with \"5a\" (variant A, which normally makes you unlock first).\n"
                + "6. Set the result. In the notes: which steps you ran and anything unexpected.\n\n"
                + "OPTIONAL SECURITY STEPS (change a phone setting; skip them, a pass does not need them)\n"
                + "O1. Add a fingerprint - optional, changes a phone setting, reversible. Side effects: Android may "
                + "invalidate keys of other apps that are bound to your fingerprints, and apps may ask you to sign "
                + "in again. Undo: delete the extra fingerprint in the phone's settings (Security / Biometrics / "
                + "Fingerprints); invalidated keys of other apps cannot be restored, the app asks you to set it up "
                + "again. Do it last: add the fingerprint, come back, tap \"O1/O2. Check the key\", then \"2a\" again. "
                + "If the key was invalidated, run \"1b\" again.\n"
                + "O2. Remove the screen lock - DO NOT RUN ON A PHONE IN DAILY USE. It deletes all enrolled "
                + "fingerprints and face data, payment cards and tokens (Wallet/Pay), Secure Folder content, passkeys "
                + "and the authentication-bound keys of other apps, and setting the lock again does not bring them "
                + "back. Restore: set the lock again, enrol fingerprints again, re-add payment cards, restore the "
                + "Secure Folder from a backup, check every app that signs in with biometrics. Skip it and leave it "
                + "as not run unless this is a spare phone or everything is backed up.";
    }

    @Override
    public String limits() {
        return "Attestation is recorded, not verified against Google's trust anchors: the report holds the chain "
                + "and the root's fingerprint for the server side to check. The harness does not prove that the "
                + "private key is non-exportable beyond what the keystore reports. The key is generated with "
                + "setInvalidatedByBiometricEnrollment(true) (ADR-0014 leaves this open); the false variant, which "
                + "may behave differently when the device credential is allowed, is not tested, and "
                + "setUnlockedDeviceRequired is not set on purpose (it would contradict signing from the lock "
                + "screen). Invalidation after a new fingerprint or lock removal is recorded as what the phone "
                + "answered, on this one phone and OS build. The presence_key_registration proof and the "
                + "presence_key_replace payloads are not part of this build.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                action("1a. Inspect lock screen and authenticators", host -> host.putAll(PresenceKey.environment(host.activity()))),
                action("1b. Generate key (per-use auth, StrongBox if offered, attestation)", this::generate),
                action("2a. Sign with the prompt (CryptoObject)", this::signWithPrompt),
                action("2b. Sign without authentication (must fail)", this::signWithoutAuth),
                action("3. Record attestation chain", this::attestation),
                action("4a. Notification A now", h -> notifyNow(h, "A")),
                action("4b. Notification B now", h -> notifyNow(h, "B")),
                action("5a. Notification A in 20 s (lock the phone now)", h -> notifyLater(h, "A")),
                action("5b. Notification B in 20 s (lock the phone now)", h -> notifyLater(h, "B")),
                action("O1/O2. Check the key (only after an optional security step)", this::checkKey));
    }

    /** Result prefixes that belong to one generated key; a new key must not inherit any of them. */
    private static final String[] PER_KEY_PREFIXES = {"sign.", "unauth.", "notif.", "attestation.", "keyinfo.", "key."};

    private void generate(ItemHost host) {
        // Results of the earlier key must not keep a verdict alive for the new one: keep a one-line summary, drop the rest.
        Map<String, String> old = asMap(host.record());
        if (old.containsKey(PresenceAssessment.KEY_GENERATED)) {
            int n = 1;
            while (old.containsKey("previous_key." + n + ".summary")) {
                n++;
            }
            host.put("previous_key." + n + ".summary", summaryOf(old));
        }
        host.removePrefixes(PER_KEY_PREFIXES);
        host.resetSuggestion();
        host.putAll(PresenceKey.environment(host.activity()));
        host.putAll(PresenceKey.generate(host.activity()));
        evaluate(host);
    }

    private void signWithPrompt(ItemHost host) {
        host.status("waiting for the prompt ...");
        PresenceKey.signWithPrompt((FragmentActivity) host.activity(), "Confirm test statement", (st, outcome) -> {
            host.putAll(PresenceKey.describe("sign.", st, outcome));
            host.status(outcome.signed ? "signed; verified=" + outcome.verified : "not signed: " + outcome.failure);
            evaluate(host);
        });
    }

    private void signWithoutAuth(ItemHost host) {
        PresenceKey.SignOutcome o = PresenceKey.signWithoutAuthentication(
                new PresenceKey.Statement(new java.security.SecureRandom(), "approve"));
        host.put("unauth.result", o.signed ? "SIGNED without authentication (unexpected)" : o.failure);
        host.put("unauth.exception_class", o.exceptionClass);
        host.put("unauth.exception_message", o.exceptionMessage);
        host.put("unauth.refused", o.unauth.value());
        switch (o.unauth) {
            case REFUSED_NOT_AUTHENTICATED:
                host.status("refused because the user is not authenticated, as required");
                break;
            case SIGNED:
                host.status("unexpected: signed without authentication");
                break;
            default:
                host.status("inconclusive: " + o.failure);
                break;
        }
        evaluate(host);
    }

    private static String summaryOf(Map<String, String> m) {
        StringBuilder sb = new StringBuilder("discarded when a new key was generated:");
        for (String k : new String[] {"key.hardware_backing", "keyinfo.security_level", "sign.verified",
            "unauth.refused", "sign.second_use_refused", "attestation.chain_length", "notif.A.verified",
            "notif.B.verified", "notif.A.posted_device_locked", "notif.B.posted_device_locked"}) {
            if (m.containsKey(k)) {
                sb.append(' ').append(k).append('=').append(m.get(k)).append(';');
            }
        }
        return sb.toString();
    }

    private void checkKey(ItemHost host) {
        int n = 1;
        for (ItemRecord.Measurement m : host.record().measurements()) {
            if (m.key.startsWith("key_check.")) {
                n++;
            }
        }
        String line = PresenceKey.checkKeyState();
        host.put("key_check." + n, line);
        host.status("check " + n + ": " + line);
    }

    private void attestation(ItemHost host) {
        try {
            KeyStore ks = PresenceKey.keyStore();
            Certificate[] chain = ks.getCertificateChain(PresenceKey.ALIAS);
            if (chain == null || chain.length == 0) {
                host.put("attestation.chain_length", "0");
                host.put("attestation.note", "no certificate chain (key missing or generated without attestation)");
                return;
            }
            host.put("attestation.chain_length", String.valueOf(chain.length));
            describeChain(host, chain);
            describeLeafExtension(host, (X509Certificate) chain[0]);
            evaluate(host);
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            host.put("attestation.error", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void describeChain(ItemHost host, Certificate[] chain) throws GeneralSecurityException {
        boolean signaturesOk = true;
        for (int i = 0; i < chain.length; i++) {
            X509Certificate c = (X509Certificate) chain[i];
            host.put("attestation.cert" + i + ".subject", c.getSubjectX500Principal().getName());
            host.put("attestation.cert" + i + ".issuer", c.getIssuerX500Principal().getName());
            host.put("attestation.cert" + i + ".signature_algorithm", c.getSigAlgName());
            host.put("attestation.cert" + i + ".der_base64", Hex.base64(c.getEncoded()));
            try {
                c.verify(i + 1 < chain.length ? chain[i + 1].getPublicKey() : c.getPublicKey());
            } catch (GeneralSecurityException e) {
                signaturesOk = false;
                host.put("attestation.cert" + i + ".verify_with_next", "failed: " + e.getMessage());
            }
        }
        host.put("attestation.each_cert_signed_by_next", String.valueOf(signaturesOk));
        X509Certificate root = (X509Certificate) chain[chain.length - 1];
        host.put("attestation.root_sha256", Hex.hex(MessageDigest.getInstance("SHA-256").digest(root.getEncoded())));
        host.put("attestation.root_self_signed", String.valueOf(
                root.getSubjectX500Principal().equals(root.getIssuerX500Principal())));
    }

    private void describeLeafExtension(ItemHost host, X509Certificate leaf) {
        byte[] ext = leaf.getExtensionValue(AttestationRecord.OID);
        host.put("attestation.extension_present", String.valueOf(ext != null));
        if (ext == null) {
            return;
        }
        try {
            AttestationRecord r = AttestationRecord.parse(ext);
            host.put("attestation.attestation_version", String.valueOf(r.attestationVersion));
            host.put("attestation.attestation_security_level", AttestationRecord.levelName(r.attestationSecurityLevel));
            host.put("attestation.keymaster_or_keymint_version", String.valueOf(r.keyMintVersion));
            host.put("attestation.keymaster_or_keymint_security_level", AttestationRecord.levelName(r.keyMintSecurityLevel));
            host.put("attestation.challenge_in_certificate_hex", Hex.hex(r.challenge));
            String expected = null;
            for (ItemRecord.Measurement m : host.record().measurements()) {
                if (m.key.equals("attestation.challenge_hex")) {
                    expected = m.value;
                }
            }
            host.put("attestation.challenge_echoed", expected == null || expected.isEmpty()
                    ? "n/a (key was generated without a challenge)"
                    : String.valueOf(r.challengeEquals(Hex.fromHex(expected))));
        } catch (IllegalArgumentException e) {
            host.put("attestation.extension_parse_error", e.getMessage());
        }
    }

    // --- notification ----------------------------------------------------------------------------

    private void notifyNow(ItemHost host, String variant) {
        withNotificationPermission(host, () -> {
            boolean ok = PresenceNotifications.post(host.activity(), variant, "posted directly from the screen");
            host.status(ok ? "notification " + variant + " posted: open the shade and tap its action"
                    : "notifications are switched off for this app");
            if (!ok) {
                host.put("notif." + variant + ".post", "notifications switched off or permission missing");
            }
        });
    }

    private void notifyLater(ItemHost host, String variant) {
        withNotificationPermission(host, () -> {
            PresenceNotifications.schedule(host.activity(), variant, NOTIFICATION_DELAY_MS);
            host.status("notification " + variant + " in about 20 s: lock the phone now");
        });
    }

    private void withNotificationPermission(ItemHost host, Runnable then) {
        if (Build.VERSION.SDK_INT < 33) {
            then.run();
            return;
        }
        host.requestPermission(Manifest.permission.POST_NOTIFICATIONS, granted -> {
            if (granted) {
                then.run();
            } else {
                host.put("notif.permission", "POST_NOTIFICATIONS denied");
            }
        });
    }

    private static void evaluate(ItemHost host) {
        PresenceAssessment a = PresenceAssessment.evaluate(asMap(host.record()));
        host.suggest(a.verdict, a.reasons.toString());
    }

    /** Re-evaluates after the notification screen wrote its outcome straight into the record. */
    static void reevaluate(ItemRecord r, long nowMillis) {
        PresenceAssessment a = PresenceAssessment.evaluate(asMap(r));
        Suggestions.apply(r, a.verdict, a.reasons.toString(), nowMillis);
    }

    private static Map<String, String> asMap(ItemRecord r) {
        Map<String, String> m = new HashMap<>();
        for (ItemRecord.Measurement x : r.measurements()) {
            m.put(x.key, x.value);
        }
        return m;
    }
}
