package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PublishAssessmentTest {

    private static PushEvent arrival(String label) {
        return new PushEvent().put("outcome", "decrypted").put("kind", "rights").put("run", "r1").put("label", label);
    }

    private static SenderSummary summary(int token, int anon, int wrong, int sub) {
        return SenderSummary.parse("G0-RESULT item=G0-9 run=r1 token=" + token + " anon=" + anon + " wrong=" + wrong
                + " anon_subscribe=" + sub);
    }

    private static List<PushEvent> arrived(String... labels) {
        List<PushEvent> l = new ArrayList<>();
        for (String s : labels) {
            l.add(arrival(s));
        }
        return l;
    }

    @Test
    public void correctlyLockedServerPasses() {
        PublishAssessment.Result r = PublishAssessment.evaluate(arrived("token"), summary(200, 403, 401, 403));
        assertEquals(r.reason, Verdict.PASS, r.verdict);
    }

    @Test
    public void withoutTheSenderLineNothingIsDecided() {
        assertEquals(Verdict.NOT_RUN, PublishAssessment.evaluate(arrived("token"), null).verdict);
    }

    @Test
    public void anOpenServerIsASetupFailureNeverTheAdrFallback() {
        PublishAssessment.Result r = PublishAssessment.evaluate(arrived("token", "anon"), summary(200, 200, 403, 403));
        assertEquals(Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("access control is not effective"));
        assertTrue(r.reason, r.reason.contains("fix the server and repeat"));
        assertFalse(r.reason, r.reason.contains("fallback applies"));
        assertFalse(r.reason, r.reason.contains("accept anonymous publishing to push"));
    }

    @Test
    public void aServerOpenedOnPurposeIsChangedAndSaysSo() {
        SenderSummary s = SenderSummary.parse("G0-RESULT item=G0-9 run=r1 token=200 anon=200 wrong=403 "
                + "anon_subscribe=403 variant=anon_open");
        PublishAssessment.Result r = PublishAssessment.evaluate(arrived("token", "anon"), s);
        assertEquals(Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("opened on purpose"));
    }

    @Test
    public void theAdrFallbackIsASeparateFindingWhenDeliveryNeedsAnonymousPublishing() {
        PublishAssessment.Result r = PublishAssessment.evaluate(arrived("anon"), summary(200, 200, 403, 403));
        assertEquals(Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("ADR-0003 fallback applies"));
        assertTrue(r.reason, r.reason.contains("NEEDS anonymous publishing"));
    }

    @Test
    public void aWrongTokenThatArrivesFails() {
        assertEquals(Verdict.FAIL, PublishAssessment.evaluate(arrived("token", "wrong"), summary(200, 403, 200, 403)).verdict);
        // The server said 403 but the message arrived anyway: contradiction, never a pass.
        assertEquals(Verdict.FAIL, PublishAssessment.evaluate(arrived("token", "anon"), summary(200, 403, 403, 403)).verdict);
    }

    @Test
    public void aTokenPublishThatDoesNotArriveFails() {
        PublishAssessment.Result r = PublishAssessment.evaluate(arrived(), summary(200, 403, 403, 403));
        assertEquals(Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("did not arrive"));
        assertFalse(r.reason, r.reason.contains("fallback applies"));
    }

    @Test
    public void aRefusedTokenPublishIsASetupProblemNotAFinding() {
        assertEquals(Verdict.NOT_RUN, PublishAssessment.evaluate(arrived(), summary(403, 403, 403, 403)).verdict);
        assertEquals(Verdict.NOT_RUN, PublishAssessment.evaluate(arrived(), summary(0, 0, 0, 0)).verdict);
    }

    @Test
    public void undecidedDenialCasesAreNotRun() {
        assertEquals(Verdict.NOT_RUN, PublishAssessment.evaluate(arrived("token"), summary(200, 429, 403, 403)).verdict);
        assertEquals(Verdict.NOT_RUN, PublishAssessment.evaluate(arrived("token"), summary(200, 403, 403, 0)).verdict);
    }

    @Test
    public void anonymousSubscriptionIsChangedNotPass() {
        PublishAssessment.Result r = PublishAssessment.evaluate(arrived("token"), summary(200, 403, 403, 200));
        assertEquals(Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("subscribed to anonymously"));
    }

    @Test
    public void arrivalsOfAnotherRunAreNotCounted() {
        List<PushEvent> l = arrived("token");
        l.add(new PushEvent().put("outcome", "decrypted").put("kind", "rights").put("run", "old").put("label", "anon"));
        assertEquals(Verdict.PASS, PublishAssessment.evaluate(l, summary(200, 403, 403, 403)).verdict);
    }
}
