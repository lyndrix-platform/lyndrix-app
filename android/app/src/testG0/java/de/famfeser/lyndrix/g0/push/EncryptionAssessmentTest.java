package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class EncryptionAssessmentTest {

    private static PushEvent ok(String source, int session, String kind, int seq, int plain) {
        return new PushEvent().put("key_source", source).put("session", session).put("outcome", "decrypted")
                .put("kind", kind).put("run", "r" + session).put("seq", seq).put("plain_len", plain)
                .put("raw_len", plain + 103);
    }

    private static PushEvent garbage(String source, int session, long rawLen, boolean acted) {
        return new PushEvent().put("key_source", source).put("session", session).put("outcome", "undecryptable")
                .put("raw_len", rawLen).put("raw_sha", "g" + rawLen).put("acted", acted);
    }

    /** One full run: notification shown, wake fetched, 7 sizes, 3 garbage; 9 valid in total. */
    private static List<PushEvent> fullRun(String source, int session) {
        List<PushEvent> l = new ArrayList<>();
        l.add(ok(source, session, "notification", 1, 80).put("notif", "shown").put("notif_text_ok", true));
        l.add(ok(source, session, "wake", 2, 40).put("fetch_started", true).put("fetch", "ok"));
        int seq = 3;
        for (int size : new int[] {100, 1000, 2000, 3000, 3900, 3993, 500}) {
            l.add(ok(source, session, "size", seq++, size));
        }
        l.add(garbage(source, session, 120, false));
        l.add(garbage(source, session, 200, false));
        l.add(garbage(source, session, 190, false));
        return l;
    }

    private static Map<Integer, SenderSummary> sums(int session, String line) {
        Map<Integer, SenderSummary> m = new HashMap<>();
        m.put(session, SenderSummary.parse(line));
        return m;
    }

    private static final String LINE = "G0-RESULT item=G0-3 run=r1 valid=9 garbage=3 probe=1 garbage_sha=g120,g200,g190 probe_sha=p9";

    private static String value(EncryptionAssessment.Result r, String key) {
        for (Measurement m : r.summary) {
            if (m.key.equals(key)) {
                return m.value;
            }
        }
        return null;
    }

    @Test
    public void completeRunWithTheConnectorKeysPasses() {
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(fullRun("connector", 1), sums(1, LINE));
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        assertEquals("3993", value(r, "summary.connector.max_plaintext_bytes_decrypted"));
    }

    @Test
    public void completeRunWithHarnessKeysOnlyIsPartial() {
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(fullRun("harness", 1), sums(1, LINE));
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("connector 3.x"));
    }

    @Test
    public void nothingRecordedIsNotRun() {
        assertEquals(Verdict.NOT_RUN, EncryptionAssessment.evaluate(new ArrayList<PushEvent>(), null).verdict);
    }

    @Test
    public void garbageThatIsActedOnFails() {
        List<PushEvent> l = fullRun("connector", 1);
        l.set(l.size() - 1, garbage("connector", 1, 190, true));
        assertEquals(Verdict.FAIL, EncryptionAssessment.evaluate(l, sums(1, LINE)).verdict);
    }

    @Test
    public void validMessagesThatArriveUndecryptableMeanTheRelayChangedTheBytes() {
        List<PushEvent> l = fullRun("connector", 1);
        // three valid size messages arrive undecryptable on top of the 3 garbage ones
        l.removeAll(new ArrayList<>(l.subList(6, 9)));
        for (int i = 0; i < 3; i++) {
            l.add(garbage("connector", 1, 4000, false));
        }
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("a valid message was changed on its way"));
    }

    @Test
    public void missingValidMessagesWithoutExtrasAreNotRun() {
        List<PushEvent> l = fullRun("connector", 1);
        l.remove(8);
        l.remove(7);
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.NOT_RUN, r.verdict);
        assertTrue(r.reason, r.reason.contains("2 of 9 valid messages have not arrived"));
    }

    @Test
    public void garbageThatNeverReachesTheAppIsChangedBecauseDroppingWasNotExercised() {
        List<PushEvent> l = fullRun("connector", 1);
        l.removeAll(new ArrayList<>(l.subList(l.size() - 3, l.size())));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("dropping of undecryptable messages was not exercised"));
    }

    @Test
    public void withoutSenderSummaryItIsPartial() {
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(fullRun("connector", 1), new HashMap<Integer, SenderSummary>());
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("no sender summary"));
    }

    @Test
    public void notificationMustHaveBeenShownWithTheDecryptedText() {
        List<PushEvent> l = fullRun("connector", 1);
        l.set(0, ok("connector", 1, "notification", 1, 80).put("notif", "not_shown").put("notif_text_ok", false));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.NOT_RUN, r.verdict);
        assertTrue(r.reason, r.reason.contains("no notification shown"));
    }

    @Test
    public void aWakeMustHaveStartedAFetch() {
        List<PushEvent> l = fullRun("connector", 1);
        l.set(1, ok("connector", 1, "wake", 2, 40).put("fetch_started", false));
        assertEquals(Verdict.NOT_RUN, EncryptionAssessment.evaluate(l, sums(1, LINE)).verdict);
    }

    @Test
    public void onlyTheLatestSessionOfASourceCounts() {
        List<PushEvent> l = fullRun("connector", 1);
        l.add(garbage("connector", 2, 100, true)); // a later, broken session
        assertEquals(Verdict.FAIL, EncryptionAssessment.evaluate(l, sums(1, LINE)).verdict);
    }

    @Test
    public void aDuplicateDeliveryIsCountedOnce() {
        List<PushEvent> l = fullRun("connector", 1);
        l.add(l.get(2));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(Verdict.PASS, r.verdict);
        assertEquals("9", value(r, "summary.connector.decrypted_messages"));
    }

    @Test
    public void aFailingConnectorRunFailsEvenIfTheHarnessKeysWork() {
        List<PushEvent> l = fullRun("harness", 1);
        List<PushEvent> c = fullRun("connector", 2);
        c.removeAll(new ArrayList<>(c.subList(0, 5)));
        for (int i = 0; i < 5; i++) {
            c.add(garbage("connector", 2, 4000, false));
        }
        l.addAll(c);
        Map<Integer, SenderSummary> m = sums(1, LINE);
        m.put(2, SenderSummary.parse(LINE.replace("r1", "r2")));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, m);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("harness keys: complete"));
    }

    @Test
    public void aProbeThatArrivesCannotStandInForAGarbageMessage() {
        List<PushEvent> l = fullRun("connector", 1);
        l.remove(l.size() - 1); // one garbage message did not arrive ...
        l.add(garbage("connector", 1, 4200, false).put("raw_sha", "p9")); // ... the oversize probe did instead
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.NOT_RUN, r.verdict);
        assertTrue(r.reason, r.reason.contains("matched by hash): 2 of 3"));
    }

    /** The probe as the pinned server delivers it: accepted, cut to 4096 bytes, so another hash than the sender's. */
    private static PushEvent truncatedProbe(int session) {
        return garbage("connector", session, 4096, false).put("raw_sha", "cut");
    }

    @Test
    public void aTruncatedProbeIsReportedAsTruncatedAndPasses() {
        List<PushEvent> l = fullRun("connector", 1);
        l.add(truncatedProbe(1));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        assertTrue(value(r, "summary.connector.garbage_matched_by_hash"),
                value(r, "summary.connector.garbage_matched_by_hash").startsWith("3, probes matched 0, over-limit probes"));
        assertTrue(value(r, "summary.connector.garbage_matched_by_hash").contains("not garbage, not a failure) 1, unexplained undecryptable 0"));
    }

    @Test
    public void aTruncatedProbeIsNotCountedAsAGarbageMessage() {
        List<PushEvent> l = fullRun("connector", 1);
        l.remove(l.size() - 1); // one garbage message missing, the truncated probe arrived instead
        l.add(truncatedProbe(1));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.NOT_RUN, r.verdict);
        assertTrue(r.reason, r.reason.contains("matched by hash): 2 of 3"));
    }

    @Test
    public void aTruncatedProbeDoesNotMaskAMissingValidMessageAsFailure() {
        List<PushEvent> l = fullRun("connector", 1);
        l.remove(8); // a valid message did not arrive; the truncated probe must not turn that into a FAIL
        l.add(truncatedProbe(1));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.NOT_RUN, r.verdict);
    }

    @Test
    public void moreRecordSizedUndecryptableArrivalsThanProbesStayUnexplained() {
        List<PushEvent> l = fullRun("connector", 1);
        l.remove(8);
        l.add(truncatedProbe(1));
        l.add(garbage("connector", 1, 4096, false).put("raw_sha", "other")); // a second one: no probe left to explain it
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
    }

    @Test
    public void aTruncatedProbeThatWasActedOnStillFails() {
        List<PushEvent> l = fullRun("connector", 1);
        l.add(garbage("connector", 1, 4096, true).put("raw_sha", "cut"));
        assertEquals(Verdict.FAIL, EncryptionAssessment.evaluate(l, sums(1, LINE)).verdict);
    }

    @Test
    public void garbageIsCountedByTheHashOfTheDeliveredBytes() {
        List<PushEvent> l = fullRun("connector", 1);
        l.set(l.size() - 1, garbage("connector", 1, 190, false).put("raw_sha", "other"));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertTrue(r.reason, r.verdict != Verdict.PASS);
        assertEquals("2, probes matched 0, over-limit probes that arrived truncated to 4096 bytes (accepted, not refused; undecryptable, not garbage, not a failure) 0, unexplained undecryptable 1", value(r, "summary.connector.garbage_matched_by_hash"));
    }

    @Test
    public void aSenderLineWithoutTheHashListCannotPass() {
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(fullRun("connector", 1),
                sums(1, "G0-RESULT item=G0-3 run=r1 valid=9 garbage=3 probe=1"));
        assertTrue(r.reason, r.verdict != Verdict.PASS);
        assertTrue(r.reason, r.reason.contains("no garbage_sha list"));
    }

    @Test
    public void aReactionThatWasNotMeasuredIsNotADrop() {
        List<PushEvent> l = fullRun("connector", 1);
        PushEvent g = new PushEvent().put("key_source", "connector").put("session", 1).put("outcome", "undecryptable")
                .put("raw_len", 190).put("raw_sha", "g190"); // no acted field at all
        l.set(l.size() - 1, g);
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertTrue(r.reason, r.verdict != Verdict.PASS);
        assertTrue(r.reason, r.reason.contains("without a measured reaction"));
    }

    @Test
    public void theWakeFetchResultIsReportedBesideTheFetchStart() {
        List<PushEvent> l = fullRun("connector", 1);
        l.set(1, ok("connector", 1, "wake", 2, 40).put("fetch_started", true).put("fetch", "failed"));
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(l, sums(1, LINE));
        assertEquals("failed or no wake", value(r, "summary.connector.wake_fetch_result"));
    }

    @Test
    public void thePassTextSaysWhatDroppedMeans() {
        EncryptionAssessment.Result r = EncryptionAssessment.evaluate(fullRun("connector", 1), sums(1, LINE));
        assertTrue(r.reason, r.reason.contains("flagged undecryptable by the connector"));
        assertTrue(r.reason, r.reason.contains("product's own service code is not run"));
    }
}
