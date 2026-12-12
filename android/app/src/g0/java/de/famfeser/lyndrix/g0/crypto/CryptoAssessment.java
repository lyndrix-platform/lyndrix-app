package de.famfeser.lyndrix.g0.crypto;

import de.famfeser.lyndrix.g0.report.Verdict;

/**
 * Suggested G0-7 verdict. The design asks for a round trip with a reference implementation in both
 * directions. The phone can only prove its own side (known-answer vectors made by a reference
 * implementation); the other direction (the server opens the phone's blob and verifies the phone's
 * signature) is done off the phone with the exported vectors. Until the tester has recorded that
 * result, the verdict is at most CHANGED ("phone side only").
 */
public final class CryptoAssessment {

    /** Measurement key of the tester's record of the server direction. */
    public static final String SERVER_ROUND_TRIP = "server_round_trip";
    public static final String COVERED = "coverage.covered";
    public static final String NOT_COVERED = "coverage.not_covered";
    public static final String RFC8291 = "coverage.rfc8291";

    public static final String COVERED_TEXT = "phone side: P-256 ECDH, HKDF-SHA-256, AES-GCM and ECDSA P-256 against "
            + "known answers of a reference implementation, round trips and negative cases, sealed box and presence "
            + "statement (JCS) formats";
    public static final String NOT_COVERED_TEXT = "server direction (the server opens the phone's blob and verifies "
            + "the phone's signature with the exported vectors) until server_round_trip is recorded";
    public static final String RFC8291_TEXT = "RFC 8291 (Web Push encryption): covered by G0-3, not by this item";

    public final Verdict verdict;
    public final String reason;

    private CryptoAssessment(Verdict verdict, String reason) {
        this.verdict = verdict;
        this.reason = reason;
    }

    /**
     * @param failures        number of failed phone-side checks
     * @param serverRoundTrip the tester's recorded result of the server direction, or null if none
     */
    public static CryptoAssessment evaluate(int failures, String serverRoundTrip) {
        if (failures > 0) {
            return new CryptoAssessment(Verdict.FAIL, failures + " phone-side check(s) failed");
        }
        String s = serverRoundTrip == null ? "" : serverRoundTrip.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.startsWith("passed")) {
            return new CryptoAssessment(Verdict.PASS,
                    "all phone-side checks ok and the server direction was checked: " + serverRoundTrip.trim()
                            + " (RFC 8291 is covered by G0-3)");
        }
        if (s.startsWith("failed")) {
            return new CryptoAssessment(Verdict.FAIL, "the server direction failed: " + serverRoundTrip.trim());
        }
        return new CryptoAssessment(Verdict.CHANGED,
                "partial: phone side only, all checks ok; the server direction is not checked yet "
                        + "(feed the exported vectors to the server side and record the result); RFC 8291 is covered by G0-3");
    }
}
