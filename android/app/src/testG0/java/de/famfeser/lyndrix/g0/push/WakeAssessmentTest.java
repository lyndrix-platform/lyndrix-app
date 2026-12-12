package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class WakeAssessmentTest {

    private static final long T0 = 1_700_000_000_000L;

    /** An idle wake in session {@code session}: screen off 40 min, not charging, both apps exempt by default. */
    private static PushEvent wake(int session, String run, int seq, long delayMs, String night, boolean doze) {
        return new PushEvent().put("outcome", "decrypted").put("kind", "timing").put("run", run).put("seq", seq)
                .put("session", session).put("total", 15).put("sent", T0 + seq * 1000L).put("t", T0 + seq * 1000L + 500)
                .put("fetch", "ok").put("fetch_done", T0 + seq * 1000L + delayMs).put("interactive", false)
                .put("charging", false).put("screen_off_min", 40).put("exempt_app", 1).put("exempt_dist", 1)
                .put("night", night).put("idle", doze);
    }

    private static List<PushEvent> night(int session, String run, int n, long delayMs, String date, boolean doze) {
        List<PushEvent> l = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            l.add(wake(session, run, i, delayMs + i * 10, date, doze).put("total", n));
        }
        return l;
    }

    /** The messages of a run carry the run's total, also when some of them never arrived. */
    private static List<PushEvent> total(List<PushEvent> l, int total) {
        for (PushEvent e : l) {
            e.put("total", total);
        }
        return l;
    }

    private static SenderSummary line(String run, int sent, int accepted, long clockStart, long clockEnd) {
        return SenderSummary.parse("G0-RESULT item=G0-1 run=" + run + " sent=" + sent + " accepted=" + accepted
                + " first=" + T0 + " last=" + (T0 + 20_000) + " clock_start=" + clockStart + " clock_end=" + clockEnd);
    }

    /** Phone and sender both on the server's time: offsets 0. */
    private static WakeAssessment.Night valid(int session, String run, int sent, String date, int exApp, int exDist) {
        return new WakeAssessment.Night(session, line(run, sent, sent, 0, 0), 0L, 0L, exApp, exDist, date);
    }

    /** Two exempt nights of 15 wakes and two non-exempt nights of 15 wakes, all valid. */
    private static List<WakeAssessment.Night> fourNights() {
        List<WakeAssessment.Night> l = new ArrayList<>();
        l.add(valid(1, "e1", 15, "2026-12-01", 1, 1));
        l.add(valid(2, "e2", 15, "2026-12-02", 1, 1));
        l.add(valid(3, "n1", 15, "2026-12-03", 0, 0));
        l.add(valid(4, "n2", 15, "2026-12-04", 0, 0));
        return l;
    }

    private static List<PushEvent> fourNightEvents(long exemptDelay, long plainDelay) {
        List<PushEvent> l = new ArrayList<>();
        l.addAll(night(1, "e1", 15, exemptDelay, "2026-12-01", true));
        l.addAll(night(2, "e2", 15, exemptDelay, "2026-12-02", true));
        for (PushEvent e : night(3, "n1", 15, plainDelay, "2026-12-03", true)) {
            l.add(e.put("exempt_app", 0).put("exempt_dist", 0));
        }
        for (PushEvent e : night(4, "n2", 15, plainDelay, "2026-12-04", true)) {
            l.add(e.put("exempt_app", 0).put("exempt_dist", 0));
        }
        return l;
    }

    private static String value(WakeAssessment.Result r, String key) {
        for (Measurement m : r.summary) {
            if (m.key.equals(key)) {
                return m.value;
            }
        }
        return null;
    }

    @Test
    public void passNeedsBothConditionsWithTrialsAndOnlyJudgesTheExemptOne() {
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 40_000), fourNights());
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        assertTrue(r.reason, r.reason.contains("no threshold in the design"));
        assertEquals("30 (arrived 30, lost 0, fetch failed 0)", value(r, "summary.idle_30_min_with_exemption.wakes"));
        assertEquals("2", value(r, "summary.idle_30_min_with_exemption.nights"));
        assertEquals("30 of 30 received", value(r, "summary.idle_30_min_with_exemption.received_in_doze"));
    }

    @Test
    public void withoutTheSecondConditionTheResultIsPartial() {
        List<WakeAssessment.Night> n = fourNights().subList(0, 2);
        List<PushEvent> e = fourNightEvents(3000, 3000).subList(0, 30);
        WakeAssessment.Result r = WakeAssessment.evaluate(e, n);
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("without exemption has 0 of 30"));
    }

    @Test
    public void p95OverTheLimitFails() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        for (int i = 0; i < 3; i++) {
            l.set(27 + i, wake(2, "e2", 13 + i, 20_000 + i * 1000, "2026-12-02", true));
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("15000"));
    }

    @Test
    public void exactlyTheLimitPasses() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        for (int i = 0; i < 30; i++) {
            PushEvent e = l.get(i);
            l.set(i, wake(i < 15 ? 1 : 2, i < 15 ? "e1" : "e2", (i % 15) + 1, 15_000, i < 15 ? "2026-12-01" : "2026-12-02", true));
        }
        assertEquals(Verdict.PASS, WakeAssessment.evaluate(l, fourNights()).verdict);
    }

    // --- G0B-1: what was sent -------------------------------------------------------------------------------------

    @Test
    public void aNightWithZeroArrivalsIsAMeasuredFailure() {
        List<PushEvent> l = new ArrayList<>(night(1, "e1", 15, 3000, "2026-12-01", true));
        List<WakeAssessment.Night> n = new ArrayList<>();
        n.add(valid(1, "e1", 15, "2026-12-01", 1, 1));
        n.add(valid(2, "e2", 15, "2026-12-02", 1, 1)); // the distributor was killed: nothing arrived in night 2
        WakeAssessment.Result r = WakeAssessment.evaluate(l, n);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("nothing arrived"));
        assertEquals("30 (arrived 15, lost 15, fetch failed 0)", value(r, "summary.idle_30_min_with_exemption.wakes"));
    }

    @Test
    public void aFailingNightCannotHideBehindGoodNights() {
        // 3 good nights of 15 and one night of nothing: the p95 of the others would pass, the night decides.
        List<PushEvent> l = new ArrayList<>();
        List<WakeAssessment.Night> n = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            l.addAll(night(i, "e" + i, 15, 2000, "2026-12-0" + i, true));
            n.add(valid(i, "e" + i, 15, "2026-12-0" + i, 1, 1));
        }
        n.add(valid(4, "e4", 15, "2026-12-04", 1, 1));
        assertEquals(Verdict.FAIL, WakeAssessment.evaluate(l, n).verdict);
    }

    @Test
    public void aNightWithoutASenderSummaryCannotPass() {
        List<WakeAssessment.Night> n = fourNights();
        n.set(3, new WakeAssessment.Night(4, null, 0L, 0L, 0, 0, "2026-12-04"));
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), n);
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("night 4: no sender summary"));
    }

    @Test
    public void aMissingSummaryOfTheBadNightCannotBeUsedToHideIt() {
        List<WakeAssessment.Night> n = fourNights();
        n.set(1, new WakeAssessment.Night(2, null, 0L, 0L, 1, 1, "2026-12-02"));
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), n);
        assertTrue(r.reason, r.verdict != Verdict.PASS);
    }

    @Test
    public void lostWakesAreSentMinusReceived() {
        List<PushEvent> l = new ArrayList<>(total(night(1, "e1", 14, 1000, "2026-12-01", true), 15));
        l.addAll(night(2, "e2", 15, 1000, "2026-12-02", true));
        List<WakeAssessment.Night> n = new ArrayList<>();
        n.add(valid(1, "e1", 15, "2026-12-01", 1, 1));
        n.add(valid(2, "e2", 15, "2026-12-02", 1, 1));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, n);
        assertEquals("30 (arrived 29, lost 1, fetch failed 0)", value(r, "summary.idle_30_min_with_exemption.wakes"));
        assertTrue(r.reason, r.verdict != Verdict.FAIL); // one in 30 is within the nearest-rank p95
    }

    @Test
    public void twoLostWakesInThirtyFailTheP95() {
        List<PushEvent> l = new ArrayList<>(total(night(1, "e1", 13, 1000, "2026-12-01", true), 15));
        l.addAll(night(2, "e2", 15, 1000, "2026-12-02", true));
        List<WakeAssessment.Night> n = new ArrayList<>();
        n.add(valid(1, "e1", 15, "2026-12-01", 1, 1));
        n.add(valid(2, "e2", 15, "2026-12-02", 1, 1));
        assertEquals(Verdict.FAIL, WakeAssessment.evaluate(l, n).verdict);
    }

    @Test
    public void refusedPublishesAreAnInfrastructureProblemNotALoss() {
        List<PushEvent> l = new ArrayList<>(total(night(1, "e1", 10, 1000, "2026-12-01", true), 15));
        List<WakeAssessment.Night> n = new ArrayList<>();
        n.add(new WakeAssessment.Night(1, line("e1", 15, 10, 0, 0), 0L, 0L, 1, 1, "2026-12-01"));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, n);
        assertEquals(r.reason, Verdict.NOT_RUN, r.verdict);
        assertTrue(r.reason, r.reason.contains("test infrastructure"));
        assertTrue(r.reason, r.reason.contains("refused 5 of the sender's 15"));
    }

    @Test
    public void wakesOfAnotherRunOrNumberAreIgnored() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        l.add(wake(1, "other", 1, 1000, "2026-12-01", true));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertEquals("1", value(r, "summary.other_run_or_number_ignored"));
        // a number above the typed count is no longer ignored: the line and the messages disagree (M1)
        l.add(wake(1, "e1", 99, 1000, "2026-12-01", true));
        r = WakeAssessment.evaluate(l, fourNights());
        assertTrue(r.reason, r.reason.contains("highest number seen 99") || value(r, "night.1").contains("INVALID"));
    }

    @Test
    public void wakesOutsideAStartedNightAreNotCounted() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        l.add(wake(0, "x", 1, 1000, "2026-12-05", true));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertTrue(value(r, "summary.wakes_outside_a_started_night").startsWith("1"));
    }

    // --- G0B-2: clocks --------------------------------------------------------------------------------------------

    @Test
    public void thePhoneClockOffsetIsRemovedFromEveryDelay() {
        // The phone's clock runs 20 s ahead of the server, the sender's is right: raw delays look like 23 s.
        List<PushEvent> l = fourNightEvents(3000, 3000);
        for (PushEvent e : l) {
            e.put("t", e.getLong("t", 0) + 20_000).put("fetch_done", e.getLong("fetch_done", 0) + 20_000);
        }
        List<WakeAssessment.Night> n = new ArrayList<>();
        n.add(new WakeAssessment.Night(1, line("e1", 15, 15, 0, 0), 20_000L, 20_000L, 1, 1, "2026-12-01"));
        n.add(new WakeAssessment.Night(2, line("e2", 15, 15, 0, 0), 20_000L, 20_000L, 1, 1, "2026-12-02"));
        n.add(new WakeAssessment.Night(3, line("n1", 15, 15, 0, 0), 20_000L, 20_000L, 0, 0, "2026-12-03"));
        n.add(new WakeAssessment.Night(4, line("n2", 15, 15, 0, 0), 20_000L, 20_000L, 0, 0, "2026-12-04"));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, n);
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        assertTrue(r.reason, r.reason.contains("p95 wake-to-fetch with exemption 3"));
    }

    @Test
    public void aPhoneClockBehindMakesNoFalsePass() {
        // The phone is 20 s behind, delays look short (and negative arrival is hidden): without the correction a
        // real 28 s delay would read 8 s. With the offset known the 28 s shows.
        List<PushEvent> l = fourNightEvents(28_000, 3000);
        for (PushEvent e : l) {
            e.put("t", e.getLong("t", 0) - 20_000).put("fetch_done", e.getLong("fetch_done", 0) - 20_000);
        }
        List<WakeAssessment.Night> n = new ArrayList<>();
        n.add(new WakeAssessment.Night(1, line("e1", 15, 15, 0, 0), -20_000L, -20_000L, 1, 1, "2026-12-01"));
        n.add(new WakeAssessment.Night(2, line("e2", 15, 15, 0, 0), -20_000L, -20_000L, 1, 1, "2026-12-02"));
        n.add(new WakeAssessment.Night(3, line("n1", 15, 15, 0, 0), -20_000L, -20_000L, 0, 0, "2026-12-03"));
        n.add(new WakeAssessment.Night(4, line("n2", 15, 15, 0, 0), -20_000L, -20_000L, 0, 0, "2026-12-04"));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, n);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
    }

    @Test
    public void anUnknownClockOffsetInvalidatesTheNight() {
        List<WakeAssessment.Night> n = fourNights();
        n.set(0, new WakeAssessment.Night(1, SenderSummary.parse("G0-RESULT item=G0-1 run=e1 sent=15 accepted=15"),
                0L, 0L, 1, 1, "2026-12-01"));
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), n);
        assertTrue(r.reason, r.verdict != Verdict.PASS);
        assertTrue(r.reason, r.reason.contains("clock offset unknown"));
    }

    @Test
    public void aPhoneOffsetNotMeasuredAtTheEndInvalidatesTheNight() {
        List<WakeAssessment.Night> n = fourNights();
        n.set(1, new WakeAssessment.Night(2, line("e2", 15, 15, 0, 0), 0L, null, 1, 1, "2026-12-02"));
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), n);
        assertTrue(r.reason, r.verdict != Verdict.PASS);
        assertTrue(r.reason, r.reason.contains("phone end unknown"));
    }

    @Test
    public void aClockThatDriftedMoreThanOneSecondInvalidatesTheNight() {
        List<WakeAssessment.Night> n = fourNights();
        n.set(0, new WakeAssessment.Night(1, line("e1", 15, 15, 0, 0), 0L, 1_500L, 1, 1, "2026-12-01"));
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), n);
        assertTrue(r.reason, r.verdict != Verdict.PASS);
        assertTrue(r.reason, r.reason.contains("drifted by 1500 ms"));
    }

    @Test
    public void aDriftOfExactlyOneSecondIsAccepted() {
        List<WakeAssessment.Night> n = fourNights();
        n.set(0, new WakeAssessment.Night(1, line("e1", 15, 15, 0, 0), 0L, 1_000L, 1, 1, "2026-12-01"));
        assertEquals(Verdict.PASS, WakeAssessment.evaluate(fourNightEvents(3000, 3000), n).verdict);
    }

    @Test
    public void arrivalDelaysAreReportedPerCondition() {
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), fourNights());
        assertEquals("500 / 500 / 500", value(r, "summary.idle_30_min_with_exemption.arrival_delay_min_median_max_ms"));
    }

    @Test
    public void anArrivalBeforeSendingEvenAfterTheCorrectionInvalidatesTheNight() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        l.set(0, wake(1, "e1", 1, 3000, "2026-12-01", true).put("t", T0 - 60_000));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertTrue(r.reason, r.verdict != Verdict.PASS);
        assertTrue(r.reason, r.reason.contains("arrived before it was sent"));
    }

    // --- G0B-3 / G0B-4 --------------------------------------------------------------------------------------------

    @Test
    public void idleWithoutAnyObservedDozeIsNotAPassAndSaysItIsAHarnessRule() {
        List<PushEvent> l = new ArrayList<>();
        for (PushEvent e : fourNightEvents(3000, 3000)) {
            l.add(e.put("idle", false));
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("harness rule"));
        assertTrue(r.reason, r.reason.contains("0 of 30"));
        assertTrue(value(r, "criterion.doze_observed").startsWith("HARNESS RULE"));
    }

    @Test
    public void theDozeCountAndTheDozeOnlyP95AreReported() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        l.get(0).put("idle", false);
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertEquals("29 of 30 received", value(r, "summary.idle_30_min_with_exemption.received_in_doze"));
        assertTrue(value(r, "summary.idle_30_min_with_exemption.wake_to_fetch_p95_doze_only_ms") != null);
    }

    @Test
    public void screenOffTimeComesFromTheLastScreenOffNotFromAButton() {
        // 20 minutes since the last screen-off: a short wait, not an idle wake, whatever the button said.
        List<PushEvent> l = fourNightEvents(3000, 3000);
        for (PushEvent e : l) {
            e.put("screen_off_min", 20);
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertEquals(Verdict.NOT_RUN, r.verdict);
        assertEquals("60 (arrived 60, lost 0, fetch failed 0)", value(r, "summary.screen_off_under_30_min.wakes"));
        PushEvent unknown = wake(1, "e1", 1, 1000, "2026-12-01", true).put("screen_off_min", -1);
        assertEquals(WakeAssessment.Group.SCREEN_OFF_SHORT, WakeAssessment.groupOf(unknown));
    }

    @Test
    public void bothAppsMustBeExemptForTheExemptCondition() {
        PushEvent e = wake(1, "e1", 1, 1000, "d", true).put("exempt_dist", 0);
        assertEquals(WakeAssessment.Group.IDLE_MIXED_EXEMPTION, WakeAssessment.groupOf(e));
        assertEquals(WakeAssessment.Group.IDLE_EXEMPT, WakeAssessment.groupOf(wake(1, "e1", 1, 1000, "d", true)));
        assertEquals(WakeAssessment.Group.IDLE_NOT_EXEMPT,
                WakeAssessment.groupOf(wake(1, "e1", 1, 1000, "d", true).put("exempt_app", 0).put("exempt_dist", 0)));
        assertEquals(WakeAssessment.Group.IDLE_MIXED_EXEMPTION,
                WakeAssessment.groupOf(wake(1, "e1", 1, 1000, "d", true).put("exempt_app", 0)));
        assertEquals(WakeAssessment.Group.IDLE_EXEMPTION_UNKNOWN,
                WakeAssessment.groupOf(wake(1, "e1", 1, 1000, "d", true).put("exempt_dist", -1)));
    }

    @Test
    public void aNightWithOnlyTheTestAppExemptIsNotJudgedAsExempt() {
        List<PushEvent> l = fourNightEvents(40_000, 3000);
        for (int i = 0; i < 30; i++) {
            l.get(i).put("exempt_dist", 0);
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertEquals(r.reason, Verdict.NOT_RUN, r.verdict);
        assertEquals("30 (arrived 30, lost 0, fetch failed 0)",
                value(r, "summary.idle_30_min_one_app_exempt_other_not.wakes"));
    }

    // --- unchanged rules --------------------------------------------------------------------------------------------

    @Test
    public void tooFewWakesOrTooFewNightsIsNotRun() {
        List<WakeAssessment.Night> one = new ArrayList<>();
        one.add(valid(1, "e1", 40, "2026-12-01", 1, 1));
        WakeAssessment.Result r = WakeAssessment.evaluate(night(1, "e1", 40, 1000, "2026-12-01", true), one);
        assertEquals(Verdict.NOT_RUN, r.verdict);
        assertTrue(r.reason, r.reason.contains("1 of 2 nights"));
        assertEquals(Verdict.NOT_RUN, WakeAssessment.evaluate(new ArrayList<PushEvent>(), new ArrayList<WakeAssessment.Night>()).verdict);
    }

    @Test
    public void aFailedFetchCountsAsNever() {
        List<PushEvent> l = fourNightEvents(1000, 1000);
        for (int i = 0; i < 2; i++) {
            l.get(i).put("fetch", "failed");
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("never"));
    }

    @Test
    public void wakesOutsideTheJudgedConditionAreOnlyReported() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        List<WakeAssessment.Night> n = fourNights();
        n.add(valid(5, "on", 5, "2026-12-05", 1, 1));
        for (int i = 1; i <= 5; i++) {
            l.add(wake(5, "on", i, 900_000, "2026-12-05", false).put("interactive", true).put("screen_off_min", 0).put("total", 5));
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l, n);
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        assertEquals("5 (arrived 5, lost 0, fetch failed 0)", value(r, "summary.screen_on.wakes"));
    }

    @Test
    public void chargingWakesAreOnlyReported() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        List<WakeAssessment.Night> n = fourNights();
        n.add(valid(5, "c", 1, "2026-12-05", 1, 1));
        l.add(wake(5, "c", 1, 90_000, "2026-12-05", true).put("charging", true).put("total", 1));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, n);
        assertEquals(Verdict.PASS, r.verdict);
        assertEquals("1 (arrived 1, lost 0, fetch failed 0)", value(r, "summary.screen_off_charging.wakes"));
    }

    @Test
    public void duplicatesAndUndecryptableAreIgnored() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        l.add(l.get(3));
        l.add(new PushEvent().put("outcome", "undecryptable").put("kind", "timing").put("run", "e1").put("session", 1));
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertEquals(Verdict.PASS, r.verdict);
        assertEquals("1", value(r, "summary.duplicates_ignored"));
    }

    @Test
    public void criteriaCarryTheDesignNumbersAndTheMissingOnes() {
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), fourNights());
        assertTrue(value(r, "criterion.p95_limit_ms").startsWith("15000"));
        assertTrue(value(r, "criterion.without_exemption").contains("no threshold in the design"));
        assertTrue(value(r, "criterion.screen_on_and_short_off").contains("no threshold in the design"));
        assertFalse(value(r, "criterion.exemption").isEmpty());
    }

    // --- M1: the typed line is checked against the messages ---------------------------------------------------------

    @Test
    public void aTypedCountThatIsTooLowBlocksTheNight() {
        List<WakeAssessment.Night> nights = fourNights();
        nights.set(0, valid(1, "e1", 12, "2026-12-01", 1, 1)); // the payloads say 15
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), nights);
        assertNotEquals(r.reason, Verdict.PASS, r.verdict);
        assertTrue(r.reason, r.reason.contains("night 1"));
        assertTrue(r.reason, r.reason.contains("says 12 sent but the messages say the run had 15"));
        assertTrue(value(r, "night.1").startsWith("run e1: INVALID"));
    }

    @Test
    public void aLineTypedForAnotherNightBlocksTheNight() {
        List<WakeAssessment.Night> nights = fourNights();
        nights.set(1, valid(2, "e1", 15, "2026-12-02", 1, 1)); // night 2's messages carry run e2
        WakeAssessment.Result r = WakeAssessment.evaluate(fourNightEvents(3000, 3000), nights);
        assertNotEquals(r.reason, Verdict.PASS, r.verdict);
        assertTrue(r.reason, r.reason.contains("matches none of the messages received in this night"));
    }

    @Test
    public void withoutAnyPayloadTheTypedValueStandsAndZeroArrivalsIsAMeasuredFail() {
        List<WakeAssessment.Night> nights = new ArrayList<>();
        nights.add(valid(1, "e1", 15, "2026-12-01", 1, 1));
        WakeAssessment.Result r = WakeAssessment.evaluate(new ArrayList<PushEvent>(), nights);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertEquals(null, WakeAssessment.crossCheck(new ArrayList<PushEvent>(), 1, "e1", 15));
    }

    @Test
    public void aCorrectLineIsNotBlocked() {
        assertEquals(null, WakeAssessment.crossCheck(night(1, "e1", 15, 1000, "d", true), 1, "e1", 15));
    }

    // --- M2: Doze rule of the harness ---------------------------------------------------------------------------------

    private static List<PushEvent> withDozeWakes(int dozeCount) {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        int seen = 0;
        for (PushEvent e : l) {
            if (e.getLong("exempt_app", 1) == 1) {
                e.put("idle", seen++ < dozeCount);
            }
        }
        return l;
    }

    @Test
    public void nineDozeWakesAreNotEnoughToJudge() {
        WakeAssessment.Result r = WakeAssessment.evaluate(withDozeWakes(9), fourNights());
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("not enough wakes in Doze to judge"));
        assertTrue(r.reason, r.reason.contains("9 of 30"));
    }

    @Test
    public void tenDozeWakesPass() {
        WakeAssessment.Result r = WakeAssessment.evaluate(withDozeWakes(10), fourNights());
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        assertTrue(r.reason, r.reason.contains("at least 10"));
    }

    @Test
    public void aSlowDozeP95FailsAsAHarnessRuleEvenWhenAllWakesTogetherPass() {
        // 2 exempt nights of 50 wakes: 10 in Doze, one of them slow (20 s); overall p95 stays fast.
        List<PushEvent> l = new ArrayList<>();
        List<WakeAssessment.Night> nights = new ArrayList<>();
        nights.add(valid(1, "e1", 50, "2026-12-01", 1, 1));
        nights.add(valid(2, "e2", 50, "2026-12-02", 1, 1));
        l.addAll(night(1, "e1", 50, 3000, "2026-12-01", false));
        l.addAll(night(2, "e2", 50, 3000, "2026-12-02", false));
        for (int i = 0; i < 10; i++) {
            l.get(i).put("idle", true);
        }
        l.get(0).put("fetch_done", l.get(0).getLong("sent", 0) + 20_000);
        WakeAssessment.Result r = WakeAssessment.evaluate(l, nights);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.startsWith("HARNESS RULE"));
    }

    @Test
    public void clockDriftIsAddedAsAMarginToTheLimit() {
        List<WakeAssessment.Night> nights = fourNights();
        // 14.5 s p95 and 900 ms drift on night 1: cannot be told to be within 15 s
        nights.set(0, new WakeAssessment.Night(1, line("e1", 15, 15, 0, 900), 0L, 0L, 1, 1, "2026-12-01"));
        List<PushEvent> l = fourNightEvents(14_400, 3000);
        WakeAssessment.Result r = WakeAssessment.evaluate(l, nights);
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("drifted"));
    }

    @Test
    public void wakesAfterAProcessRestartAreFlaggedAsNotObservedThroughout() {
        List<PushEvent> l = fourNightEvents(3000, 3000);
        l.get(0).put("proc_up_ms", 60_000L); // the process is 1 minute old, the screen went off 40 minutes ago
        WakeAssessment.Result r = WakeAssessment.evaluate(l, fourNights());
        assertTrue(value(r, "summary.idle_30_min_with_exemption.screen_off_not_observed_throughout").startsWith("1 of 30"));
    }
}
