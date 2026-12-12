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

    /** Which condition a received wake belongs to. */
    public static Group groupOf(PushEvent e) {
        if (e.getBool("interactive")) {
            return Group.SCREEN_ON;
        }
        if (e.getBool("charging")) {
            return Group.CHARGING;
        }
        if (e.getLong("idle_min", -1) < MIN_IDLE_MINUTES) {
            return Group.SCREEN_OFF_SHORT;
        }
        int ex = e.getTri("exempt_app");
        return ex == 1 ? Group.IDLE_EXEMPT : ex == 0 ? Group.IDLE_NOT_EXEMPT : Group.IDLE_EXEMPTION_UNKNOWN;
    }

    /** Wake-to-fetch in ms, or {@link Percentile#NEVER} when the fetch did not finish. */
    static long wakeToFetch(PushEvent e) {
        if (!"ok".equals(e.get("fetch"))) {
            return Percentile.NEVER;
        }
        long done = e.getLong("fetch_done", -1);
        long sent = e.getLong("sent", -1);
        return done < 0 || sent < 0 ? Percentile.NEVER : done - sent;
    }

    private static final class Bucket {
        final List<Long> values = new ArrayList<>();
        final Set<String> nights = new HashSet<>();
        int doze;
        int fetchFailed;
        int lost;
        long maxArrivalDelay = Long.MIN_VALUE;
        int arrived;

        int n() {
            return values.size();
        }
    }

    /** @param wakes the recorded timing messages in arrival order (duplicates are ignored here) */
    public static Result evaluate(List<PushEvent> wakes) {
        Map<String, Integer> totals = new HashMap<>();
        Map<String, Set<Integer>> seen = new HashMap<>();
        Map<String, Map<Group, Integer>> groupsOfRun = new HashMap<>();
        Map<Group, Bucket> buckets = new LinkedHashMap<>();
        for (Group g : Group.values()) {
            buckets.put(g, new Bucket());
        }
        boolean clockInvalid = false;
        long worstNegative = 0;
        int duplicates = 0;
        for (PushEvent e : wakes) {
            if (!"decrypted".equals(e.get("outcome")) || !PushPayload.KIND_TIMING.equals(e.get("kind"))) {
                continue;
            }
            String run = e.get("run");
            int seq = (int) e.getLong("seq", -1);
            Set<Integer> s = seen.get(run);
            if (s == null) {
                s = new HashSet<>();
                seen.put(run, s);
            }
            if (!s.add(seq)) {
                duplicates++;
                continue;
            }
            totals.put(run, Math.max((int) e.getLong("total", 0), totals.containsKey(run) ? totals.get(run) : 0));
            Group g = groupOf(e);
            Map<Group, Integer> byGroup = groupsOfRun.get(run);
            if (byGroup == null) {
                byGroup = new HashMap<>();
                groupsOfRun.put(run, byGroup);
            }
            byGroup.put(g, 1 + (byGroup.containsKey(g) ? byGroup.get(g) : 0));
            Bucket b = buckets.get(g);
            long arrival = e.getLong("t", 0) - e.getLong("sent", 0);
            if (arrival < -CLOCK_TOLERANCE_MS) {
                clockInvalid = true;
                worstNegative = Math.min(worstNegative, arrival);
            }
            b.arrived++;
            b.maxArrivalDelay = Math.max(b.maxArrivalDelay, arrival);
            long w = wakeToFetch(e);
            b.values.add(w);
            if (w == Percentile.NEVER) {
                b.fetchFailed++;
            }
            if (e.getBool("idle")) {
                b.doze++;
            }
            String night = e.get("night");
            if (!night.isEmpty()) {
                b.nights.add(night);
            }
        }
        // Wakes that never arrived: the run's own total says how many were sent. They belong to the condition the
        // run mostly ran in; every one counts as "never".
        for (Map.Entry<String, Set<Integer>> r : seen.entrySet()) {
            int total = totals.containsKey(r.getKey()) ? totals.get(r.getKey()) : 0;
            int lost = Math.max(0, total - r.getValue().size());
            if (lost > 0) {
                Group dominant = dominant(groupsOfRun.get(r.getKey()));
                Bucket b = buckets.get(dominant);
                for (int i = 0; i < lost; i++) {
                    b.values.add(Percentile.NEVER);
                }
                b.lost += lost;
            }
        }

        List<Measurement> out = new ArrayList<>();
        out.add(new Measurement("criterion.p95_limit_ms", P95_LIMIT_MS + " (design: p95 wake-to-fetch, with exemption)"));
        out.add(new Measurement("criterion.trials", ">= " + MIN_WAKES + " wakes over >= " + MIN_NIGHTS
                + " nights per condition (design)"));
        out.add(new Measurement("criterion.without_exemption", NO_THRESHOLD + "; numbers reported"));
        out.add(new Measurement("criterion.screen_on_and_short_off", NO_THRESHOLD + "; numbers reported"));
        out.add(new Measurement("criterion.doze_observed", "harness rule (the design gives no number): at least one "
                + "wake of the judged condition received with isDeviceIdleMode() true"));
        out.add(new Measurement("criterion.wake_to_fetch", "sender clock stamp to end of the HTTPS fetch; a failed "
                + "fetch or a lost wake counts as never"));
        if (duplicates > 0) {
            out.add(new Measurement("summary.duplicates_ignored", String.valueOf(duplicates)));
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
            out.add(new Measurement(p + "nights", String.valueOf(b.nights.size())));
            out.add(new Measurement(p + "received_in_doze", String.valueOf(b.doze)));
        }

        if (clockInvalid) {
            return new Result(Verdict.NOT_RUN, "the clocks of sender and phone differ: a wake arrived " + (-worstNegative)
                    + " ms before it was sent; synchronise both clocks (network time) and run again", out);
        }
        Bucket ex = buckets.get(Group.IDLE_EXEMPT);
        Bucket no = buckets.get(Group.IDLE_NOT_EXEMPT);
        if (ex.n() < MIN_WAKES || ex.nights.size() < MIN_NIGHTS) {
            return new Result(Verdict.NOT_RUN, "not enough measured: with exemption " + ex.n() + " of " + MIN_WAKES
                    + " wakes over " + ex.nights.size() + " of " + MIN_NIGHTS + " nights (screen off 30 minutes or "
                    + "more, not charging, battery optimisation off for the test app); numbers are listed below", out);
        }
        long p95 = Percentile.of(toArray(ex.values), 0.95);
        if (p95 == Percentile.NEVER || p95 > P95_LIMIT_MS) {
            return new Result(Verdict.FAIL, "p95 wake-to-fetch with exemption is "
                    + (p95 == Percentile.NEVER ? "never (lost or failed wakes above 5 percent)" : p95 + " ms")
                    + ", the design allows " + P95_LIMIT_MS + " ms; the design's fallback is to revisit FCM", out);
        }
        if (ex.doze == 0) {
            return new Result(Verdict.CHANGED, "p95 with exemption is " + p95 + " ms, but no wake was received "
                    + "while the phone reported deep idle (Doze), so Doze was not shown to be in effect; leave the "
                    + "phone still, unplugged and with the screen off for longer and repeat", out);
        }
        if (no.n() < MIN_WAKES || no.nights.size() < MIN_NIGHTS) {
            return new Result(Verdict.CHANGED, "partial: p95 with exemption is " + p95 + " ms (limit " + P95_LIMIT_MS
                    + " ms); the condition without exemption has " + no.n() + " of " + MIN_WAKES + " wakes over "
                    + no.nights.size() + " of " + MIN_NIGHTS + " nights (" + NO_THRESHOLD + ", but the design asks "
                    + "for the trials)", out);
        }
        long p95No = Percentile.of(toArray(no.values), 0.95);
        return new Result(Verdict.PASS, "p95 wake-to-fetch with exemption " + p95 + " ms <= " + P95_LIMIT_MS
                + " ms over " + ex.n() + " wakes and " + ex.nights.size() + " nights; without exemption p95 "
                + fmt(p95No) + " ms (" + NO_THRESHOLD + ")", out);
    }

    private static Group dominant(Map<Group, Integer> byGroup) {
        Group best = Group.IDLE_EXEMPT;
        int count = -1;
        if (byGroup != null) {
            for (Group g : Group.values()) {
                int c = byGroup.containsKey(g) ? byGroup.get(g) : 0;
                if (c >= count) { // a tie goes to the idler condition
                    count = c;
                    best = g;
                }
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
