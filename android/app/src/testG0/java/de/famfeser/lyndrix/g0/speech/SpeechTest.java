package de.famfeser.lyndrix.g0.speech;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class SpeechTest {

    @Test
    public void identicalSentencesHaveZeroRate() {
        assertEquals(0.0, WordErrorRate.rate("Wie ist das Wetter?", "wie ist das wetter"), 0.0);
    }

    @Test
    public void countsSubstitutionDeletionInsertion() {
        assertEquals(0.25, WordErrorRate.rate("a b c d", "a x c d"), 1e-9);
        assertEquals(0.25, WordErrorRate.rate("a b c d", "a c d"), 1e-9);
        assertEquals(0.25, WordErrorRate.rate("a b c d", "a b c d e"), 1e-9);
        assertEquals(1.0, WordErrorRate.rate("a b", ""), 1e-9);
        assertEquals(1.0, WordErrorRate.rate("", "anything"), 1e-9);
    }

    @Test
    public void keepsUmlautsAsLetters() {
        assertEquals(2, WordErrorRate.words("Grüße, München!").size());
        assertEquals("grüße", WordErrorRate.words("Grüße").get(0));
    }

    private static Map<String, String> m(String... kv) {
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            out.put(kv[i], kv[i + 1]);
        }
        return out;
    }

    @Test
    public void nothingRecordedMeansNotRun() {
        assertEquals(Verdict.NOT_RUN, SpeechAssessment.evaluate(m()).overall);
    }

    @Test
    public void missingRecognizerFails() {
        assertEquals(Verdict.FAIL,
                SpeechAssessment.evaluate(m(SpeechAssessment.STT_CREATED, "false")).stt);
    }

    @Test
    public void germanNotInstalledButSupportedIsChanged() {
        SpeechAssessment.Assessment a = SpeechAssessment.evaluate(m(
                SpeechAssessment.STT_GERMAN_INSTALLED, "false", SpeechAssessment.STT_GERMAN_SUPPORTED, "true"));
        assertEquals(Verdict.CHANGED, a.stt);
    }

    @Test
    public void germanNotSupportedFails() {
        assertEquals(Verdict.FAIL, SpeechAssessment.evaluate(m(
                SpeechAssessment.STT_GERMAN_INSTALLED, "false", SpeechAssessment.STT_GERMAN_SUPPORTED, "false")).stt);
    }

    /** Adds one finished recognition run. */
    private static void run(Map<String, String> m, int n, boolean offlineStart, boolean offlineEnd, String wer, String latency,
                            boolean error) {
        String p = "stt.run" + n + ".";
        m.put(p + "offline_at_start", String.valueOf(offlineStart));
        m.put(p + "offline_at_end", String.valueOf(offlineEnd));
        if (error) {
            m.put(p + "error", "ERROR_NO_MATCH (7)");
            return;
        }
        m.put(p + "final_text", "wie wird das wetter morgen in berlin");
        m.put(p + "text_matches_what_i_said", "true");
        m.put(p + "word_error_rate", wer);
        m.put(p + "end_of_speech_to_final_ms", latency);
    }

    private static Map<String, String> ready() {
        return m(SpeechAssessment.STT_CREATED, "true", SpeechAssessment.STT_GERMAN_INSTALLED, "true",
                SpeechAssessment.TTS_OFFLINE_VOICES, "2", SpeechAssessment.TTS_OFFLINE_SPOKE, "true");
    }

    private static void offlineRuns(Map<String, String> m, int count) {
        for (int i = 1; i <= count; i++) {
            run(m, i, true, true, "0.100", String.valueOf(300 + i * 10), false);
        }
    }

    @Test
    public void fiveOfflineRunsPassAndReportMedianAndWorstLatency() {
        Map<String, String> m = ready();
        offlineRuns(m, 5);
        SpeechAssessment.Assessment a = SpeechAssessment.evaluate(m);
        assertEquals(Verdict.PASS, a.overall);
        SpeechAssessment.SttStats s = SpeechAssessment.stats(m);
        assertEquals(5, s.offlineRuns);
        assertEquals(330.0, s.medianLatencyMs(), 1e-9);
        assertEquals(350.0, s.worstLatencyMs(), 1e-9);
        assertTrue(a.reasons.toString(), a.reasons.toString().contains("no threshold in the design"));
    }

    @Test
    public void emptyTextOrNotMatchingTextDoesNotCountTowardFive() {
        Map<String, String> m = ready();
        offlineRuns(m, 5);
        m.put("stt.run5.text_matches_what_i_said", "false");
        SpeechAssessment.Assessment a = SpeechAssessment.evaluate(m);
        assertEquals(Verdict.NOT_RUN, a.stt);
        assertEquals(4, SpeechAssessment.stats(m).offlineWithText);
        assertEquals(1, SpeechAssessment.stats(m).offlineErrors);
        // six runs, one rejected: five count, but all runs count, so not a clean pass
        offlineRuns(m, 4);
        run(m, 5, true, true, "0.1", "300", false);
        m.put("stt.run5.text_matches_what_i_said", "false");
        run(m, 6, true, true, "0.1", "300", false);
        assertEquals(Verdict.CHANGED, SpeechAssessment.evaluate(m).stt);

        Map<String, String> e = ready();
        offlineRuns(e, 5);
        e.put("stt.run3.final_text", "   ");
        assertEquals(Verdict.NOT_RUN, SpeechAssessment.evaluate(e).stt);
    }

    @Test
    public void aRunWaitsForTheTestersConfirmation() {
        Map<String, String> m = ready();
        offlineRuns(m, 5);
        m.remove("stt.run2.text_matches_what_i_said");
        SpeechAssessment.Assessment a = SpeechAssessment.evaluate(m);
        assertEquals(Verdict.NOT_RUN, a.stt);
        assertEquals(1, SpeechAssessment.stats(m).offlineUnconfirmed);
        assertEquals(4, SpeechAssessment.stats(m).offlineWithText);
        m.put("stt.run2.text_matches_what_i_said", "true");
        assertEquals(Verdict.PASS, SpeechAssessment.evaluate(m).stt);
    }

    @Test
    public void fewerThanFiveOfflineRunsIsNotRun() {
        Map<String, String> m = ready();
        offlineRuns(m, 4);
        assertEquals(Verdict.NOT_RUN, SpeechAssessment.evaluate(m).stt);
    }

    @Test
    public void onlineAndMixedRunsDoNotCount() {
        Map<String, String> m = ready();
        offlineRuns(m, 4);
        run(m, 5, false, false, "0.0", "100", false);
        run(m, 6, true, false, "0.0", "100", false); // connection came back during the run
        assertEquals(Verdict.NOT_RUN, SpeechAssessment.evaluate(m).stt);
        SpeechAssessment.SttStats s = SpeechAssessment.stats(m);
        assertEquals(1, s.onlineRuns);
        assertEquals(1, s.mixedRuns);
        assertEquals(4, s.offlineRuns);
    }

    @Test
    public void everyOfflineRunCountsNotTheBestOne() {
        Map<String, String> m = ready();
        offlineRuns(m, 5);
        run(m, 6, true, true, "0.9", "900", true); // a failed run among good ones
        SpeechAssessment.Assessment a = SpeechAssessment.evaluate(m);
        assertEquals(Verdict.CHANGED, a.stt);
        assertTrue(a.reasons.toString(), a.reasons.toString().contains("all runs count"));
    }

    @Test
    public void wordErrorRateIsReportedNotACriterion() {
        Map<String, String> m = ready();
        for (int i = 1; i <= 5; i++) {
            run(m, i, true, true, "0.800", "400", false);
        }
        SpeechAssessment.Assessment a = SpeechAssessment.evaluate(m);
        assertEquals(Verdict.PASS, a.overall);
        assertEquals(0.8, SpeechAssessment.stats(m).medianWer(), 1e-9);
        assertTrue(SpeechAssessment.stats(m).toMeasurements().get("stt.summary.offline_wer_median_all_runs").contains("not a pass criterion"));
    }

    @Test
    public void missingLatencyCannotPass() {
        Map<String, String> m = ready();
        for (int i = 1; i <= 5; i++) {
            run(m, i, true, true, "0.1", "n/a (no onEndOfSpeech)", false);
        }
        assertEquals(Verdict.CHANGED, SpeechAssessment.evaluate(m).stt);
    }

    @Test
    public void medianOfAnEvenCountIsTheMeanOfTheMiddleTwo() {
        Map<String, String> m = ready();
        run(m, 1, true, true, "0", "100", false);
        run(m, 2, true, true, "0", "200", false);
        run(m, 3, true, true, "0", "300", false);
        run(m, 4, true, true, "0", "1000", false);
        assertEquals(250.0, SpeechAssessment.stats(m).medianLatencyMs(), 1e-9);
        assertEquals(1000.0, SpeechAssessment.stats(m).worstLatencyMs(), 1e-9);
    }

    @Test
    public void noOfflineVoiceFails() {
        assertEquals(Verdict.FAIL, SpeechAssessment.evaluate(m(SpeechAssessment.TTS_OFFLINE_VOICES, "0")).tts);
        Map<String, String> m = ready();
        offlineRuns(m, 5);
        m.put(SpeechAssessment.TTS_OFFLINE_VOICES, "0");
        assertEquals(Verdict.FAIL, SpeechAssessment.evaluate(m).overall);
    }
}
