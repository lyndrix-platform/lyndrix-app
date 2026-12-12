package de.famfeser.lyndrix.g0.crypto;

import static org.junit.Assert.assertEquals;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class PresenceAssessmentTest {

    private static Map<String, String> m(String... kv) {
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            out.put(kv[i], kv[i + 1]);
        }
        return out;
    }

    @Test
    public void emptyIsNotRun() {
        assertEquals(Verdict.NOT_RUN, PresenceAssessment.evaluate(m()).verdict);
    }

    @Test
    public void signingWithoutAuthenticationFails() {
        assertEquals(Verdict.FAIL, PresenceAssessment.evaluate(m(PresenceAssessment.UNAUTH_REFUSED, "false")).verdict);
        assertEquals(Verdict.FAIL, PresenceAssessment.evaluate(m(PresenceAssessment.SECOND_USE_REFUSED, "false")).verdict);
        assertEquals(Verdict.FAIL, PresenceAssessment.evaluate(m(PresenceAssessment.KEY_GENERATED, "false")).verdict);
        assertEquals(Verdict.FAIL, PresenceAssessment.evaluate(m(PresenceAssessment.SIGN_VERIFIED, "false")).verdict);
    }

    @Test
    public void everythingRecordedPasses() {
        Map<String, String> ok = m(PresenceAssessment.KEY_GENERATED, "true", PresenceAssessment.SIGN_VERIFIED, "true",
                PresenceAssessment.UNAUTH_REFUSED, "true", PresenceAssessment.SECOND_USE_REFUSED, "true",
                PresenceAssessment.ATTESTATION_LENGTH, "3", PresenceAssessment.NOTIF_A_VERIFIED, "true");
        assertEquals(Verdict.PASS, PresenceAssessment.evaluate(ok).verdict);
        ok.remove(PresenceAssessment.NOTIF_A_VERIFIED);
        assertEquals(Verdict.NOT_RUN, PresenceAssessment.evaluate(ok).verdict);
        ok.put(PresenceAssessment.NOTIF_B_VERIFIED, "true");
        assertEquals(Verdict.PASS, PresenceAssessment.evaluate(ok).verdict);
    }
}
