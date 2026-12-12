package de.famfeser.lyndrix.g0.crypto;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Suggested G0-13 verdict from the recorded measurements (ADR-0014). PASS needs all of:
 * <ol>
 *   <li>a hardware-backed key (security level TEE or StrongBox, recorded which), per-use authentication
 *       required and enforced by the secure hardware, no validity window;</li>
 *   <li>an attestation chain of at least two certificates with the extension present, the challenge
 *       echoed and every certificate signed by the next;</li>
 *   <li>the unauthenticated-use test passed on a valid key (refused because the user is not
 *       authenticated; an inconclusive result does not count);</li>
 *   <li>at least one signature through the prompt that verified with the public key;</li>
 *   <li>at least one prompt started from a notification that was posted while the phone was locked,
 *       with the phone still locked when the prompt appeared (a run where the tester unlocked first is
 *       recorded as "unlocked first" and does not count), the lock state recorded at post time, at prompt
 *       start and at signing, and a verified signature.</li>
 * </ol>
 * A measured deviation gives FAIL (the design's assumption is false) or CHANGED (it works differently);
 * evidence that was simply not collected yet gives NOT_RUN. Every verdict lists its reasons.
 */
public final class PresenceAssessment {

    public static final String KEY_GENERATED = "key.generated";
    public static final String HARDWARE_BACKING = "key.hardware_backing";
    public static final String USER_AUTH_REQUIRED = "keyinfo.user_authentication_required";
    public static final String AUTH_ENFORCED_BY_HARDWARE = "keyinfo.authentication_enforced_by_secure_hardware";
    public static final String VALIDITY_SECONDS = "keyinfo.validity_duration_seconds";
    public static final String SECURITY_LEVEL = "keyinfo.security_level";
    public static final String INSIDE_SECURE_HARDWARE = "keyinfo.inside_secure_hardware";
    public static final String SIGN_VERIFIED = "sign.verified";
    public static final String UNAUTH_REFUSED = "unauth.refused";
    public static final String SECOND_USE_REFUSED = "sign.second_use_refused";
    public static final String ATTESTATION_LENGTH = "attestation.chain_length";
    public static final String ATTESTATION_EXTENSION = "attestation.extension_present";
    public static final String ATTESTATION_CHALLENGE_ECHOED = "attestation.challenge_echoed";
    public static final String ATTESTATION_CHAIN_SIGNED = "attestation.each_cert_signed_by_next";
    public static final String NOTIF_A_VERIFIED = "notif.A.verified";
    public static final String NOTIF_B_VERIFIED = "notif.B.verified";
    public static final String POSTED_DEVICE_LOCKED = "posted_device_locked";
    public static final String LOCK_AT_SIGNING = "device_locked_at_signing";
    public static final String LOCKED_AT_PROMPT = "device_locked_at_start";
    /** Wording used when the API level cannot tell TEE and StrongBox apart (below API 31). */
    public static final String BACKING_UNDISTINGUISHABLE = "TEE or StrongBox not distinguishable on this API level";

    public final Verdict verdict;
    public final List<String> reasons;

    private PresenceAssessment(Verdict verdict, List<String> reasons) {
        this.verdict = verdict;
        this.reasons = reasons;
    }

    public static PresenceAssessment evaluate(Map<String, String> m) {
        List<String> fail = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        List<String> open = new ArrayList<>();

        checkKey(m, fail, changed, open);
        checkAttestation(m, changed, open);
        checkNegativeTests(m, fail, open);
        checkPromptSignatures(m, fail, open);
        checkLockedNotification(m, changed, open);

        if (!fail.isEmpty()) {
            fail.addAll(changed);
            return new PresenceAssessment(Verdict.FAIL, fail);
        }
        if (!changed.isEmpty()) {
            if (!open.isEmpty()) {
                changed.add("still open: " + open);
            }
            return new PresenceAssessment(Verdict.CHANGED, changed);
        }
        if (!open.isEmpty()) {
            List<String> why = new ArrayList<>();
            why.add("still open: " + open);
            return new PresenceAssessment(Verdict.NOT_RUN, why);
        }
        List<String> why = new ArrayList<>();
        why.add("hardware-backed key (" + m.get(HARDWARE_BACKING) + "), attestation chain with the challenge echoed, "
                + "unauthenticated use refused on a valid key, signature through the prompt, and a prompt from a "
                + "notification posted while the phone was locked; invalidation behaviour is for the tester to record");
        return new PresenceAssessment(Verdict.PASS, why);
    }

    private static void checkKey(Map<String, String> m, List<String> fail, List<String> changed, List<String> open) {
        if ("false".equals(m.get(KEY_GENERATED))) {
            fail.add("key could not be generated");
            return;
        }
        if (!"true".equals(m.get(KEY_GENERATED))) {
            open.add("generate the key (1b)");
            return;
        }
        if (m.get(USER_AUTH_REQUIRED) == null) {
            open.add("key properties (keyinfo.*) were not recorded: generate the key again (1b)");
            return;
        }
        if (!"true".equals(m.get(USER_AUTH_REQUIRED))) {
            fail.add("the key does not require user authentication (" + m.get(USER_AUTH_REQUIRED) + ")");
        }
        String validity = m.get(VALIDITY_SECONDS);
        if (validity != null && !validity.trim().isEmpty()) {
            try {
                if (Integer.parseInt(validity.trim()) > 0) {
                    fail.add("the key has an authentication validity window of " + validity + " s");
                }
            } catch (NumberFormatException e) {
                changed.add("validity duration is not a number: " + validity);
            }
        } else {
            changed.add("validity duration not recorded");
        }
        if (!hardwareBacked(m)) {
            fail.add("the key is not hardware-backed (security level " + describeLevel(m) + ")");
        } else if (!"true".equals(m.get(AUTH_ENFORCED_BY_HARDWARE))) {
            fail.add("the per-use authentication is not enforced by the secure hardware");
        }
    }

    private static boolean hardwareBacked(Map<String, String> m) {
        String level = m.get(SECURITY_LEVEL);
        if (level != null) {
            return level.equals("TRUSTED_ENVIRONMENT") || level.equals("STRONGBOX");
        }
        return "true".equals(m.get(INSIDE_SECURE_HARDWARE));
    }

    private static String describeLevel(Map<String, String> m) {
        return m.get(SECURITY_LEVEL) != null ? m.get(SECURITY_LEVEL) : "inside_secure_hardware=" + m.get(INSIDE_SECURE_HARDWARE);
    }

    private static void checkAttestation(Map<String, String> m, List<String> changed, List<String> open) {
        String len = m.get(ATTESTATION_LENGTH);
        if (len == null) {
            open.add("record the attestation chain (3)");
            return;
        }
        int n;
        try {
            n = Integer.parseInt(len.trim());
        } catch (NumberFormatException e) {
            n = 0;
        }
        if (n < 2) {
            changed.add("no usable attestation chain (length " + len + "; a key without attestation or a software key)");
            return;
        }
        if (!"true".equals(m.get(ATTESTATION_EXTENSION))) {
            changed.add("the leaf certificate has no attestation extension");
        }
        if (!"true".equals(m.get(ATTESTATION_CHALLENGE_ECHOED))) {
            changed.add("the attestation challenge was not echoed (" + m.get(ATTESTATION_CHALLENGE_ECHOED) + ")");
        }
        if (!"true".equals(m.get(ATTESTATION_CHAIN_SIGNED))) {
            changed.add("a certificate of the chain is not signed by the next one");
        }
    }

    private static void checkNegativeTests(Map<String, String> m, List<String> fail, List<String> open) {
        String unauth = m.get(UNAUTH_REFUSED);
        if ("false".equals(unauth)) {
            fail.add("the key signed without a user authentication");
        } else if ("true".equals(unauth)) {
            return;
        } else if ("inconclusive".equals(unauth)) {
            open.add("unauthenticated-use test was inconclusive (key missing, invalidated or another error): rerun with a valid key (2b)");
        } else {
            open.add("unauthenticated-use test (2b)");
        }
    }

    private static void checkPromptSignatures(Map<String, String> m, List<String> fail, List<String> open) {
        boolean verified = false;
        for (Map.Entry<String, String> e : m.entrySet()) {
            String k = e.getKey();
            boolean sign = k.equals(SIGN_VERIFIED);
            boolean notif = k.startsWith("notif.") && k.endsWith(".verified");
            if (!sign && !notif) {
                continue;
            }
            if ("true".equals(e.getValue())) {
                verified = true;
            } else if ("false".equals(e.getValue())) {
                fail.add("a signature after the prompt did not verify with the public key (" + k + ")");
            }
        }
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (e.getKey().endsWith("second_use_refused") && "false".equals(e.getValue())) {
                fail.add("the key signed again right after an authentication (a validity window exists): " + e.getKey());
            }
        }
        if (!verified) {
            open.add("a signature through the prompt (2a or a notification)");
        }
    }

    private static void checkLockedNotification(Map<String, String> m, List<String> changed, List<String> open) {
        boolean lockedAndVerified = false;
        boolean lockedPosted = false;
        boolean unlockedFirst = false;
        for (String v : new String[] {"A", "B"}) {
            String p = "notif." + v + ".";
            if (!"true".equals(m.get(p + POSTED_DEVICE_LOCKED))) {
                continue;
            }
            lockedPosted = true;
            if ("false".equals(m.get(p + LOCKED_AT_PROMPT))) {
                unlockedFirst = true; // posted locked, but the phone was unlocked before the prompt appeared
                continue;
            }
            if ("true".equals(m.get(p + LOCKED_AT_PROMPT)) && "true".equals(m.get(p + "verified"))
                    && m.get(p + LOCK_AT_SIGNING) != null) {
                lockedAndVerified = true;
            } else if ("false".equals(m.get(p + "signed"))) {
                changed.add("variant " + v + ", posted while locked, gave no signature: " + m.get(p + "failure"));
            }
        }
        if (lockedAndVerified) {
            return;
        }
        if (!lockedPosted) {
            open.add("locked case: no notification prompt run with a notification posted while the phone was locked (5a/5b)");
        } else if (unlockedFirst) {
            open.add("locked case: the phone was unlocked first (recorded as unlocked first), so the prompt did not appear "
                    + "on a locked phone; use variant B and tap the action without unlocking (5b)");
        } else {
            open.add("locked case: the notification posted while locked gave no verified signature with the lock state at signing");
        }
    }
}
