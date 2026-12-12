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
        return "Design: an EC P-256 signing key in the Android keystore that needs a user authentication for "
                + "every use (biometric strong or device credential, no validity window), signed through "
                + "BiometricPrompt with a CryptoObject; the prompt must open from a notification action; record "
                + "what happens when a fingerprint is added or the screen lock removed, whether StrongBox is "
                + "used, and the attestation chain.\n\n"
                + "Measured here: key properties as the keystore reports them, the security level actually "
                + "granted, whether a signature verifies with the public key after the prompt, that signing "
                + "without authentication and a second signing right after an authentication are refused, the "
                + "exact canonical bytes signed, the attestation chain (length, security levels, whether the "
                + "challenge is echoed), and what a notification action does on an unlocked and a locked phone "
                + "(variant A: ordinary activity, variant B: allowed over the keyguard).";
    }

    @Override
    public String steps() {
        return "Preparation: a screen lock (PIN, pattern or password) and at least one fingerprint or face "
                + "must be set on the phone. Allow notifications for this app when asked.\n\n"
                + "1. \"Inspect\", then \"Generate key\". Read the security level and StrongBox lines.\n"
                + "2. \"Sign with the prompt\": authenticate. Then \"Sign without authentication\": must be refused.\n"
                + "3. \"Record attestation chain\".\n"
                + "4. Notification, unlocked phone: tap \"Notification A now\", pull down the shade, tap the "
                + "action, authenticate. Repeat with \"Notification B now\".\n"
                + "5. Notification, locked phone: tap \"Notification A in 20 s\", lock the phone at once, wait. "
                + "When the notification shows on the lock screen, tap its action. Write into the notes what you "
                + "saw and had to do (unlock first? one prompt or two? did the app screen show?). Repeat with B.\n"
                + "6. New fingerprint: go to the phone's settings, add a fingerprint, come back, tap \"Check the "
                + "key\", note the line it records. Then try \"Sign with the prompt\" again. If the key was "
                + "invalidated, generate it again (step 1).\n"
                + "7. Screen lock removal: generate the key, remove the screen lock in settings (set it to "
                + "\"None\"/\"Swipe\"), come back, tap \"Check the key\". Set the lock again afterwards.\n"
                + "8. Set the result. In the notes: which of the steps above you ran and anything unexpected.";
    }

    @Override
    public String limits() {
        return "Attestation is recorded, not verified against Google's trust anchors: the report holds the chain "
                + "and the root's fingerprint for the server side to check. The harness does not prove that the "
                + "private key is non-exportable beyond what the keystore reports. Invalidation after a new "
                + "fingerprint or lock removal depends on what you do in the settings and is recorded as what "
                + "the phone answered, on this one phone and OS build.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                act("1a. Inspect lock screen and authenticators", host -> host.putAll(PresenceKey.environment(host.activity()))),
                act("1b. Generate key (per-use auth, StrongBox if offered, attestation)", this::generate),
                act("2a. Sign with the prompt (CryptoObject)", this::signWithPrompt),
                act("2b. Sign without authentication (must fail)", this::signWithoutAuth),
                act("3. Record attestation chain", this::attestation),
                act("4a. Notification A now", h -> notifyNow(h, "A")),
                act("4b. Notification B now", h -> notifyNow(h, "B")),
                act("5a. Notification A in 20 s (lock the phone now)", h -> notifyLater(h, "A")),
                act("5b. Notification B in 20 s (lock the phone now)", h -> notifyLater(h, "B")),
                act("6/7. Check the key (after a new fingerprint or lock removal)", this::checkKey));
    }

    private static TestAction act(String label, java.util.function.Consumer<ItemHost> body) {
        return new TestAction() {
            @Override
            public String label() {
                return label;
            }

            @Override
            public void run(ItemHost host) {
                body.accept(host);
            }
        };
    }

    private void generate(ItemHost host) {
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
        host.put("unauth.refused", String.valueOf(!o.signed));
        host.status(o.signed ? "unexpected: signed without authentication" : "refused, as required");
        evaluate(host);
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
            boolean ok = PresenceNotifications.post(host.activity(), variant);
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
