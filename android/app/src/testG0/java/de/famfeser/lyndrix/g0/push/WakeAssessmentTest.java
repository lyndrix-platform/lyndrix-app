package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class WakeAssessmentTest {

    private static final long T0 = 1_700_000_000_000L;

    /** An idle wake: screen off, not charging, 40 idle minutes, delay in ms to the end of the fetch. */
    private static PushEvent wake(String run, int seq, int total, long delayMs, boolean exempt, String night,
                                  boolean doze) {
        return new PushEvent().put("outcome", "decrypted").put("kind", "timing").put("run", run).put("seq", seq)
                .put("total", total).put("sent", T0 + seq * 1000L).put("t", T0 + seq * 1000L + 500)
                .put("fetch", "ok").put("fetch_done", T0 + seq * 1000L + delayMs).put("interactive", false)
                .put("charging", false).put("idle_min", 40).put("exempt_app", exempt ? 1 : 0).put("night", night)
                .put("idle", doze);
    }

    private static List<PushEvent> batch(String run, int n, long delayMs, boolean exempt, boolean doze) {
        List<PushEvent> l = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            l.add(wake(run, i, n, delayMs + i * 10, exempt, i <= n / 2 ? "2026-12-01" : "2026-12-02", doze));
        }
        return l;
    }

    private static List<PushEvent> both(boolean withNoExemption) {
        List<PushEvent> l = batch("exe", 30, 3000, true, true);
        if (withNoExemption) {
            l.addAll(batch("noe", 30, 40_000, false, true));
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
        WakeAssessment.Result r = WakeAssessment.evaluate(both(true));
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        // The condition without exemption is slow (40 s) and has no threshold: it does not fail the item.
        assertTrue(r.reason, r.reason.contains("no threshold in the design"));
        assertEquals("30 (arrived 30, lost 0, fetch failed 0)", value(r, "summary.idle_30_min_with_exemption.wakes"));
        assertEquals("2", value(r, "summary.idle_30_min_with_exemption.nights"));
    }

    @Test
    public void withoutTheSecondConditionTheResultIsPartial() {
        WakeAssessment.Result r = WakeAssessment.evaluate(both(false));
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("without exemption has 0 of 30"));
    }

    @Test
    public void p95OverTheLimitFails() {
        List<PushEvent> l = batch("exe", 30, 3000, true, true);
        l.set(27, wake("exe", 28, 30, 20_000, true, "2026-12-02", true));
        l.set(28, wake("exe", 29, 30, 21_000, true, "2026-12-02", true));
        l.set(29, wake("exe", 30, 30, 22_000, true, "2026-12-02", true));
        WakeAssessment.Result r = WakeAssessment.evaluate(l);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("15000"));
    }

    @Test
    public void exactlyTheLimitPasses() {
        List<PushEvent> l = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            l.add(wake("exe", i, 30, 15_000, true, i < 16 ? "a" : "b", true));
        }
        l.addAll(batch("noe", 30, 1000, false, true));
        assertEquals(Verdict.PASS, WakeAssessment.evaluate(l).verdict);
    }

    @Test
    public void tooFewWakesOrTooFewNightsIsNotRun() {
        assertEquals(Verdict.NOT_RUN, WakeAssessment.evaluate(batch("exe", 29, 1000, true, true)).verdict);
        List<PushEvent> oneNight = new ArrayList<>();
        for (int i = 1; i <= 40; i++) {
            oneNight.add(wake("exe", i, 40, 1000, true, "2026-12-01", true));
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(oneNight);
        assertEquals(Verdict.NOT_RUN, r.verdict);
        assertTrue(r.reason, r.reason.contains("1 of 2 nights"));
        assertEquals(Verdict.NOT_RUN, WakeAssessment.evaluate(new ArrayList<PushEvent>()).verdict);
    }

    @Test
    public void lostWakesCountAsNever() {
        List<PushEvent> l = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            l.add(wake("exe", i, 33, 1000, true, i < 16 ? "a" : "b", true)); // the sender sent 33, 3 never arrived
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertEquals("33 (arrived 30, lost 3, fetch failed 0)", value(r, "summary.idle_30_min_with_exemption.wakes"));
    }

    @Test
    public void oneLostWakeInThirtyOneStillPasses() {
        List<PushEvent> l = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            l.add(wake("exe", i, 31, 1000, true, i < 16 ? "a" : "b", true));
        }
        l.addAll(batch("noe", 30, 1000, false, true));
        assertEquals(Verdict.PASS, WakeAssessment.evaluate(l).verdict);
    }

    @Test
    public void aFailedFetchCountsAsNever() {
        List<PushEvent> l = batch("exe", 30, 1000, true, true);
        for (int i = 0; i < 2; i++) {
            l.set(i, new PushEvent().put("outcome", "decrypted").put("kind", "timing").put("run", "exe")
                    .put("seq", i + 1).put("total", 30).put("sent", T0).put("t", T0 + 100).put("fetch", "failed")
                    .put("interactive", false).put("charging", false).put("idle_min", 60).put("exempt_app", 1)
                    .put("night", "2026-12-01").put("idle", true));
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("never"));
    }

    @Test
    public void idleWithoutAnyObservedDozeIsNotAPass() {
        List<PushEvent> l = batch("exe", 30, 3000, true, false);
        l.addAll(batch("noe", 30, 3000, false, false));
        WakeAssessment.Result r = WakeAssessment.evaluate(l);
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("Doze was not shown"));
    }

    @Test
    public void wakesOutsideTheJudgedConditionAreOnlyReported() {
        List<PushEvent> l = both(true);
        for (int i = 1; i <= 5; i++) {
            l.add(new PushEvent().put("outcome", "decrypted").put("kind", "timing").put("run", "on").put("seq", i)
                    .put("total", 5).put("sent", T0).put("t", T0 + 100).put("fetch", "ok").put("fetch_done", T0 + 900_000)
                    .put("interactive", true).put("charging", false).put("idle_min", 0).put("exempt_app", 1)
                    .put("night", "2026-12-01").put("idle", false));
        }
        l.add(wake("chg", 1, 1, 90_000, true, "2026-12-03", true).put("charging", true));
        l.add(wake("short", 1, 1, 90_000, true, "2026-12-03", true).put("idle_min", 29));
        WakeAssessment.Result r = WakeAssessment.evaluate(l);
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        assertEquals("5 (arrived 5, lost 0, fetch failed 0)", value(r, "summary.screen_on.wakes"));
        assertEquals("1 (arrived 1, lost 0, fetch failed 0)", value(r, "summary.screen_off_charging.wakes"));
        assertEquals("1 (arrived 1, lost 0, fetch failed 0)", value(r, "summary.screen_off_under_30_min.wakes"));
    }

    @Test
    public void unknownExemptionIsNeverCountedAsExempt() {
        List<PushEvent> l = batch("exe", 30, 1000, true, true);
        for (PushEvent e : l) {
            e.put("exempt_app", -1);
        }
        WakeAssessment.Result r = WakeAssessment.evaluate(l);
        assertEquals(Verdict.NOT_RUN, r.verdict);
        assertEquals("30 (arrived 30, lost 0, fetch failed 0)", value(r, "summary.idle_30_min_exemption_unknown.wakes"));
    }

    @Test
    public void differentClocksInvalidateTheNumbers() {
        List<PushEvent> l = both(true);
        l.add(new PushEvent().put("outcome", "decrypted").put("kind", "timing").put("run", "x").put("seq", 1)
                .put("total", 1).put("sent", T0 + 60_000).put("t", T0).put("fetch", "ok").put("fetch_done", T0 + 100)
                .put("interactive", true).put("charging", false).put("idle_min", 0).put("exempt_app", 1)
                .put("night", "n").put("idle", false));
        WakeAssessment.Result r = WakeAssessment.evaluate(l);
        assertEquals(r.reason, Verdict.NOT_RUN, r.verdict);
        assertTrue(r.reason, r.reason.contains("clocks"));
    }

    @Test
    public void duplicatesAndUndecryptableAreIgnored() {
        List<PushEvent> l = both(true);
        l.add(l.get(3));
        l.add(new PushEvent().put("outcome", "undecryptable").put("kind", "timing").put("run", "exe"));
        WakeAssessment.Result r = WakeAssessment.evaluate(l);
        assertEquals(Verdict.PASS, r.verdict);
        assertEquals("1", value(r, "summary.duplicates_ignored"));
    }

    @Test
    public void criteriaCarryTheDesignNumbersAndTheMissingOnes() {
        WakeAssessment.Result r = WakeAssessment.evaluate(both(true));
        assertTrue(value(r, "criterion.p95_limit_ms").startsWith("15000"));
        assertTrue(value(r, "criterion.without_exemption").contains("no threshold in the design"));
        assertTrue(value(r, "criterion.screen_on_and_short_off").contains("no threshold in the design"));
    }
}
