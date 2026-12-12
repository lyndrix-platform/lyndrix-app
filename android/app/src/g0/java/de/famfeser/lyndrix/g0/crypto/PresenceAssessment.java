package de.famfeser.lyndrix.g0.crypto;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Suggested G0-13 verdict from the recorded measurements. It encodes the design's pass rule: a
 * signature only after an authentication each time, the prompt works from the notification, the
 * attestation chain is recorded. The invalidation behaviour is recorded by the tester (it needs
 * settings changes the app cannot make) and does not decide pass or fail here.
 */
public final class PresenceAssessment {

    public static final String KEY_GENERATED = "key.generated";
    public static final String SIGN_VERIFIED = "sign.verified";
    public static final String UNAUTH_REFUSED = "unauth.refused";
    public static final String SECOND_USE_REFUSED = "sign.second_use_refused";
    public static final String ATTESTATION_LENGTH = "attestation.chain_length";
    public static final String NOTIF_A_VERIFIED = "notif.A.verified";
    public static final String NOTIF_B_VERIFIED = "notif.B.verified";

    public final Verdict verdict;
    public final List<String> reasons;

    private PresenceAssessment(Verdict verdict, List<String> reasons) {
        this.verdict = verdict;
        this.reasons = reasons;
    }

    public static PresenceAssessment evaluate(Map<String, String> m) {
        List<String> why = new ArrayList<>();
        if ("false".equals(m.get(KEY_GENERATED))) {
            why.add("key could not be generated");
            return new PresenceAssessment(Verdict.FAIL, why);
        }
        if ("false".equals(m.get(UNAUTH_REFUSED))) {
            why.add("the key signed without a user authentication");
            return new PresenceAssessment(Verdict.FAIL, why);
        }
        if ("false".equals(m.get(SECOND_USE_REFUSED))) {
            why.add("the key signed again right after an authentication (a validity window exists)");
            return new PresenceAssessment(Verdict.FAIL, why);
        }
        if ("false".equals(m.get(SIGN_VERIFIED))) {
            why.add("the signature after the prompt did not verify with the public key");
            return new PresenceAssessment(Verdict.FAIL, why);
        }
        List<String> open = new ArrayList<>();
        if (!"true".equals(m.get(SIGN_VERIFIED))) {
            open.add("sign through the prompt");
        }
        if (!"true".equals(m.get(UNAUTH_REFUSED))) {
            open.add("unauthenticated signing check");
        }
        if (m.get(ATTESTATION_LENGTH) == null) {
            open.add("attestation chain");
        }
        if (!"true".equals(m.get(NOTIF_A_VERIFIED)) && !"true".equals(m.get(NOTIF_B_VERIFIED))) {
            open.add("prompt from a notification action");
        }
        if (!open.isEmpty()) {
            why.add("still open: " + open);
            return new PresenceAssessment(Verdict.NOT_RUN, why);
        }
        why.add("per-use authentication, notification prompt and attestation recorded; "
                + "invalidation behaviour is for the tester to record");
        return new PresenceAssessment(Verdict.PASS, why);
    }
}
