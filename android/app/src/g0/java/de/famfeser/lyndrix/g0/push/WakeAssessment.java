package de.famfeser.lyndrix.g0.push;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Suggested verdict of G0-1 (push wake under Doze), from the design table:
 * "screen off, 30+ min; with and without battery exemption; >= 30 wakes over two nights per condition" and
 * "p95 wake-to-fetch <= 15 s with exemption".
 *
 * <p>What the harness takes from that text:</p>
 * <ul>
 * <li>wake-to-fetch is the time from the sender's clock stamp to the end of the app's HTTPS fetch (a small
 * GET to the push server's health URL, the closest thing to the product's fetch that needs no backend);
 * a wake whose fetch failed, and a wake that never arrived, count as "never" (they sort after every number);</li>
 * <li>the judged condition is: screen off, not charging, at least {@link #MIN_IDLE_MINUTES} minutes since the idle
 * phase was started, battery optimisation switched off for the test app. The same without the exemption is the
 * second condition, for which the design names no threshold;</li>
 * <li>"over two nights": the wakes of a condition must fall on at least {@link #MIN_NIGHTS} different nights
 * (a night is the local date of the time minus 12 hours);</li>
 * <li>Doze: the design asks for the wake under Doze, so the judged condition also needs at least one wake that
 * the phone received while {@code isDeviceIdleMode()} was true. The design gives no number for that share; this
 * harness only refuses to call an idle run without any observed Doze a pass.</li>
 * </ul>
 */
public final class WakeAssessment {

    public static final int MIN_WAKES = 30;
    public static final int MIN_NIGHTS = 2;
    public static final long MIN_IDLE_MINUTES = 30;
    /** Largest change of the phone-to-sender clock offset between the start and the end of a night. */
    public static final long MAX_CLOCK_DRIFT_MS = 1_000;

    /** Harness rule (the design gives no number): wakes of the judged condition that must have come in Doze. */
    public static final int MIN_DOZE_WAKES = 10;
    public static final long P95_LIMIT_MS = 15_000;
    /** Clocks of sender and phone may differ by this much before a delay is not trusted. */
    public static final long CLOCK_TOLERANCE_MS = 2_000;

    public static final String NO_THRESHOLD = "no threshold in the design";

    public enum Group {
        SCREEN_ON("screen_on"),
        CHARGING("screen_off_charging"),
        SCREEN_OFF_SHORT("screen_off_under_30_min"),
        IDLE_EXEMPT("idle_30_min_with_exemption"),
        IDLE_NOT_EXEMPT("idle_30_min_without_exemption"),
        IDLE_MIXED_EXEMPTION("idle_30_min_one_app_exempt_other_not"),
        IDLE_EXEMPTION_UNKNOWN("idle_30_min_exemption_unknown");

        public final String key;

        Group(String key) {
            this.key = key;
        }
    }

    public static final class Result {
        public final Verdict verdict;
        public final String reason;
        public final List<Measurement> summary;

        Result(Verdict verdict, String reason, List<Measurement> summary) {
            this.verdict = verdict;
            this.reason = reason;
            this.summary = summary;
        }
    }

    private WakeAssessment() {
    }

    /** What the phone and the sender's result line say about one night (one session of the item). */
    public static final class Night {
        public final int session;
        /** The sender's result line of this night, or null if the tester has not recorded it. */
        public final SenderSummary sender;
        /** Phone clock minus server clock at the start and the end of the night; null when not measured. */
        public final Long phoneClockStartMs;
        public final Long phoneClockEndMs;
        /** Battery-optimisation exemption of the test app and the distributor when the night started (-1 unknown). */
        public final int exemptApp;
        public final int exemptDist;
        /** Local date label of the night, for counting nights even when nothing arrived. */
        public final String night;

        public Night(int session, SenderSummary sender, Long phoneClockStartMs, Long phoneClockEndMs, int exemptApp,
                     int exemptDist, String night) {
            this.session = session;
            this.sender = sender;
            this.phoneClockStartMs = phoneClockStartMs;
            this.phoneClockEndMs = phoneClockEndMs;
            this.exemptApp = exemptApp;
            this.exemptDist = exemptDist;
            this.night = night == null ? "" : night;
        }
    }

    /** The condition a pair of exemption flags stands for (both apps decide: the distributor holds the connection). */
    static Group exemptionGroup(int app, int dist) {
        if (app < 0 || dist < 0) {
            return Group.IDLE_EXEMPTION_UNKNOWN;
        }
        if (app == 1 && dist == 1) {
            return Group.IDLE_EXEMPT;
        }
        if (app == 0 && dist == 0) {
            return Group.IDLE_NOT_EXEMPT;
        }
        return Group.IDLE_MIXED_EXEMPTION;
    }

    /** Which condition a received wake belongs to. */
    public static Group groupOf(PushEvent e) {
        if (e.getBool("interactive")) {
            return Group.SCREEN_ON;
        }
        if (e.getBool("charging")) {
            return Group.CHARGING;
        }
        // Minutes since the last screen-off event the app saw (not since a button); -1 when it is not known.
        if (e.getLong("screen_off_min", -1) < MIN_IDLE_MINUTES) {
            return Group.SCREEN_OFF_SHORT;
        }
        return exemptionGroup(e.getTri("exempt_app"), e.getTri("exempt_dist"));
    }

    /** Wake-to-fetch in ms on the sender's clock (offset removed), or {@link Percentile#NEVER} when the fetch failed. */
    static long wakeToFetch(PushEvent e, long phoneMinusSenderMs) {
        if (!"ok".equals(e.get("fetch"))) {
            return Percentile.NEVER;
        }
        long done = e.getLong("fetch_done", -1);
        long sent = e.getLong("sent", -1);
        return done < 0 || sent < 0 ? Percentile.NEVER : done - sent - phoneMinusSenderMs;
    }

    private static final class Bucket {
        final List<Long> values = new ArrayList<>();
        final List<Long> dozeValues = new ArrayList<>();
        final List<Long> arrivalDelays = new ArrayList<>();
        final Set<String> nights = new HashSet<>();
        int doze;
        int blind;
        int fetchFailed;
        int lost;
        int arrived;
        int zeroArrivalNights;

        int n() {
            return values.size();
        }
    }

    private static boolean isTiming(PushEvent e) {
        return "decrypted".equals(e.get("outcome")) && PushPayload.KIND_TIMING.equals(e.get("kind"));
    }

    /**
     * @param events the recorded messages in arrival order
     * @param nights one entry per night (session) the tester started, with the sender's result line if recorded
     */
    public static Result evaluate(List<PushEvent> events, List<Night> nights) {
        Map<Group, Bucket> buckets = new LinkedHashMap<>();
        for (Group g : Group.values()) {
            buckets.put(g, new Bucket());
        }
        List<String> blockers = new ArrayList<>();
        List<String> infra = new ArrayList<>();
        List<Measurement> nightLines = new ArrayList<>();
        Set<Integer> known = new HashSet<>();
        int duplicates = 0;
        int foreign = 0;
        long maxDrift = 0;
        for (Night n : nights) {
            known.add(n.session);
            String tag = "night " + n.session;
            if (n.sender == null) {
                blockers.add(tag + ": no sender summary recorded (run id and count); a night without it cannot pass");
                nightLines.add(new Measurement("night." + n.session, "no sender summary; its wakes are not counted"));
                continue;
            }
            String run = n.sender.get("run");
            int sent = n.sender.getInt("sent", -1);
            int accepted = n.sender.getInt("accepted", sent);
            if (run.isEmpty() || sent <= 0) {
                blockers.add(tag + ": the sender summary has no run id or no count of sent messages");
                nightLines.add(new Measurement("night." + n.session, "sender summary unusable: " + n.sender.line()));
                continue;
            }
            if (accepted < sent) {
                infra.add(tag + ": the server refused " + (sent - accepted) + " of the sender's " + sent
                        + " messages (test infrastructure, not a phone loss)");
            }
            // Cross-check the typed line against the messages themselves: every payload carries its run id, its
            // number and the run's total, so a mistyped count or a line pasted for another night is caught.
            String crossCheck = crossCheck(events, n.session, run, sent);
            if (crossCheck != null) {
                blockers.add(tag + ": " + crossCheck + "; the night is invalid");
                nightLines.add(new Measurement("night." + n.session, "run " + run + ": INVALID, " + crossCheck));
                continue;
            }
            Map<Integer, PushEvent> bySeq = new LinkedHashMap<>();
            for (PushEvent e : events) {
                if (!isTiming(e) || e.getLong("session", 0) != n.session) {
                    continue;
                }
                int seq = (int) e.getLong("seq", -1);
                if (!run.equals(e.get("run")) || seq < 1 || seq > sent) {
                    foreign++;
                    continue;
                }
                if (bySeq.containsKey(seq)) {
                    duplicates++;
                    continue;
                }
                bySeq.put(seq, e);
            }
            int arrived = bySeq.size();
            int lost = Math.max(0, accepted - arrived);
            if (arrived == 0) {
                // Nothing arrived all night (the distributor was killed, the exemption did not hold, ...): measured.
                Group g = exemptionGroup(n.exemptApp, n.exemptDist);
                Bucket b = buckets.get(g);
                for (int i = 0; i < accepted; i++) {
                    b.values.add(Percentile.NEVER);
                }
                b.lost += accepted;
                b.zeroArrivalNights++;
                if (!n.night.isEmpty()) {
                    b.nights.add(n.night);
                }
                nightLines.add(new Measurement("night." + n.session, "run " + run + ": sent " + sent + ", accepted "
                        + accepted + ", arrived 0, lost " + accepted + " (condition at the start: " + g.key + ")"));
                continue;
            }
            // Clocks: phone and sender are both compared with the test server, at the start and at the end.
            Long ss = n.sender.getLongOrNull("clock_start");
            Long se = n.sender.getLongOrNull("clock_end");
            if (n.phoneClockStartMs == null || n.phoneClockEndMs == null || ss == null || se == null) {
                blockers.add(tag + ": clock offset unknown (phone start " + known(n.phoneClockStartMs) + ", phone end "
                        + known(n.phoneClockEndMs) + ", sender start " + known(ss) + ", sender end " + known(se)
                        + "); the night is invalid");
                nightLines.add(new Measurement("night." + n.session, "run " + run + ": INVALID, clock offset unknown"));
                continue;
            }
            long relStart = n.phoneClockStartMs - ss;
            long relEnd = n.phoneClockEndMs - se;
            long drift = ClockOffset.drift(relStart, relEnd);
            if (drift > MAX_CLOCK_DRIFT_MS) {
                blockers.add(tag + ": the clocks drifted by " + drift + " ms during the night (limit "
                        + MAX_CLOCK_DRIFT_MS + " ms); the night is invalid");
                nightLines.add(new Measurement("night." + n.session, "run " + run + ": INVALID, clock drift " + drift
                        + " ms"));
                continue;
            }
            maxDrift = Math.max(maxDrift, drift);
            long rel = (relStart + relEnd) / 2;
            boolean impossible = false;
            for (PushEvent e : bySeq.values()) {
                if (e.getLong("t", 0) - e.getLong("sent", 0) - rel < -CLOCK_TOLERANCE_MS) {
                    impossible = true;
                }
            }
            if (impossible) {
                blockers.add(tag + ": a wake arrived before it was sent even after the clock correction; the night "
                        + "is invalid");
                nightLines.add(new Measurement("night." + n.session, "run " + run + ": INVALID, arrival before sending"));
                continue;
            }
            Map<Group, Integer> byGroup = new HashMap<>();
            for (PushEvent e : bySeq.values()) {
                Group g = groupOf(e);
                byGroup.put(g, 1 + (byGroup.containsKey(g) ? byGroup.get(g) : 0));
                Bucket b = buckets.get(g);
                b.arrived++;
                b.arrivalDelays.add(e.getLong("t", 0) - e.getLong("sent", 0) - rel);
                long w = wakeToFetch(e, rel);
                b.values.add(w);
                if (w == Percentile.NEVER) {
                    b.fetchFailed++;
                }
                // The process is younger than the screen-off time it reports: screen events in between were not seen.
                if (e.getLong("proc_up_ms", Long.MAX_VALUE) < e.getLong("screen_off_min", 0) * 60_000L) {
                    b.blind++;
                }
                if (e.getBool("idle")) {
                    b.doze++;
                    b.dozeValues.add(w);
                }
                String night = e.get("night");
                if (!night.isEmpty()) {
                    b.nights.add(night);
                }
            }
            if (lost > 0) {
                Bucket b = buckets.get(dominant(byGroup));
                for (int i = 0; i < lost; i++) {
                    b.values.add(Percentile.NEVER);
                }
                b.lost += lost;
            }
            nightLines.add(new Measurement("night." + n.session, "run " + run + ": sent " + sent + ", accepted "
                    + accepted + ", arrived " + arrived + ", lost " + lost + "; phone minus sender clock "
                    + relStart + " ms at the start, " + relEnd + " ms at the end (drift " + drift + " ms, removed from "
                    + "every delay)"));
        }
        int unassigned = 0;
        for (PushEvent e : events) {
            if (isTiming(e) && !known.contains((int) e.getLong("session", 0))) {
                unassigned++;
            }
        }

        List<Measurement> out = new ArrayList<>();
        out.add(new Measurement("criterion.p95_limit_ms", P95_LIMIT_MS + " (design: p95 wake-to-fetch, with exemption)"));
        out.add(new Measurement("criterion.trials", ">= " + MIN_WAKES + " wakes over >= " + MIN_NIGHTS
                + " nights per condition (design)"));
        out.add(new Measurement("criterion.without_exemption", NO_THRESHOLD + "; numbers reported"));
        out.add(new Measurement("criterion.screen_on_and_short_off", NO_THRESHOLD + "; numbers reported"));
        out.add(new Measurement("criterion.exemption", "with exemption = battery optimisation off for the test app AND "
                + "the distributor app; without = on for both; one of each is listed apart and judged by nothing"));
        out.add(new Measurement("criterion.doze_observed", "HARNESS RULE, not in the design (no number there): at "
                + "least " + MIN_DOZE_WAKES + " wakes of the judged condition received with isDeviceIdleMode() true, and "
                + "the p95 of those Doze-only wakes <= " + P95_LIMIT_MS + " ms; fewer: changed, not enough wakes in Doze "
                + "to judge; the counts are reported"));
        out.add(new Measurement("criterion.wake_to_fetch", "sender clock stamp to end of the HTTPS fetch, the measured "
                + "phone-to-sender clock offset removed; a failed fetch or a lost wake counts as never"));
        out.add(new Measurement("criterion.lost_wakes", "sent (from the sender's result line) minus received; a night "
                + "without a sender line cannot pass, a night with zero arrivals is a failure of the exempt condition"));
        out.add(new Measurement("criterion.screen_off", "minutes since the last screen-off event the app saw, not since "
                + "a button; the app sees screen events while its process lives (a screen-on while it was dead is not seen)"));
        out.addAll(nightLines);
        if (duplicates > 0) {
            out.add(new Measurement("summary.duplicates_ignored", String.valueOf(duplicates)));
        }
        if (foreign > 0) {
            out.add(new Measurement("summary.other_run_or_number_ignored", String.valueOf(foreign)));
        }
        if (unassigned > 0) {
            out.add(new Measurement("summary.wakes_outside_a_started_night", unassigned + " (not counted; start a night "
                    + "with button 1 before the sender runs)"));
        }
        for (Map.Entry<Group, Bucket> en : buckets.entrySet()) {
            Bucket b = en.getValue();
            if (b.n() == 0) {
                continue;
            }
            String p = "summary." + en.getKey().key + ".";
            long[] v = toArray(b.values);
            out.add(new Measurement(p + "wakes", b.n() + " (arrived " + b.arrived + ", lost " + b.lost
                    + ", fetch failed " + b.fetchFailed + ")"));
            out.add(new Measurement(p + "wake_to_fetch_p50_ms", fmt(Percentile.of(v, 0.5))));
            out.add(new Measurement(p + "wake_to_fetch_p95_ms", fmt(Percentile.of(v, 0.95))));
            out.add(new Measurement(p + "wake_to_fetch_max_ms", fmt(Percentile.of(v, 1.0))));
            if (!b.arrivalDelays.isEmpty()) {
                long[] a = toArray(b.arrivalDelays);
                out.add(new Measurement(p + "arrival_delay_min_median_max_ms", Percentile.of(a, 0.0) + " / "
                        + Percentile.of(a, 0.5) + " / " + Percentile.of(a, 1.0)));
            }
            out.add(new Measurement(p + "nights", String.valueOf(b.nights.size())));
            out.add(new Measurement(p + "received_in_doze", b.doze + " of " + b.arrived + " received"));
            if (b.blind > 0) {
                out.add(new Measurement(p + "screen_off_not_observed_throughout", b.blind + " of " + b.arrived
                        + " received: the app's process started after the last screen-off it knows, so a screen-on "
                        + "in between would not have been seen"));
            }
            if (!b.dozeValues.isEmpty()) {
                out.add(new Measurement(p + "wake_to_fetch_p95_doze_only_ms", fmt(Percentile.of(toArray(b.dozeValues), 0.95))));
            }
        }

        Bucket ex = buckets.get(Group.IDLE_EXEMPT);
        Bucket no = buckets.get(Group.IDLE_NOT_EXEMPT);
        if (!infra.isEmpty()) {
            return new Result(Verdict.NOT_RUN, "test infrastructure problem, not a phone result: " + join(infra)
                    + "; fix the server or the sender and run the night again", out);
        }
        if (ex.zeroArrivalNights > 0) {
            return new Result(Verdict.FAIL, ex.zeroArrivalNights + " night(s) with the exemption on both apps, in "
                    + "which the sender's messages were accepted but nothing arrived on the phone (measured from the "
                    + "sender's count); the design's fallback is to revisit FCM; check first that the distributor "
                    + "was not killed by the phone's own task killer and say so in the notes", out);
        }
        if (ex.n() < MIN_WAKES || ex.nights.size() < MIN_NIGHTS) {
            return new Result(Verdict.NOT_RUN, "not enough measured: with exemption " + ex.n() + " of " + MIN_WAKES
                    + " wakes over " + ex.nights.size() + " of " + MIN_NIGHTS + " nights (screen off 30 minutes or "
                    + "more, not charging, battery optimisation off for the test app and the distributor)"
                    + (blockers.isEmpty() ? "" : "; " + join(blockers)) + "; numbers are listed below", out);
        }
        long p95 = Percentile.of(toArray(ex.values), 0.95);
        if (p95 == Percentile.NEVER || p95 > P95_LIMIT_MS) {
            return new Result(Verdict.FAIL, "p95 wake-to-fetch with exemption is "
                    + (p95 == Percentile.NEVER ? "never (lost or failed wakes above 5 percent)" : p95 + " ms")
                    + ", the design allows " + P95_LIMIT_MS + " ms; the design's fallback is to revisit FCM", out);
        }
        if (!blockers.isEmpty()) {
            return new Result(Verdict.CHANGED, "partial: p95 with exemption is " + p95 + " ms over the valid nights, but "
                    + join(blockers), out);
        }
        long dozeP95 = ex.dozeValues.isEmpty() ? Percentile.NEVER : Percentile.of(toArray(ex.dozeValues), 0.95);
        if (ex.doze >= MIN_DOZE_WAKES && (dozeP95 == Percentile.NEVER || dozeP95 > P95_LIMIT_MS)) {
            return new Result(Verdict.FAIL, "HARNESS RULE (not in the design): p95 of the " + ex.doze + " wakes "
                    + "received in Doze with exemption is " + (dozeP95 == Percentile.NEVER ? "never" : dozeP95 + " ms")
                    + ", above " + P95_LIMIT_MS + " ms (all wakes together: " + p95 + " ms); the design's fallback "
                    + "is to revisit FCM", out);
        }
        if (ex.doze < MIN_DOZE_WAKES) {
            return new Result(Verdict.CHANGED, "not enough wakes in Doze to judge: " + ex.doze + " of " + ex.arrived
                    + " received wakes with exemption came while the phone reported deep idle (Doze), the harness "
                    + "rule (not in the design) needs " + MIN_DOZE_WAKES + "; p95 over all wakes is " + p95
                    + " ms; leave the phone still, unplugged and with the screen off for longer and repeat", out);
        }
        if (p95 + maxDrift > P95_LIMIT_MS) {
            return new Result(Verdict.CHANGED, "p95 with exemption is " + p95 + " ms, but the clocks drifted by up to "
                    + maxDrift + " ms during the nights, so it cannot be told to be within " + P95_LIMIT_MS
                    + " ms; repeat with better synchronised clocks", out);
        }
        if (no.n() < MIN_WAKES || no.nights.size() < MIN_NIGHTS) {
            return new Result(Verdict.CHANGED, "partial: p95 with exemption is " + p95 + " ms (limit " + P95_LIMIT_MS
                    + " ms); the condition without exemption has " + no.n() + " of " + MIN_WAKES + " wakes over "
                    + no.nights.size() + " of " + MIN_NIGHTS + " nights (" + NO_THRESHOLD + ", but the design asks "
                    + "for the trials)", out);
        }
        long p95No = Percentile.of(toArray(no.values), 0.95);
        return new Result(Verdict.PASS, "p95 wake-to-fetch with exemption " + p95 + " ms <= " + P95_LIMIT_MS
                + " ms over " + ex.n() + " wakes and " + ex.nights.size() + " nights, " + ex.doze + " of them received "
                + "in Doze (harness rule: at least " + MIN_DOZE_WAKES + ", p95 of those " + dozeP95 + " ms, also <= "
                + P95_LIMIT_MS + " ms); clock drift up to " + maxDrift + " ms was allowed for; without exemption p95 " + fmt(p95No) + " ms (" + NO_THRESHOLD
                + ")", out);
    }

    /** Why the typed sender line cannot be right given the received payloads of the night, or null. */
    static String crossCheck(List<PushEvent> events, int session, String run, int sent) {
        boolean any = false;
        boolean runSeen = false;
        int maxSeq = 0;
        int maxTotal = 0;
        String otherRun = "";
        for (PushEvent e : events) {
            if (!isTiming(e) || e.getLong("session", 0) != session) {
                continue;
            }
            any = true;
            if (!run.equals(e.get("run"))) {
                otherRun = e.get("run");
                continue;
            }
            runSeen = true;
            maxSeq = Math.max(maxSeq, (int) e.getLong("seq", 0));
            maxTotal = Math.max(maxTotal, (int) e.getLong("total", 0));
        }
        if (!any) {
            return null; // nothing arrived: the typed value stands (a zero-arrival night is a measured result)
        }
        if (!runSeen) {
            return "the typed run id (" + run + ") matches none of the messages received in this night (they carry run "
                    + otherRun + "): the sender line belongs to another night";
        }
        if (maxTotal != sent || maxSeq > sent) {
            return "the sender line says " + sent + " sent but the messages say the run had " + maxTotal
                    + " (highest number seen " + maxSeq + "): the line was typed wrongly or belongs to another run";
        }
        return null;
    }

    private static String known(Long v) {
        return v == null ? "unknown" : v + " ms";
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String s : parts) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(s);
        }
        return sb.toString();
    }

    private static Group dominant(Map<Group, Integer> byGroup) {
        Group best = Group.IDLE_EXEMPT;
        int count = -1;
        for (Group g : Group.values()) {
            int c = byGroup.containsKey(g) ? byGroup.get(g) : 0;
            if (c >= count) { // a tie goes to the idler condition
                count = c;
                best = g;
            }
        }
        return best;
    }

    private static long[] toArray(List<Long> list) {
        long[] a = new long[list.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = list.get(i);
        }
        return a;
    }

    private static String fmt(long v) {
        return v == Percentile.NEVER ? "never" : v < 0 ? "n/a" : String.valueOf(v);
    }
}
