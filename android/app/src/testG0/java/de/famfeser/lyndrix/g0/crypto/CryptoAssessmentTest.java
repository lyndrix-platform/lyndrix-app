package de.famfeser.lyndrix.g0.crypto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.Verdict;
import org.junit.Test;

public class CryptoAssessmentTest {

    @Test
    public void phoneSideOnlyIsChangedNotPass() {
        CryptoAssessment a = CryptoAssessment.evaluate(0, null);
        assertEquals(Verdict.CHANGED, a.verdict);
        assertTrue(a.reason, a.reason.contains("partial"));
        assertTrue(a.reason, a.reason.contains("RFC 8291 is not in this build"));
        assertEquals(Verdict.CHANGED, CryptoAssessment.evaluate(0, "   ").verdict);
    }

    @Test
    public void passNeedsTheRecordedServerDirection() {
        assertEquals(Verdict.PASS, CryptoAssessment.evaluate(0, "passed: server opened the blob").verdict);
    }

    @Test
    public void aFailedServerDirectionOrPhoneCheckFails() {
        assertEquals(Verdict.FAIL, CryptoAssessment.evaluate(0, "failed: signature rejected").verdict);
        assertEquals(Verdict.FAIL, CryptoAssessment.evaluate(2, "passed: x").verdict);
        assertEquals(Verdict.FAIL, CryptoAssessment.evaluate(1, null).verdict);
    }
}
