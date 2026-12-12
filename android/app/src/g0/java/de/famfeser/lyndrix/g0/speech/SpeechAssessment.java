package de.famfeser.lyndrix.g0.speech;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns the G0-12 measurements into a <em>suggested</em> verdict per direction. The tester decides.
 *
 * <p>Recognition passes only when an on-device German recognizer exists and at least
 * {@link #MIN_OFFLINE_RUNS} runs were made with the phone offline (network state read at the start
 * <em>and</em> at the end of every run), every one of those runs produced a non-empty final text and the
 * tester confirmed per run that the text matches what was said ("text matches what I said", yes/no). All offline
 * runs are used, never the best one. Latency (end of speech to final text) is reported as median and
 * worst; the design (ADR-0013, index.md section 4) sets no number for on-device speech, so the latency
 * criterion is reported as "no threshold in the design" and is not invented here. The word error rate
 * is reported, not a pass criterion.</p>
 */
public final class SpeechAssessment {

    /** Measurement keys the assessment reads (written by the G0-12 item). */
    public static final String STT_CREATED = "stt.on_device_recognizer_created";
    public static final String STT_GERMAN_INSTALLED = "stt.german.installed_on_device";
    public static final String STT_GERMAN_SUPPORTED = "stt.german.supported_on_device";
    public static final String TTS_OFFLINE_VOICES = "tts.german_offline_voices";
    public static final String TTS_OFFLINE_SPOKE = "tts.offline.spoke_ok";

    /** Per-run answer of the tester to "does the text match what you said?" (suffix of stt.run<N>.). */
    public static final String TEXT_MATCHES = "text_matches_what_i_said";

    /** Offline recognition runs the pass rule needs. */
    public static final int MIN_OFFLINE_RUNS = 5;

    /** The design gives no on-device speech latency budget; null means "report only". */
    public static final Double LATENCY_BUDGET_MS = null;
    public static final String LATENCY_CRITERION = "no threshold in the design";

    /** What the recorded recognition runs add up to. */
    public static final class SttStats {
        public int runs;
        public int onlineRuns;
        /** Runs whose network state changed between start and end (not counted as offline). */
        public int mixedRuns;
        public int offlineRuns;
        /** Offline runs with a non-empty final text that the tester confirmed as matching (these count). */
        public int offlineWithText;
        /** Offline runs with an error, an empty text, or a text the tester said does not match. */
        public int offlineErrors;
        /** Offline runs with a text that still waits for the tester's yes/no (do not count yet). */
        public int offlineUnconfirmed;
        public final List<Double> offlineWer = new ArrayList<>();
        public final List<Double> offlineLatencyMs = new ArrayList<>();

        public Double medianWer() {
            return median(offlineWer);
        }

        public Double worstWer() {
            return max(offlineWer);
        }

        public Double medianLatencyMs() {
            return median(offlineLatencyMs);
        }

        public Double worstLatencyMs() {
            return max(offlineLatencyMs);
        }

        /** Computed values as report lines (written next to the raw runs). */
        public Map<String, String> toMeasurements() {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("stt.summary.runs_total", String.valueOf(runs));
            m.put("stt.summary.online_runs", String.valueOf(onlineRuns));
            m.put("stt.summary.mixed_network_runs_not_counted", String.valueOf(mixedRuns));
            m.put("stt.summary.offline_runs", offlineRuns + " (needed: " + MIN_OFFLINE_RUNS + ")");
            m.put("stt.summary.offline_runs_counted", offlineWithText + " (non-empty final text, tester confirmed it matches)");
            m.put("stt.summary.offline_runs_failed", offlineErrors + " (error, empty text or text does not match)");
            m.put("stt.summary.offline_runs_unconfirmed", String.valueOf(offlineUnconfirmed));
            m.put("stt.summary.offline_wer_median_all_runs", fmt(medianWer(), 3) + " (reported, not a pass criterion)");
            m.put("stt.summary.offline_wer_worst", fmt(worstWer(), 3));
            m.put("stt.summary.offline_latency_runs_measured", String.valueOf(offlineLatencyMs.size()));
            m.put("stt.summary.offline_end_of_speech_to_final_ms_median", fmt(medianLatencyMs(), 0));
            m.put("stt.summary.offline_end_of_speech_to_final_ms_worst", fmt(worstLatencyMs(), 0));
            m.put("stt.summary.latency_criterion", LATENCY_BUDGET_MS == null ? LATENCY_CRITERION
                    : "budget " + fmt(LATENCY_BUDGET_MS, 0) + " ms");
            return m;
        }
    }

    public static final class Assessment {
        public final Verdict stt;
        public final Verdict tts;
        public final Verdict overall;
        public final List<String> reasons;

        Assessment(Verdict stt, Verdict tts, List<String> reasons) {
            this.stt = stt;
            this.tts = tts;
            this.reasons = reasons;
            this.overall = combine(stt, tts);
        }
    }

    private SpeechAssessment() {
    }

    public static Assessment evaluate(Map<String, String> m) {
        List<String> why = new ArrayList<>();
        return new Assessment(stt(m, why), tts(m, why), why);
    }

