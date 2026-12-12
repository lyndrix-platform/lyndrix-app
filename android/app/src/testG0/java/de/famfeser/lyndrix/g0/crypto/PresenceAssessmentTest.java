package de.famfeser.lyndrix.g0.crypto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class PresenceAssessmentTest {

    /** Everything a passing phone records. */
    private static Map<String, String> passing() {
        Map<String, String> m = new HashMap<>();
        m.put("key.generated", "true");
        m.put("key.hardware_backing", "TEE");
        m.put("keyinfo.user_authentication_required", "true");
        m.put("keyinfo.authentication_enforced_by_secure_hardware", "true");
        m.put("keyinfo.validity_duration_seconds", "0");
        m.put("keyinfo.security_level", "TRUSTED_ENVIRONMENT");
        m.put("attestation.chain_length", "3");
        m.put("attestation.extension_present", "true");
        m.put("attestation.challenge_echoed", "true");
        m.put("attestation.each_cert_signed_by_next", "true");
        m.put("unauth.refused", "true");
        m.put("sign.verified", "true");
        m.put("sign.second_use_refused", "true");
        m.put("notif.B.posted_device_locked", "true");
        m.put("notif.B.device_locked_at_start", "true");
        m.put("notif.B.verified", "true");
        m.put("notif.B.device_locked_at_signing", "false");
        return m;
    }

    private static PresenceAssessment eval(Map<String, String> m) {
        return PresenceAssessment.evaluate(m);
    }

    private static String reasons(PresenceAssessment a) {
        return a.reasons.toString();
    }

    @Test
    public void emptyIsNotRun() {
        assertEquals(Verdict.NOT_RUN, eval(new HashMap<>()).verdict);
    }

    @Test
    public void everythingRecordedPasses() {
        PresenceAssessment a = eval(passing());
        assertEquals(reasons(a), Verdict.PASS, a.verdict);
    }

    @Test
    public void strongBoxKeyPasses() {
        Map<String, String> m = passing();
        m.put("keyinfo.security_level", "STRONGBOX");
        m.put("key.hardware_backing", "StrongBox");
        assertEquals(Verdict.PASS, eval(m).verdict);
    }

    @Test
    public void validityMinusOnePassesAsPerUse() {
        Map<String, String> m = passing();
        m.put("keyinfo.validity_duration_seconds", "-1");
        assertEquals(Verdict.PASS, eval(m).verdict);
    }

    @Test
    public void softwareKeyFails() {
        Map<String, String> m = passing();
        m.put("keyinfo.security_level", "SOFTWARE");
        PresenceAssessment a = eval(m);
        assertEquals(Verdict.FAIL, a.verdict);
        assertTrue(reasons(a), reasons(a).contains("not hardware-backed"));
    }

    @Test
    public void authenticationNotEnforcedByHardwareFails() {
        Map<String, String> m = passing();
        m.put("keyinfo.authentication_enforced_by_secure_hardware", "false");
        assertEquals(Verdict.FAIL, eval(m).verdict);
    }

    @Test
    public void validityWindowFails() {
        Map<String, String> m = passing();
        m.put("keyinfo.validity_duration_seconds", "5");
        assertEquals(Verdict.FAIL, eval(m).verdict);
    }

    @Test
    public void signingWithoutAuthenticationFails() {
        Map<String, String> m = passing();
        m.put("unauth.refused", "false");
        assertEquals(Verdict.FAIL, eval(m).verdict);
        Map<String, String> n = passing();
        n.put("sign.second_use_refused", "false");
        assertEquals(Verdict.FAIL, eval(n).verdict);
        Map<String, String> k = new HashMap<>();
        k.put("key.generated", "false");
        assertEquals(Verdict.FAIL, eval(k).verdict);
        Map<String, String> v = passing();
        v.put("sign.verified", "false");
        assertEquals(Verdict.FAIL, eval(v).verdict);
    }

    @Test
    public void inconclusiveNegativeTestNeverPasses() {
        Map<String, String> m = passing();
        m.put("unauth.refused", "inconclusive");
        PresenceAssessment a = eval(m);
        assertEquals(Verdict.NOT_RUN, a.verdict);
        assertTrue(reasons(a), reasons(a).contains("inconclusive"));
        m.remove("unauth.refused");
        assertEquals(Verdict.NOT_RUN, eval(m).verdict);
    }

    @Test
    public void noAttestationOrShortChainIsChanged() {
        Map<String, String> m = passing();
        m.put("attestation.chain_length", "1");
        assertEquals(Verdict.CHANGED, eval(m).verdict);
        m.put("attestation.chain_length", "0");
        assertEquals(Verdict.CHANGED, eval(m).verdict);
        m.remove("attestation.chain_length");
        assertEquals(Verdict.NOT_RUN, eval(m).verdict);
    }

    @Test
    public void attestationDetailsAreRequired() {
        Map<String, String> m = passing();
        m.put("attestation.challenge_echoed", "false");
        assertEquals(Verdict.CHANGED, eval(m).verdict);
        m.put("attestation.challenge_echoed", "n/a (key was generated without a challenge)");
        assertEquals(Verdict.CHANGED, eval(m).verdict);
        Map<String, String> n = passing();
        n.put("attestation.extension_present", "false");
        assertEquals(Verdict.CHANGED, eval(n).verdict);
        Map<String, String> o = passing();
        o.put("attestation.each_cert_signed_by_next", "false");
        assertEquals(Verdict.CHANGED, eval(o).verdict);
    }

    @Test
    public void withoutALockedNotificationRunItIsNotRun() {
        Map<String, String> m = passing();
        m.put("notif.B.posted_device_locked", "false");
        PresenceAssessment a = eval(m);
        assertEquals(Verdict.NOT_RUN, a.verdict);
        assertTrue(reasons(a), reasons(a).contains("locked case"));
        // an unlocked notification run alone is not enough
        m.put("notif.A.posted_device_locked", "false");
        m.put("notif.A.verified", "true");
        assertEquals(Verdict.NOT_RUN, eval(m).verdict);
    }

    @Test
    public void lockedNotificationNeedsALockStateAtSigningAndAVerifiedSignature() {
        Map<String, String> m = passing();
        m.remove("notif.B.device_locked_at_signing");
        assertEquals(Verdict.NOT_RUN, eval(m).verdict);
        Map<String, String> n = passing();
        n.remove("notif.B.verified");
        n.put("notif.B.signed", "false");
        n.put("notif.B.failure", "prompt error 10: cancelled");
        PresenceAssessment a = eval(n);
        assertEquals(Verdict.CHANGED, a.verdict);
        assertTrue(reasons(a), reasons(a).contains("posted while locked"));
    }

    @Test
    public void unlockedFirstDoesNotSatisfyTheLockedCase() {
        Map<String, String> m = passing();
        m.put("notif.B.device_locked_at_start", "false"); // posted locked, tester unlocked before the prompt
        m.put("notif.B.unlocked_first", "true");
        PresenceAssessment a = eval(m);
        assertEquals(Verdict.NOT_RUN, a.verdict);
        assertTrue(reasons(a), reasons(a).contains("unlocked first"));
        // a second variant that stayed locked rescues the criterion
        m.put("notif.A.posted_device_locked", "true");
        m.put("notif.A.device_locked_at_start", "true");
        m.put("notif.A.verified", "true");
        m.put("notif.A.device_locked_at_signing", "false");
        assertEquals(Verdict.PASS, eval(m).verdict);
    }

    @Test
    public void lockStateAtPromptStartMustBeRecorded() {
        Map<String, String> m = passing();
        m.remove("notif.B.device_locked_at_start");
        assertEquals(Verdict.NOT_RUN, eval(m).verdict);
    }

    @Test
    public void belowApi31TheBackingIsNotGuessed() {
        Map<String, String> m = passing();
        m.remove("keyinfo.security_level");
        m.put("keyinfo.inside_secure_hardware", "true");
        m.put("key.hardware_backing", "hardware-backed; " + PresenceAssessment.BACKING_UNDISTINGUISHABLE);
        PresenceAssessment a = eval(m);
        assertEquals(reasons(a), Verdict.PASS, a.verdict);
        assertTrue(reasons(a), reasons(a).contains("TEE or StrongBox not distinguishable on this API level"));
    }

    @Test
    public void noStepOfTheOptionalSecuritySectionIsRequired() {
        // the passing record holds no key_check line and no fingerprint/lock change evidence
        Map<String, String> m = passing();
        for (String k : m.keySet()) {
            assertFalse(k, k.startsWith("key_check"));
        }
        assertEquals(Verdict.PASS, eval(m).verdict);
    }

    @Test
    public void lockedRunOfVariantAAlsoCounts() {
        Map<String, String> m = passing();
        for (String k : new String[] {"posted_device_locked", "verified", "device_locked_at_signing", "device_locked_at_start"}) {
            m.put("notif.A." + k, m.remove("notif.B." + k));
        }
        assertEquals(Verdict.PASS, eval(m).verdict);
    }

    @Test
    public void noSignatureThroughThePromptIsOpen() {
        Map<String, String> m = passing();
        m.remove("sign.verified");
        m.remove("notif.B.verified");
        m.put("notif.B.signed", "false");
        PresenceAssessment a = eval(m);
        assertTrue(reasons(a), reasons(a).contains("a signature through the prompt"));
        assertTrue(a.verdict != Verdict.PASS);
    }

    @Test
    public void aNotificationSignatureAloneSatisfiesTheSignatureRule() {
        Map<String, String> m = passing();
        m.remove("sign.verified");
        assertEquals(Verdict.PASS, eval(m).verdict);
    }
}
