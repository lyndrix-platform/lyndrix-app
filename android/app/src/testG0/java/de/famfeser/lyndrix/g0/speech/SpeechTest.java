package de.famfeser.lyndrix.g0.speech;

import static org.junit.Assert.assertEquals;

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

    @Test
    public void goodOfflineRecognitionAndVoicePass() {
        SpeechAssessment.Assessment a = SpeechAssessment.evaluate(m(
                SpeechAssessment.STT_CREATED, "true", SpeechAssessment.STT_GERMAN_INSTALLED, "true",
                SpeechAssessment.STT_OFFLINE_BEST_WER, "0.1",
                SpeechAssessment.TTS_OFFLINE_VOICES, "2", SpeechAssessment.TTS_OFFLINE_SPOKE, "true"));
        assertEquals(Verdict.PASS, a.overall);
    }

    @Test
    public void poorQualityIsChangedAndNoOfflineVoiceFails() {
        assertEquals(Verdict.CHANGED, SpeechAssessment.evaluate(m(SpeechAssessment.STT_OFFLINE_BEST_WER, "0.5")).stt);
        assertEquals(Verdict.FAIL, SpeechAssessment.evaluate(m(SpeechAssessment.TTS_OFFLINE_VOICES, "0")).tts);
        assertEquals(Verdict.FAIL, SpeechAssessment.evaluate(m(SpeechAssessment.TTS_OFFLINE_VOICES, "0",
                SpeechAssessment.STT_OFFLINE_BEST_WER, "0.1")).overall);
    }
}