    /** Reads every {@code stt.run<N>.*} measurement. */
    public static SttStats stats(Map<String, String> m) {
        Map<Integer, Map<String, String>> byRun = new java.util.TreeMap<>();
        for (Map.Entry<String, String> e : m.entrySet()) {
            String key = e.getKey();
            if (!key.startsWith("stt.run")) {
                continue;
            }
            int dot = key.indexOf('.', 7);
            if (dot <= 7) {
                continue;
            }
            try {
                int n = Integer.parseInt(key.substring(7, dot));
                Map<String, String> run = byRun.get(n);
                if (run == null) {
                    run = new java.util.HashMap<>();
                    byRun.put(n, run);
                }
                run.put(key.substring(dot + 1), e.getValue());
            } catch (NumberFormatException ignored) {
                // not a run key
            }
        }
        SttStats s = new SttStats();
        for (Map<String, String> run : byRun.values()) {
            String start = run.get("offline_at_start");
            if (start == null) {
                continue; // run was only started, never labelled
            }
            s.runs++;
            String end = run.get("offline_at_end");
            boolean finished = end != null;
            boolean offlineStart = "true".equals(start);
            boolean offlineEnd = "true".equals(end);
            if (!offlineStart && !offlineEnd) {
                s.onlineRuns++;
                continue;
            }
            if (!finished) {
                continue; // still running or aborted without an end state: not countable yet
            }
            if (offlineStart != offlineEnd) {
                s.mixedRuns++;
                continue;
            }
            s.offlineRuns++;
            String text = run.get("final_text");
            if (run.containsKey("error") || text == null || text.trim().isEmpty()) {
                s.offlineErrors++;
                continue;
            }
            String matches = run.get(TEXT_MATCHES);
            if (matches == null) {
                s.offlineUnconfirmed++;
                continue;
            }
            if (!"true".equals(matches)) {
                s.offlineErrors++;
                continue;
            }
            s.offlineWithText++;
            Double wer = parse(run.get("word_error_rate"));
            if (wer != null) {
                s.offlineWer.add(wer);
            }
            Double lat = parse(run.get("end_of_speech_to_final_ms"));
            if (lat != null) {
                s.offlineLatencyMs.add(lat);
            }
        }
        return s;
    }

    private static Verdict stt(Map<String, String> m, List<String> why) {
        if ("false".equals(m.get(STT_CREATED))) {
            why.add("STT: no on-device recognizer could be created");
            return Verdict.FAIL;
        }
        if ("false".equals(m.get(STT_GERMAN_INSTALLED))) {
            if ("true".equals(m.get(STT_GERMAN_SUPPORTED))) {
                why.add("STT: German is supported on device but not installed (model download needed)");
                return Verdict.CHANGED;
            }
            why.add("STT: German is not supported by the on-device recognizer");
            return Verdict.FAIL;
        }
        SttStats s = stats(m);
        if (s.offlineWithText < MIN_OFFLINE_RUNS) {
            why.add("STT: " + s.offlineWithText + " of " + MIN_OFFLINE_RUNS
                    + " required offline runs counted (non-empty final text confirmed as matching)"
                    + (s.offlineUnconfirmed > 0 ? "; " + s.offlineUnconfirmed + " run(s) wait for the yes/no question" : "")
                    + (s.mixedRuns > 0 ? " (" + s.mixedRuns + " run(s) changed network state and do not count)" : "")
                    + (s.offlineErrors > 0 ? "; " + s.offlineErrors + " offline run(s) ended with an error" : ""));
            return Verdict.NOT_RUN;
        }
        if (s.offlineUnconfirmed > 0) {
            why.add("STT: " + s.offlineUnconfirmed + " offline run(s) still wait for the tester's yes/no (text matches what I said)");
            return Verdict.NOT_RUN;
        }
        if (s.offlineErrors > 0) {
            why.add("STT: " + s.offlineErrors + " of " + s.offlineRuns
                    + " offline runs failed (error, empty text or text not matching; all runs count, not the best one)");
            return Verdict.CHANGED;
        }
        if (s.offlineLatencyMs.isEmpty()) {
            why.add("STT: no end-of-speech to final-text latency could be measured (no onEndOfSpeech callback)");
            return Verdict.CHANGED;
        }
        why.add("STT: " + s.offlineRuns + " offline runs, all with a confirmed final text; latency end of speech to final median "
                + fmt(s.medianLatencyMs(), 0) + " ms, worst " + fmt(s.worstLatencyMs(), 0) + " ms (latency criterion: "
                + LATENCY_CRITERION + "); word error rate median " + fmt(s.medianWer(), 3) + ", worst "
                + fmt(s.worstWer(), 3) + " (reported, not a criterion)");
        return Verdict.PASS;
    }

    private static Verdict tts(Map<String, String> m, List<String> why) {
        String count = m.get(TTS_OFFLINE_VOICES);
        if (count == null) {
            why.add("TTS: voices not inspected yet");
            return Verdict.NOT_RUN;
        }
        if ("0".equals(count)) {
            why.add("TTS: no German voice that works without a connection");
            return Verdict.FAIL;
        }
        if ("true".equals(m.get(TTS_OFFLINE_SPOKE))) {
            why.add("TTS: spoke German with an offline voice while offline (network checked at start and end)");
            return Verdict.PASS;
        }
        why.add("TTS: offline voice exists, but no spoken run while offline recorded yet");
        return Verdict.NOT_RUN;
    }

    static Verdict combine(Verdict a, Verdict b) {
        if (a == Verdict.FAIL || b == Verdict.FAIL) {
            return Verdict.FAIL;
        }
        if (a == Verdict.NOT_RUN || b == Verdict.NOT_RUN) {
            return Verdict.NOT_RUN;
        }
        if (a == Verdict.CHANGED || b == Verdict.CHANGED) {
            return Verdict.CHANGED;
        }
        return Verdict.PASS;
    }

    // --- small statistics ------------------------------------------------------------------------

    static Double median(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }

    static Double max(List<Double> values) {
        return values.isEmpty() ? null : Collections.max(values);
    }

    private static Double parse(String s) {
        if (s == null) {
            return null;
        }
        try {
            return Double.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null; // e.g. "n/a (no onEndOfSpeech)"
        }
    }

    static String fmt(Double v, int decimals) {
        return v == null ? "n/a" : String.format(Locale.ROOT, "%." + decimals + "f", v);
    }
}
